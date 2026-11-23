"""08 functional acceptance: Excel/manual parity, real QQ lookup, and deletion during import."""
import argparse
import json
import os
import time
from concurrent.futures import ThreadPoolExecutor
from datetime import datetime, timezone
from pathlib import Path
from tempfile import TemporaryDirectory
from uuid import uuid4

import psycopg

from acceptance import ApiError, api, pg, send, upload_request
from fixtures import load, qa, workbook

ROOT = "/api/record-kbs"


def require(condition, message):
    if not condition:
        raise ValueError(message)


def search(base, kb, row, record_id):
    hits = api(base, "POST", f"{ROOT}/{kb}/search", {"question": row["features"][0]})
    require(any(hit["recordId"] == record_id and "QQ" in hit["matchedRoutes"]
                and hit["content"] == row["content"] for hit in hits), f"QQ 未命中当前正文 #{record_id}")
    return [hit["recordId"] for hit in hits]


def wait_index(base, kb, expected, report):
    route = f"{ROOT}/{kb}/records"
    deadline = time.monotonic() + 120
    while time.monotonic() < deadline:
        page = api(base, "GET", route)
        require(page["total"] == 2 and len(page["items"]) == 2, "样本应恰有两条")
        by_title = {r["title"]: r for r in page["items"]}
        for row in expected:
            r = by_title[row["title"]]
            require(r["version"] == 1 and all(r[k] == row[k] for k in ("title", "content", "features")),
                    "回读字段或版本与样表不一致")
            require(r["indexStatus"] != "FAILED", f"索引失败 #{r['recordId']} {r['indexError']}")
            if r["indexStatus"] == "READY" and row["features"] and "first_qq" not in report:
                report["first_qq"] = search(base, kb, row, r["recordId"])
        if all(r["indexStatus"] == "READY" for r in by_title.values()):
            return {title: r["recordId"] for title, r in by_title.items()}
        time.sleep(2)
    raise TimeoutError(f"知识库 {kb} 的两条记录在 120 秒内未全部 READY")


def compare_segments(db, rows, imported, manual, report):
    evidence = []
    report["input_comparison"] = evidence
    for row in rows:
        ids = (imported[row["title"]], manual[row["title"]])
        pairs = db.execute("""
            WITH a AS (SELECT * FROM record_kb_segment WHERE record_id=%s),
                 b AS (SELECT * FROM record_kb_segment WHERE record_id=%s)
            SELECT version, kind, ordinal, a.embedding <=> b.embedding
            FROM a FULL JOIN b USING (version, kind, ordinal)
            ORDER BY kind, ordinal
        """, ids).fetchall()
        expected = [(1, "QA", 0)] + [(1, "QQ", i + 1) for i in range(len(row["features"]))]
        evidence.append({"record_ids": ids, "inputs": [qa(row), *row["features"]], "pairs": pairs})
        require([r[:3] for r in pairs] == expected, "两库的版本、QA/QQ 数量或问法顺序不符")
        require(all(r[3] is not None and abs(r[3]) <= 1e-6 for r in pairs), "同输入的对应向量不一致")


def wait_blocker(observer, gate_pid, predecessors, query_fragment, deadline):
    while time.monotonic() < deadline:
        waiting = observer.execute("""
            SELECT pid, lower(query), pg_blocking_pids(pid)
            FROM pg_stat_activity
            WHERE datname=current_database() AND wait_event_type='Lock' AND pid<>%s
        """, (gate_pid,)).fetchall()
        for pid, statement, blockers in waiting:
            if statement and query_fragment in statement and predecessors.intersection(blockers):
                return {"pid": pid, "sql": statement, "blocked_by": blockers}
        time.sleep(.1)
    raise TimeoutError(f"未观察到锁竞争（{query_fragment}），本轮无法判定通过")


def race_delete(base, kb, name, req, observer, evidence):
    # Hold the target row until the HTTP import and DELETE are both visible waiting in PostgreSQL.
    with ThreadPoolExecutor(max_workers=2) as pool:
        with psycopg.connect(os.environ["PILOT_PG_LOCK_DSN"], connect_timeout=5) as gate:
            gate.execute("SET LOCAL lock_timeout = '5s'")
            locked = gate.execute("SELECT id FROM record_kb WHERE id=%s AND name=%s FOR UPDATE",
                                  (kb, name)).fetchone()
            require(locked == (kb,), "锁连接未找到本轮测试库")
            pid = gate.info.backend_pid
            upload = pool.submit(send, req, timeout=45)
            import_wait = wait_blocker(observer, pid, {pid}, "record_kb", time.monotonic() + 10)
            evidence["import_lock"] = import_wait
            deletion = pool.submit(api, base, "DELETE", f"{ROOT}/{kb}", timeout=45)
            evidence["delete_lock"] = wait_blocker(observer, pid, {pid, import_wait["pid"]},
                                                    "delete from record_kb", time.monotonic() + 10)
        # The gate transaction has now released its lock.
        deletion.result()
        try:
            receipt = upload.result()
        except ApiError as exc:
            if exc.code != 404:
                raise
            evidence["import_result"] = {"code": 404}
        else:
            evidence["import_result"] = receipt
            require(receipt["outcome"] == "IMPORTED" and receipt["addedRows"] == 1, "并发导入回执异常")


