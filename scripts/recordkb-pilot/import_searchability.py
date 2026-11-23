"""Measure P3 on a prepared KB through its public XLSX upload and QQ search endpoints."""

import argparse
import hashlib
import json
import os
from collections import Counter
from concurrent.futures import ThreadPoolExecutor
from datetime import datetime, timedelta, timezone
from pathlib import Path
from threading import Event
from time import perf_counter, sleep

from openpyxl import load_workbook
from redis import Redis

from acceptance import api, environment, frozen_configuration, manifest, pg, send, upload_request
from provider import DIMENSIONS, MODEL, TEMPLATE


POLL_SECONDS = 2
LIMITS = {100: 120, 1000: 900}


def require(condition, reason):
    if not condition:
        raise ValueError(reason)


def verify_workbook(path, expected):
    require(0 < path.stat().st_size <= 5 * 1024 * 1024, "工作簿超出 5 MiB 或为空")
    book = load_workbook(path, read_only=True, data_only=False)
    try:
        require(len(book.worksheets) == 1, "P3 要求一张工作表")
        rows = iter(book.active.values)
        require(next(rows, None) == ("title", "content", "features"), "P3 样表列不匹配")
        for i, record in enumerate(expected, 2):
            features = record["features"]
            require(len(features) == len(set(features)) == 3, f"第 {i} 行须有三条不同问法")
            require(100 <= len(record["content"]) <= 300, f"第 {i} 行正文字数不在 100–300")
            require(next(rows, None) == (record["title"], record["content"], "\n".join(features)),
                    f"第 {i} 行与 01 清单不同")
        require(next(rows, None) is None, "工作簿含多余行")
    finally:
        book.close()


def queue_status(db):
    with Redis.from_url(os.environ["PILOT_REDIS_URL"], decode_responses=True,
                        socket_timeout=5, socket_connect_timeout=5) as redis:
        stream = "recordkb:index:stream"
        depth = redis.xlen(stream)
        groups = redis.xinfo_groups(stream) if redis.exists(stream) else []
        group = next((g for g in groups if g["name"] == "recordkb-index"), None)
        lag = group.get("lag") if group else None
        last_id = None
        if group and lag is None and depth:
            # Older Redis versions (or certain group offsets) omit lag. Compare actual stream IDs.
            latest = redis.xrevrange(stream, count=1)
            last_id = latest[0][0] if latest else None

    pending = db.execute("""
        SELECT count(*) FROM record_kb_record WHERE index_status IN ('PENDING','PROCESSING')
    """).fetchone()[0]
    result = {"stream_length": depth, "pending_deliveries": group["pending"] if group else None,
              "group_lag": lag, "last_stream_id_checked": last_id,
              "last_delivered_id": group["last-delivered-id"] if group else None, "database_active": pending}
    if lag is None:
        caught_up = last_id is None or (
            tuple(map(int, last_id.split("-"))) <= tuple(map(int, result["last_delivered_id"].split("-"))))
    else:
        caught_up = lag == 0
    require(group is not None and group["pending"] == pending == 0 and caught_up,
            f"应在索引组就绪、队列清空时起测：{result}")
    return result


def check_base(args, db, prefill, file_hash):
    kb_id = args.kb_id
    detail = api(args.base, "GET", f"/api/record-kbs/{kb_id}")
    count = len(prefill)
    require(detail["recordCount"] == count and detail["statusCounts"] ==
            {"PENDING": 0, "PROCESSING": 0, "FAILED": 0, "READY": count}, "底库详情或 READY 数不正确")
    binding = db.execute("""
        SELECT provider_id, embedding_model, embedding_dimensions, template_version
        FROM record_kb WHERE id = %s
    """, (kb_id,)).fetchone()
    require(binding == ("dashscope", MODEL, DIMENSIONS, TEMPLATE), f"库模型绑定与 01 不同：{binding}")
    replay = db.execute("SELECT id FROM record_kb_import WHERE kb_id=%s AND file_hash=%s",
                        (kb_id, file_hash)).fetchone()
    require(replay is None, "该文件已在目标库导入过，请使用符合首次导入条件的新库")
    base_rows = db.execute("""
        SELECT id, title, content, features, index_status FROM record_kb_record WHERE kb_id=%s
    """, (kb_id,)).fetchall()
    require(len(base_rows) == count, "数据库底库行数与清单不同")
    expected = {r["title"]: r for r in prefill}
    for _, title, content, features, status in base_rows:
        row = expected.pop(title, None)
        require(row and (row["content"], row["features"], "READY") == (content, features, status)
                and len(set(features)) == len(features) == 3, f"底库记录与 01 清单不同：{title}")
    pg_version, vector_version, tracking = db.execute("""
        SELECT current_setting('server_version'), extversion, current_setting('track_commit_timestamp')='on'
        FROM pg_extension WHERE extname='vector'
    """).fetchone()
    return {"prefill_ready": count, "max_prefill_id": max(r[0] for r in base_rows),
            "binding": binding, "postgres": pg_version, "pgvector": vector_version,
            "track_commit_timestamp": tracking, "queue": queue_status(db)}


