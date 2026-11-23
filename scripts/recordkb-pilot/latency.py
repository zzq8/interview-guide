"""P2 client timing, also importable by the full 07 acceptance driver."""

import argparse
from concurrent.futures import ThreadPoolExecutor
from datetime import datetime, timezone
from http.client import HTTPException
import json
from pathlib import Path
import threading
from time import perf_counter
from urllib.error import HTTPError, URLError
from urllib.request import Request, urlopen


def read_questions(path):
    questions = [json.loads(line) for line in path.read_text(encoding="utf-8").splitlines()]
    if len(questions) != 200 or len({sample["q"] for sample in questions}) != 200:
        raise ValueError("P2 要求 200 条不同的问题")
    for sample in questions:
        if not isinstance(sample["q"], str) or not sample["q"].strip() or not isinstance(sample["expected"], list):
            raise ValueError("每道题须含问题文本和 expected 数组")
    if not any(q["expected"] for q in questions) or all(q["expected"] for q in questions):
        raise ValueError("P2 需要同时包含库内题与库外题")
    return questions


def request_one(endpoint, sample, canonical=None):
    request = Request(endpoint, data=json.dumps({"question": sample["q"], "topK": 5}).encode(),
                      headers={"Content-Type": "application/json"})
    row = {**sample, "started_utc": datetime.now(timezone.utc).isoformat(),
           "error": None, "record_ids": [], "http_status": None, "business_code": None}
    start = perf_counter()
    finish = None
    try:
        with urlopen(request, timeout=30) as response:
            row["http_status"] = response.status
            body = response.read()
            finish = perf_counter()
        row["response_bytes"] = len(body)
        result = json.loads(body)
        row["business_code"] = result["code"]
        if response.status != 200 or result["code"] != 200 or not isinstance(result.get("data"), list):
            raise ValueError(f"检索业务返回 {result.get('code')}，{result.get('message', '')}")
        hits = result["data"]
        ids = [hit["recordId"] for hit in hits]
        if len(ids) > 5 or len(set(ids)) != len(ids):
            raise ValueError("Top 5 出现重复记录或返回数超过 5")
        for hit in hits:
            if not isinstance(hit["title"], str) or not isinstance(hit["content"], str) or not hit["content"]:
                raise ValueError("命中缺少标题或正文")
            if canonical is not None and canonical.get(hit["recordId"]) != (hit["title"], hit["content"]):
                raise ValueError(f"命中记录 {hit['recordId']} 与 P1 满量库正文或标题不一致")
        row["record_ids"] = ids
    except HTTPError as failure:
        row["http_status"] = failure.code
        row["error"] = str(failure)
        failure.close()
    except (URLError, OSError, HTTPException, ValueError, KeyError, TypeError) as failure:
        row["error"] = str(failure)
    row["elapsed_s"] = (finish if finish is not None else perf_counter()) - start
    return row


def closed_loop(endpoint, samples, canonical=None):
    barrier = threading.Barrier(5)

    def client(n):
        barrier.wait()
        results = []
        for i in range(n, len(samples), 5):
            results.append({**request_one(endpoint, samples[i], canonical), "client": n + 1, "sequence": i + 1})
        return results

    with ThreadPoolExecutor(max_workers=5) as pool:
        groups = list(pool.map(client, range(5)))
    return sorted((sample for group in groups for sample in group), key=lambda s: s["sequence"])


def summarize(samples):
    normal = [sample["elapsed_s"] for sample in samples if sample["error"] is None]
    p95 = sorted(normal)[189] if len(normal) == len(samples) == 200 else None
    return {"p95_s": p95, "passed": p95 is not None and p95 <= 2, "normal": len(normal),
            "error_count": len(samples) - len(normal)}


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("base", help="应用地址，例如 http://localhost:8080")
    parser.add_argument("kb_id", type=int)
    parser.add_argument("questions", type=Path)
    parser.add_argument("output", type=Path)
    args = parser.parse_args()
    endpoint = args.base.rstrip("/") + f"/api/record-kbs/{args.kb_id}/search"
    questions = read_questions(args.questions)
    warmup = closed_loop(endpoint, questions[:20])
    samples = closed_loop(endpoint, questions)
    report = {"endpoint": endpoint, "warmup": warmup, "measured": samples, **summarize(samples)}
    args.output.write_text(json.dumps(report, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    raise SystemExit(0 if report["passed"] else 1)
