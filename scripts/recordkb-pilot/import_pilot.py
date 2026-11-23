"""Measure an isolated 100-row XLSX to real model to durable vector commit pipeline."""

import argparse
import json
import math
import platform
from queue import SimpleQueue
from concurrent.futures import ThreadPoolExecutor
from datetime import datetime, timezone
from pathlib import Path
from statistics import mean
from time import perf_counter

from openpyxl import load_workbook

from fixtures import qa
from pilot_db import storage
from provider import DIMENSIONS, MODEL, TEMPLATE, embed


def run(path, consumers, kind):
    if consumers < 1:
        raise ValueError("消费者数须大于零")
    with storage(kind, consumers) as db:
        writers = SimpleQueue()
        for conn in db.connections:
            writers.put(conn)
        started = perf_counter()
        book = load_workbook(path, read_only=True)
        sheet = iter(book.active.values)
        if next(sheet) != ("title", "content", "features"):
            raise ValueError("样表表头不匹配")
        rows = [dict(title=title, content=content, features=features.splitlines()) for title, content, features in sheet]
        book.close()
        if len(rows) != 100 or any(len(r["features"]) != 3 or len({f.strip() for f in r["features"] if f.strip()}) != 3 for r in rows):
            raise ValueError("短测要求 100 行且每行均含 3 个不同问法")
        available = perf_counter()

        def consume(item):
            i, row = item
            begin = perf_counter()
            vectors, stats = embed([qa(row), *row["features"]])
            encoded = perf_counter()
            writer = writers.get()
            try:
                db.commit_record(writer, i, vectors)
            finally:
                writers.put(writer)
            done = perf_counter()
            return {"row": i, "queue_s": begin-available, "embedding_s": encoded-begin,
                    "commit_s": done-encoded, "ready_s": done-started, **stats}

        pool = ThreadPoolExecutor(max_workers=consumers)
        try:
            measured = list(pool.map(consume, enumerate(rows, start=1)))
        finally:
            pool.shutdown(wait=True, cancel_futures=True)
        stored = db.counts()
        if stored != (400, 100, 300):
            raise ValueError(f"提交数量不符 {stored}")
        elapsed = perf_counter() - started
    summary = {}
    for key in ("queue_s", "embedding_s", "commit_s"):
        times = sorted(row[key] for row in measured)
        summary[key] = {"mean": mean(times), "p95": times[math.ceil(.95*len(times))-1], "max": max(times)}
    tokens = sum(row["tokens"] for row in measured)
    return {"timestamp": datetime.now(timezone.utc).isoformat(), "machine": platform.platform(),
            "python": platform.python_version(), "store": kind, "database_versions": db.versions, "model": MODEL, "dimensions": DIMENSIONS,
            "template": TEMPLATE, "consumers": consumers, "rows": len(rows), "segments": stored[0],
            "tokens": tokens, "tokens_per_minute": tokens * 60 / elapsed,
            "retries": sum(r["retries"] for r in measured),
            "rate_limit_count": sum(r["rate_limit_count"] for r in measured),
            "parse_s": available-started, "first_commit_s": min(r["ready_s"] for r in measured), "total_s": elapsed,
            "rows_per_minute": len(rows)*60/elapsed, "segments_per_minute": stored[0]*60/elapsed,
            "timings": summary, "samples": measured}


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("xlsx", type=Path)
    parser.add_argument("out", type=Path)
    parser.add_argument("--consumers", type=int, default=1)
    parser.add_argument("--store", choices=("sqlite", "postgres"), default="sqlite")
    args = parser.parse_args()
    result = run(args.xlsx, args.consumers, args.store)
    args.out.write_text(json.dumps(result, ensure_ascii=False, indent=2) + "\n")
    print({k: v for k, v in result.items() if k != "samples"})
