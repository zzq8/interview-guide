"""Generate the XLSX fixtures, row manifest and P2 questions from fixed inputs."""

import argparse
import io
import json
import re
from datetime import datetime
from pathlib import Path
from zipfile import ZIP_DEFLATED, ZipFile, ZipInfo

from openpyxl import Workbook

DATA = Path(__file__).with_name("data")


def load(name):
    return [json.loads(line) for line in (DATA / (name + ".jsonl")).read_text().splitlines()]


def qa(record):
    return f"标题：{record['title']}\n正文：{record['content']}"


def jsonl(path, rows):
    path.write_text("".join(json.dumps(r, ensure_ascii=False) + "\n" for r in rows))


def workbook(path, records):
    book = Workbook()
    sheet = book.active
    sheet.title = "面试知识"
    sheet.append(["title", "content", "features"])
    for r in records:
        sheet.append([r["title"], r["content"], "\n".join(r["features"])])
    # Stable raw file bytes make same-library replay reproducible.
    book.properties.created = datetime(2026, 1, 1)
    buffer = io.BytesIO()
    book.save(buffer)
    with ZipFile(buffer) as source, ZipFile(path, "w") as target:
        for name in sorted(source.namelist()):
            data = source.read(name)
            if name == "docProps/core.xml":
                data = re.sub(rb"(<dcterms:modified[^>]*>)[^<]+", rb"\g<1>2026-01-01T00:00:00Z", data)
            target.writestr(ZipInfo(name), data, compress_type=ZIP_DEFLATED)


def load_record(number, corpus):
    example = corpus[(number - 1) % len(corpus)]
    case = f"演练单{number:05d}"
    topic = example["title"]
    content = (f"{case}的面试题目是{topic}。标准答案如下。{example['content']}"
               "面试时先说明题设中的触发条件，再描述系统实际会采取的动作，最后交代调用方可以观察到的结果。"
               "请根据本题场景作答，避免将相似概念的结论混在一起。")
    features = [f"{case}的{topic}该怎样回答？", f"请概述{case}的触发条件和行为。", f"复习{case}时应当怎样区分相似情形？"]
    return {"key": f"L{number:05d}", "title": f"{case} · {topic}", "content": content, "features": features}


def generate(directory):
    directory.mkdir(parents=True, exist_ok=True)
    corpus = load("records")
    workbook(directory / "semantic.xlsx", corpus)
    rows = [load_record(n, corpus) for n in range(1, 10001)]
    jsonl(directory / "manifest.jsonl", rows)
    for start in range(0, 10000, 1000):
        workbook(directory / f"p1-{start//1000 + 1:02}.xlsx", rows[start:start + 1000])
    workbook(directory / "prefill-9001-9900.xlsx", rows[9000:9900])
    workbook(directory / "p3-100.xlsx", rows[9900:])
    workbook(directory / "p3-1000.xlsx", rows[9000:])
    p2 = [{"q": rows[n]["features"][0], "expected": [rows[n]["key"]]} for n in range(0, 10000, 59)]
    for topic in ("红黑树", "二叉堆", "一致性哈希", "跳表", "位图", "布谷鸟过滤器"):
        for question in ("最坏复杂度如何分析？", "在分布式索引里如何使用？", "怎样用 Go 实现？",
                         "可以怎样压缩内存占用？", "遇到值冲突时如何调试？"):
            p2.append({"q": f"{topic}{question}", "expected": []})
    jsonl(directory / "p2.jsonl", p2)


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("directory", type=Path)
    generate(parser.parse_args().directory)