def batch_status(db, kb_id, watermark, track_commits):
    # On isolated libraries every post-watermark record must belong to this file.
    ready_time = "pg_xact_commit_timestamp(xmin)" if track_commits else "index_progress_at"
    return db.execute(f"""
        SELECT id, title, index_status, {ready_time}, index_retries, index_error
        FROM record_kb_record WHERE kb_id=%s AND id>%s
    """, (kb_id, watermark)).fetchall()


def verify_segments(db, kb_id, watermark, expected, report):
    rows = db.execute("""
        SELECT r.title, r.id, r.version, r.index_status, r.content, r.features, r.index_retries,
               count(*) FILTER (WHERE s.kind='QA' AND s.ordinal=0),
               array_agg(s.ordinal ORDER BY s.ordinal) FILTER (WHERE s.kind='QQ')
        FROM record_kb_record r LEFT JOIN record_kb_segment s ON s.record_id=r.id AND s.version=r.version
        WHERE r.kb_id=%s AND r.id>%s GROUP BY r.id ORDER BY r.id
    """, (kb_id, watermark)).fetchall()
    by_title = {r["title"]: r for r in expected}
    proof = []
    report["records"] = proof
    for title, record_id, version, status, content, features, retries, qa, ordinals in rows:
        example = by_title.pop(title, None)
        proof.append({"title": title, "record_id": record_id, "version": version, "status": status,
                      "qa": qa, "qq_ordinals": ordinals, "index_retries": retries})
        require(example and version == 1 and status == "READY" and qa == 1 and ordinals == [1, 2, 3]
                and example["content"] == content and example["features"] == features,
                f"批内记录或当前版本向量不符合样本：{title}")
    require(not by_title, "本批有缺失记录")
    counts = db.execute("""
        SELECT count(*), count(*) FILTER (WHERE index_status='READY') FROM record_kb_record WHERE kb_id=%s
    """, (kb_id,)).fetchone()
    require(counts == (10000, 10000), f"最终库内总数与 READY 数应均为一万：{counts}")
    report["index_retries_total"] = sum(r["index_retries"] for r in proof)


def probe(args, example, record_id, started, timeout):
    before = perf_counter()
    query = example["features"][0]
    evidence = {"key": example["key"], "record_id": record_id, "question": query, "request_s": before - started}
    try:
        hits = api(args.base, "POST", f"/api/record-kbs/{args.kb_id}/search", {"question": query}, timeout=timeout)
        evidence["response_s"] = perf_counter() - started
        require(isinstance(hits, list) and len(hits) <= 5, "默认 Top 5 响应格式或数量异常")
        evidence["hits"] = [{"id": h["recordId"], "routes": h["matchedRoutes"],
                             "content_matches": h["content"] == example["content"]} for h in hits]
        evidence["matched"] = any(h["id"] == record_id and "QQ" in h["routes"] and h["content_matches"]
                                  for h in evidence["hits"])
    except Exception as exc:
        evidence.update(response_s=perf_counter()-started, matched=False, error=str(exc))
    return evidence


def stamp(started_wall, elapsed):
    return {"elapsed_s": elapsed, "utc": (started_wall + timedelta(seconds=elapsed)).isoformat()}


