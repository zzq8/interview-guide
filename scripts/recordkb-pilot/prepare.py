"""Build one fresh P1/P3 baseline using the real import API. Keep its ID even on failure."""

import argparse
import json
from datetime import datetime, timezone
from pathlib import Path
from time import monotonic, sleep
from uuid import uuid4

from acceptance import api, manifest, send, upload_request


def prepare(args, report, save):
    manifest(args.fixtures)
    files = [(f"p1-{i:02}.xlsx", 1000) for i in range(1, 10)]
    if args.profile == "p1":
        files.append(("p1-10.xlsx", 1000))
    elif args.profile == "p3-100":
        files.append(("prefill-9001-9900.xlsx", 900))
    for name, _ in files:
        if not (args.fixtures / name).is_file():
            raise ValueError(f"缺少 01 样表 {name}")
    expected = sum(count for _, count in files)
    name = f"结构化知识库验收-{args.profile}-{uuid4().hex[:12]}"
    library = api(args.base, "POST", "/api/record-kbs", {"name": name})
    kb_id = library["kbId"]
    report.update(kb_id=kb_id, library=name, expected_rows=expected)
    save()
    print(f"已建专用库 kb_id={kb_id}", flush=True)
    for filename, count in files:
        receipt = send(upload_request(args.base, kb_id, args.fixtures / filename), timeout=300)
        report["imports"].append({"workbook": filename, "receipt": receipt})
        save()
        if (receipt["outcome"], receipt["importedRows"], receipt["addedRows"]) != ("IMPORTED", count, count):
            raise ValueError(f"{filename} 未按预期首次导入 {count} 行")
    deadline = monotonic() + args.wait_seconds
    while True:
        detail = api(args.base, "GET", f"/api/record-kbs/{kb_id}")
        statuses = detail["statusCounts"]
        report["status_counts"] = statuses
        save()
        if detail["recordCount"] != expected or statuses["FAILED"]:
            raise ValueError("底库记录总数不符或含有失败记录，请检查库详情")
        if statuses == {"READY": expected, "PENDING": 0, "FAILED": 0, "PROCESSING": 0}:
            return
        if monotonic() >= deadline:
            raise TimeoutError("等待全部底库记录 READY 超时")
        sleep(5)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("base")
    parser.add_argument("profile", choices=["p1", "p3-100", "p3-1000"])
    parser.add_argument("fixtures", type=Path)
    parser.add_argument("output", type=Path)
    parser.add_argument("--wait-seconds", type=int, default=4 * 3600)
    args = parser.parse_args()
    if args.wait_seconds < 1:
        parser.error("--wait-seconds 必须大于零")
    args.output.parent.mkdir(parents=True, exist_ok=True)
    report = {"started": datetime.now(timezone.utc).isoformat(), "profile": args.profile,
              "base": args.base, "ready": False, "imports": []}
    # Reserve the report name before creating a library. Checkpoints retain IDs on interruption.
    with args.output.open("x", encoding="utf-8") as target:
        json.dump(report, target, ensure_ascii=False)

    def save():
        temp = args.output.with_suffix(args.output.suffix + ".tmp")
        temp.write_text(json.dumps(report, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
        temp.replace(args.output)

    try:
        prepare(args, report, save)
        report["ready"] = True
    except (Exception, KeyboardInterrupt) as failure:
        report["error"] = str(failure) or type(failure).__name__
    finally:
        save()
    if not report["ready"]:
        raise SystemExit(report["error"])


if __name__ == "__main__":
    main()