def run(base, report):
    rows = load("records")
    by_key = {row["key"]: row for row in rows}
    batch = [by_key["R01"], by_key["R08"]]
    require([len(row["features"]) for row in batch] == [2, 0], "01 数据变更，请更新两行样本")
    created = report["created_kbs"] = []
    try:
        with pg() as db, TemporaryDirectory() as folder:
            token = uuid4().hex[:12]
            for source in ("excel", "manual"):
                name = f"08-smoke-{source}-{token}"
                created.append(api(base, "POST", ROOT, {"name": name})["kbId"])
            kb, peer = created
            bindings = db.execute("""
                SELECT provider_id, embedding_model, embedding_dimensions, template_version FROM record_kb
                WHERE id IN (%s,%s) ORDER BY id
            """, (kb, peer)).fetchall()
            require(len(bindings) == 2 and bindings[0] == bindings[1] and
                    bindings[0] == ("dashscope", "text-embedding-v3", 1024, "record-kb-v1"), "模型或模板绑定不符")
            report["binding"] = bindings[0]
            path = Path(folder) / "two.xlsx"
            workbook(path, batch)
            receipt = send(upload_request(base, kb, path))
            report["two_row_receipt"] = receipt
            require(receipt["outcome"] == "IMPORTED" and receipt["addedRows"] == 2, "需要首次导入两行")
            report["excel"] = {}
            imported = wait_index(base, kb, batch, report["excel"])
            for row in batch:
                api(base, "POST", f"{ROOT}/{peer}/records", {k: row[k] for k in ("title", "content", "features")})
            report["manual"] = {}
            manual = wait_index(base, peer, batch, report["manual"])
            compare_segments(db, batch, imported, manual, report)
            race_path = Path(folder) / "race.xlsx"
            workbook(race_path, [by_key["R02"]])
            report["deletion_race"] = {}
            race_delete(base, kb, f"08-smoke-excel-{token}", upload_request(base, kb, race_path),
                        db, report["deletion_race"])
            try:
                api(base, "GET", f"{ROOT}/{kb}")
            except ApiError as exc:
                if exc.code != 404:
                    raise
            else:
                raise ValueError("删除后库仍可读取")
            counts = db.execute("""
                SELECT (SELECT count(*) FROM record_kb WHERE id=%s),
                       (SELECT count(*) FROM record_kb_record WHERE kb_id=%s),
                       (SELECT count(*) FROM record_kb_import WHERE kb_id=%s),
                       (SELECT count(*) FROM record_kb_segment s
                        WHERE s.record_id=ANY(%s) OR NOT EXISTS (
                           SELECT 1 FROM record_kb_record r WHERE r.id=s.record_id))
            """, (kb, kb, kb, list(imported.values()))).fetchone()
            report["remaining"] = dict(zip(("libraries", "records", "receipts", "known_or_orphan_segments"), counts))
            require(not any(counts), "库级联删除后存在残留")
            report["peer_qq_after_delete"] = search(base, peer, batch[0], manual[batch[0]["title"]])
    finally:
        cleanup_errors = []
        for kb in reversed(created):
            try:
                api(base, "DELETE", f"{ROOT}/{kb}")
            except ApiError as exc:
                if exc.code != 404:
                    cleanup_errors.append({"kb": kb, "reason": str(exc)})
            except Exception as exc:
                cleanup_errors.append({"kb": kb, "reason": str(exc)})
        report["cleanup_errors"] = cleanup_errors


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("base")
    parser.add_argument("output", type=Path)
    args = parser.parse_args()
    result = {"started_utc": datetime.now(timezone.utc).isoformat(), "passed": False}
    # Reserve a fresh report before creating any remote data.
    with args.output.open("x", encoding="utf-8") as handle:
        try:
            run(args.base.rstrip("/"), result)
            result["passed"] = not result["cleanup_errors"]
        except Exception as exc:
            result["error"] = f"{type(exc).__name__}: {exc}"
        finally:
            json.dump(result, handle, ensure_ascii=False, indent=2)
            handle.write("\n")
    raise SystemExit(0 if result["passed"] else 1)