def run_measurement(args, db, expected, preflight, request, report):
    examples = {r["title"]: r for r in expected}
    by_id = {}
    seen_ready = set()
    tried = set()
    start_signal = Event()
    clock = {}

    def upload():
        clock["wall"] = datetime.now(timezone.utc)
        clock["start"] = perf_counter()
        start_signal.set()
        try:
            result = send(request, timeout=args.observe_seconds)
        except Exception as exc:
            report["upload_error"] = {"s": perf_counter() - clock["start"], "reason": str(exc)}
            raise
        report["receipt_received"] = stamp(clock["wall"], perf_counter() - clock["start"])
        report["receipt"] = result
        return result

    def probe_first(record_id, timeout):
        result = probe(args, by_id[record_id], record_id, clock["start"], timeout)
        report["first_probes"].append(result)
        if result["matched"]:
            report["first_hit"] = stamp(clock["wall"], result["response_s"])
        return result

    with ThreadPoolExecutor(max_workers=2) as pool:
        uploading = pool.submit(upload)
        start_signal.wait()
        start, wall = clock["start"], clock["wall"]
        report["upload_start"] = stamp(wall, 0)
        next_poll = start
        first_probe = None
        last_ids = []
        receipt_verified = False
        while perf_counter() - start < args.observe_seconds:
            if uploading.done() and not receipt_verified:
                receipt = uploading.result()
                require(receipt.get("outcome") == "IMPORTED" and receipt.get("importId") is not None and
                        receipt["importedRows"] == receipt["addedRows"] == args.rows and not receipt["errors"],
                        "本轮未获得首次全量导入回执")
                receipt_verified = True
            if first_probe is not None and first_probe.done():
                result = first_probe.result()
                require("error" not in result, f"首条检索失败：{result.get('error')}")
                first_probe = None
            now = perf_counter()
            if now >= next_poll:
                rows = batch_status(db, args.kb_id, preflight["max_prefill_id"], preflight["track_commit_timestamp"])
                if rows:
                    require(len(rows) == args.rows and {r[1] for r in rows} == examples.keys(),
                            "批内记录与独立测试库的预期标题不符")
                counts = Counter(r[2] for r in rows)
                report["polls"].append({"s": perf_counter()-start, "states": dict(counts),
                                        "index_retries": sum(r[4] for r in rows)})
                failed = [{"record_id": r[0], "title": r[1], "reason": r[5]} for r in rows if r[2] == "FAILED"]
                if failed:
                    report["failed_records"] = failed
                    raise ValueError("批内存在 FAILED 记录")
                ready = {r[0]: r for r in rows if r[2] == "READY"}
                for record_id, row in ready.items():
                    by_id[record_id] = examples[row[1]]
                newly_ready = ready.keys() - seen_ready
                if newly_ready and len(ready) == args.rows:
                    if preflight["track_commit_timestamp"] or report["environment"]["consumers"] == 1:
                        latest = max(ready[i][3] for i in newly_ready)
                        last_ids = sorted(i for i in newly_ready if ready[i][3] == latest)
                    else:
                        last_ids = sorted(newly_ready)
                seen_ready.update(ready)
                if ready and report["first_hit"] is None and first_probe is None:
                    choices = (ready.keys() - tried) or ready.keys()
                    chosen = min(choices, key=lambda i: (ready[i][3], i))
                    tried.add(chosen)
                    first_probe = pool.submit(probe_first, chosen,
                                              max(1, min(30, args.observe_seconds - (perf_counter()-start))))
                next_poll += POLL_SECONDS
                while next_poll <= perf_counter():
                    next_poll += POLL_SECONDS
            if last_ids and report["first_hit"] is not None and receipt_verified:
                break
            sleep(min(.1, max(0, next_poll-perf_counter())))
        else:
            raise TimeoutError("超过本轮最长观察时间")

        verify_segments(db, args.kb_id, preflight["max_prefill_id"], expected, report)
        ids = {row["title"]: record_id for record_id, row in by_id.items()}
        sample_ids = [ids[expected[n]["title"]] for n in (0, (len(expected)-1)//2, len(expected)-1)]
        report["last_ready_candidates"] = last_ids
        for target in dict.fromkeys(sample_ids + last_ids):
            remaining = args.observe_seconds - (perf_counter() - start)
            require(remaining > 0, "最终检索抽查超过本轮最长观察时间")
            result = probe(args, by_id[target], target, start, min(30, remaining))
            report["final_probes"].append(result)
            require(result["matched"], f"最终抽查未命中预期 QQ 与正文：{result['key']}")
        report["all_searchable"] = stamp(wall, perf_counter() - start)


def counter_value(path):
    value = int(path.read_text(encoding="ascii").strip())
    require(value >= 0, "限流累计计数不可小于零")
    return value


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("base", help="应用地址")
    parser.add_argument("kb_id", type=int, help="已备好底库的独立库 ID")
    parser.add_argument("rows", type=int, choices=LIMITS)
    parser.add_argument("fixtures", type=Path, help="01 生成的数据目录")
    parser.add_argument("environment", type=Path, help="运行环境 JSON")
    parser.add_argument("output", type=Path, help="写入新一轮结果的文件")
    parser.add_argument("--frozen", type=Path, help="01 冻结文件，默认取固定数据目录中的 frozen.json")
    parser.add_argument("--observe-seconds", type=int,
                        help="最长观察时间，默认是整批门槛的两倍，延迟超标时仍可记录实测值")
    parser.add_argument("--rate-limit-counter-file", type=Path,
                        help="可选，来自独占环境监控的实时 429 累计数文件")
    args = parser.parse_args()
    if args.observe_seconds is None:
        args.observe_seconds = LIMITS[args.rows] * 2
    if args.observe_seconds < LIMITS[args.rows]:
        parser.error("--observe-seconds 不得小于该档整批门槛")
    report = {"kb_id": args.kb_id, "batch_rows": args.rows, "gates_s": {"first": 30, "all": LIMITS[args.rows]},
              "first_hit": None, "all_searchable": None, "polls": [], "first_probes": [], "final_probes": [],
              "rate_limit_count": None, "passed": False}
    # A previously recorded run must never be silently overwritten, including a failed attempt.
    args.output.parent.mkdir(parents=True, exist_ok=True)
    with args.output.open("x", encoding="utf-8") as out:
        try:
            report["environment"] = environment(args.environment)
            frozen_file = args.frozen or (args.fixtures / "frozen.json")
            report["frozen"] = frozen_configuration(frozen_file, report["environment"])
            report["frozen_sha256"] = hashlib.sha256(frozen_file.read_bytes()).hexdigest()
            rows = manifest(args.fixtures)
            size = args.rows
            path = args.fixtures / f"p3-{size}.xlsx"
            verify_workbook(path, rows[-size:])
            report["files"] = {p.name: hashlib.sha256(p.read_bytes()).hexdigest()
                               for p in [path, args.fixtures / "manifest.jsonl"]}
            request = upload_request(args.base, args.kb_id, path)
            with pg() as db:
                db.execute("SET statement_timeout = '20s'")
                preflight = check_base(args, db, rows[:-size], report["files"][path.name])
                report["initial"] = preflight
                if args.rate_limit_counter_file:
                    report["rate_limit_counter_before"] = counter_value(args.rate_limit_counter_file)
                try:
                    run_measurement(args, db, rows[-size:], preflight, request, report)
                finally:
                    if args.rate_limit_counter_file:
                        try:
                            after = counter_value(args.rate_limit_counter_file)
                            require(after >= report["rate_limit_counter_before"], "限流计数器在本轮期间重置")
                            report["rate_limit_count"] = after - report["rate_limit_counter_before"]
                        except (OSError, ValueError) as exc:
                            report["rate_limit_observation_error"] = str(exc)
            report["passed"] = (report["first_hit"]["elapsed_s"] <= 30 and
                                report["all_searchable"]["elapsed_s"] <= LIMITS[size])
            if not report["passed"]:
                report["error"] = "首条或整批实测时间超出门槛"
        except (Exception, KeyboardInterrupt) as exc:
            report["error"] = f"{type(exc).__name__}: {exc}"
        out.write(json.dumps(report, ensure_ascii=False, indent=2) + "\n")
    print(json.dumps({k: report.get(k) for k in ("passed", "error", "first_hit", "all_searchable")},
                     ensure_ascii=False))
    return 0 if report["passed"] else 1


if __name__ == "__main__":
    raise SystemExit(main())
