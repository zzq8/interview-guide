"""Run P2 after ticket 04 supplies the real API and P1 has been populated."""

import argparse
import json
import math
import threading
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path
from time import perf_counter
from urllib.error import HTTPError, URLError
from urllib.request import Request, urlopen


def request_one(endpoint, sample):
    request = Request(endpoint, data=json.dumps({"question": sample["q"], "topK": 5}).encode(),
                      headers={"Content-Type": "application/json"})
    start = perf_counter()
    error = None
    ids = []
    try:
        with urlopen(request, timeout=30) as response:
            body = response.read()
        elapsed = perf_counter() - start
        result = json.loads(body)
        if result["code"] != 200 or not isinstance(result["data"], list):
            raise ValueError(f"搜索响应无效，业务码 {result.get('code')}")
        ids = [record["recordId"] for record in result["data"]]
    except (HTTPError, URLError, TimeoutError, ValueError, KeyError, TypeError) as failure:
        elapsed = perf_counter() - start
        error = str(failure)
    return {**sample, "elapsed_s": elapsed, "error": error, "record_ids": ids}


def closed_loop(endpoint, samples):
    # Start five independent clients together, each waiting for its previous response.
    barrier = threading.Barrier(5)
    def client(n):
        barrier.wait()
        return [request_one(endpoint, sample) for sample in samples[n::5]]
    with ThreadPoolExecutor(max_workers=5) as pool:
        groups = list(pool.map(client, range(5)))
    return [sample for group in groups for sample in group]


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("base", help="应用地址，例如 http://localhost:8080")
    parser.add_argument("kb_id", type=int)
    parser.add_argument("questions", type=Path)
    parser.add_argument("output", type=Path)
    args = parser.parse_args()
    endpoint = args.base.rstrip("/") + f"/api/record-kbs/{args.kb_id}/search"
    questions = [json.loads(line) for line in args.questions.read_text().splitlines()]
    if len(questions) != 200 or len({q["q"] for q in questions}) != 200:
        raise ValueError("P2 要求 200 条不同的问题")
    warmup = closed_loop(endpoint, questions[:20])
    samples = closed_loop(endpoint, questions)
    normal = [s["elapsed_s"] for s in samples if s["error"] is None]
    p95 = sorted(normal)[math.ceil(.95 * 200)-1] if len(normal) == 200 else None
    report = {"endpoint": endpoint, "p95_s": p95, "passed": p95 is not None and p95 <= 2,
              "normal": len(normal), "warmup": warmup, "measured": samples}
    args.output.write_text(json.dumps(report, ensure_ascii=False, indent=2) + "\n")
    raise SystemExit(0 if report["passed"] else 1)
