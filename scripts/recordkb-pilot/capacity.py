"""Ticket 07. Read-only checks on one prepared library, followed by real P2 HTTP searches."""

import argparse
from datetime import datetime, timezone
import hashlib
import json
from pathlib import Path
from urllib.parse import urlencode, quote
from urllib.request import urlopen

from acceptance import api, environment, frozen_configuration, manifest, pg
from latency import closed_loop, read_questions, summarize

SIZE = 10_000


def utc():
    return datetime.now(timezone.utc).isoformat()


def require(ok, reason):
    if not ok:
        raise ValueError(reason)


def fingerprint(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()


def capacity(args, conn, report):
    path = f"/api/record-kbs/{args.kb_id}"
    expected = {r["title"]: r for r in manifest(args.fixtures)}
    require(len(expected) == SIZE, "01 清单须包含一万个不同标题")
    lib = api(args.base, "GET", path)
    stats = report["p1"]
    stats["library_detail"] = lib
    require(lib["kbId"] == args.kb_id and lib["recordCount"] == SIZE and
            lib["statusCounts"] == {"PENDING": 0, "PROCESSING": 0, "READY": SIZE, "FAILED": 0},
            "库详情的 ID、记录数或 READY 数未达到 P1")

    binding = conn.execute("""
        SELECT provider_id, embedding_model, embedding_dimensions, template_version
        FROM record_kb WHERE id = %s""", (args.kb_id,)).fetchone()
    stats["binding"] = binding
    require(binding == ("dashscope", "text-embedding-v3", 1024, "record-kb-v1"),
            "测试库绑定与任务规定的真实模型或模板不符")
    version = conn.execute("SELECT current_setting('server_version'), extversion "
                           "FROM pg_extension WHERE extname = 'vector'").fetchone()
    require(version is not None, "测试数据库缺少 pgvector")
    stats["postgres"], stats["pgvector"] = version

    rows = conn.execute("""
        SELECT r.id, r.title, r.content, r.features, r.version, r.index_status,
               count(s.ordinal) FILTER (WHERE s.kind='QA' AND s.ordinal=0),
               count(s.ordinal) FILTER (WHERE s.kind='QQ' AND s.ordinal BETWEEN 1 AND 3),
               count(s.ordinal)
        FROM record_kb_record r
        LEFT JOIN record_kb_segment s ON s.record_id=r.id AND s.version=r.version
        WHERE r.kb_id=%s GROUP BY r.id ORDER BY r.id DESC""", (args.kb_id,)).fetchall()
    stats.update(db_rows=len(rows), qa=sum(r[6] for r in rows), qq=sum(r[7] for r in rows),
                 segments=sum(r[8] for r in rows))
    require(len(rows) == SIZE, "数据库记录数未达到一万")
    canonical, db_fields, titles = {}, {}, set()
    for rid, title, content, features, version_no, state, qa, qq, count in rows:
        fixture = expected.get(title)
        require(fixture and title not in titles and content == fixture["content"] and features == fixture["features"],
                f"数据库记录 {rid} 与 01 清单不符或重复")
        require(len(features) == len(set(features)) == 3 and state == "READY" and (qa, qq, count) == (1, 3, 4),
                f"数据库记录 {rid} 不是 READY 或当前版本片段不完整")
        titles.add(title)
        canonical[rid] = (title, content)
        db_fields[rid] = (version_no, features)

    ordered_ids = list(canonical)
    stats["pages_checked"] = 0
    for n in range(SIZE // 100 + 1):  # Includes the empty page immediately after the last item.
        page = api(args.base, "GET", f"{path}/records?page={n}&size=100")
        require((page["page"], page["size"], page["total"]) == (n, 100, SIZE), f"第 {n} 页元数据不符")
        require([r["recordId"] for r in page["items"]] == ordered_ids[n*100:(n+1)*100],
                f"第 {n} 页的 ID、顺序或数量与数据库不符")
        for record in page["items"]:
            rid = record["recordId"]
            require(record["kbId"] == args.kb_id and record["indexStatus"] == "READY" and
                    (record["title"], record["content"]) == canonical[rid] and
                    (record["version"], record["features"]) == db_fields[rid], f"API 记录 {rid} 与数据库不符")
        stats["pages_checked"] += 1
    stats["passed"] = True
    return canonical


def model_snapshot(args):
    query = urlencode([("tag", tag) for tag in (args.meter_tag or ["gen_ai.request.model:text-embedding-v3"])])
    url = f"{(args.actuator or args.base.rstrip('/') + '/actuator').rstrip('/')}/metrics/{quote(args.meter, safe='')}?{query}"
    with urlopen(url, timeout=10) as response:
        payload = json.load(response)
    require(payload["baseUnit"] == "seconds", f"模型计时器的 baseUnit 不是 seconds: {payload.get('baseUnit')}")
    values = {m["statistic"]: m["value"] for m in payload["measurements"]}
    return {"calls": values["COUNT"], "seconds": values["TOTAL_TIME"]}


def sql_snapshot(conn):
    # Bind these patterns so that the observer's own query does not match them.
    row = conn.execute("""
        SELECT coalesce(sum(calls),0), coalesce(sum(total_exec_time),0)
        FROM pg_stat_statements WHERE dbid=(SELECT oid FROM pg_database WHERE datname=current_database())
          AND toplevel AND query ILIKE %s AND query ILIKE %s AND query ILIKE %s""",
        ("%WITH scored AS MATERIALIZED%", "%best_by_channel AS%", "%record_kb_segment%")).fetchone()
    reset = conn.execute("SELECT stats_reset FROM pg_stat_statements_info").fetchone()[0]
    return {"calls": int(row[0]), "seconds": float(row[1])/1000, "reset": str(reset)}


def snapshot(args, conn):
    result = {"utc": utc()}
    for name, read in (("model", lambda: model_snapshot(args)), ("sql", lambda: sql_snapshot(conn))):
        try:
            result[name] = read()
        except Exception as exc:
            # Preserve the independent end-to-end samples when either observer is unavailable.
            result[name] = {"error": str(exc)}
    return result


def segments(before, after):
    result = {}
    for name in ("model", "sql"):
        start, end = before[name], after[name]
        if "error" in start or "error" in end:
            result[name] = {"complete": False, "reason": "缺少同一轮的前后快照"}
            continue
        calls = end["calls"] - start["calls"]
        seconds = end["seconds"] - start["seconds"]
        complete = calls == 200 and seconds > 0 and start.get("reset") == end.get("reset")
        result[name] = {"calls": calls, "seconds": seconds, "complete": complete,
                        "mean_s": seconds/calls if complete else None}
    return result


def measure(args, conn, report, canonical):
    samples = read_questions(args.fixtures / "p2.jsonl")
    endpoint = f"{args.base.rstrip('/')}/api/record-kbs/{args.kb_id}/search"
    p2 = report["p2"]
    p2.update(endpoint=endpoint, concurrency=5, top_k=5, warmup=closed_loop(endpoint, samples[:20], canonical))
    p2["before"] = snapshot(args, conn)
    p2["start_utc"] = utc()
    p2["measured"] = closed_loop(endpoint, samples, canonical)
    p2["end_utc"] = utc()
    p2["after"] = snapshot(args, conn)
    summary = summarize(p2["measured"])
    p2.update(p95_s=summary["p95_s"], end_to_end_passed=summary["passed"], normal=summary["normal"],
              error_count=summary["error_count"], segments=segments(p2["before"], p2["after"]))
    p2["passed"] = p2["end_to_end_passed"] and all(s["complete"] for s in p2["segments"].values())


def run(args):
    report = {"started_utc": utc(), "kb_id": args.kb_id, "p1": {"passed": False},
              "p2": {"passed": False}, "passed": False}
    with args.output.open("x", encoding="utf-8") as out:
        try:
            env = environment(args.env)
            report["environment"] = env
            frozen_file = args.frozen or (args.fixtures / "frozen.json")
            frozen = frozen_configuration(frozen_file, env)
            report["frozen"] = frozen
            report["sha256"] = {"manifest": fingerprint(args.fixtures / "manifest.jsonl"),
                                "questions": fingerprint(args.fixtures / "p2.jsonl"),
                                "frozen": fingerprint(frozen_file)}
            with pg() as conn:
                canonical = capacity(args, conn, report)
                measure(args, conn, report, canonical)
            report["passed"] = report["p1"]["passed"] and report["p2"]["passed"]
        except KeyboardInterrupt:
            report["error"] = "使用者中止"
        except Exception as exc:
            report["error"] = f"{type(exc).__name__}: {exc}"
        finally:
            report["finished_utc"] = utc()
            json.dump(report, out, ensure_ascii=False, indent=2)
            out.write("\n")
    return report["passed"]


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("base")
    parser.add_argument("kb_id", type=int)
    parser.add_argument("fixtures", type=Path)
    parser.add_argument("env", type=Path)
    parser.add_argument("output", type=Path)
    parser.add_argument("--frozen", type=Path, help="01 的冻结阈值文件，默认取固定数据目录内的 frozen.json")
    parser.add_argument("--actuator", help="单实例验收应用的 Actuator 基地址，默认 BASE/actuator")
    parser.add_argument("--meter", default="gen_ai.client.operation")
    parser.add_argument("--meter-tag", action="append", help="Actuator 计时器标签，格式 key:value，可多次指定")
    args = parser.parse_args()
    raise SystemExit(0 if run(args) else 1)
