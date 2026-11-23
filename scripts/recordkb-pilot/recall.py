"""Calibrate on dev or evaluate a sealed configuration on a separate holdout."""

import argparse
import hashlib
import json
from pathlib import Path

import numpy as np

from fixtures import DATA, load, qa
from provider import DIMENSIONS, MODEL, TEMPLATE, embed

GRID = [n / 100 for n in range(0, 101, 2)]


def digest(name):
    return hashlib.sha256((DATA / (name + ".jsonl")).read_bytes()).hexdigest()


def signed_inputs():
    return {"dataset": "interview-v1", "model": MODEL, "dimensions": DIMENSIONS, "template": TEMPLATE,
            "corpus_sha256": digest("records"), "dev_sha256": digest("dev"), "holdout_sha256": digest("holdout")}


def validate(corpus, dev, holdout):
    keys = {r["key"] for r in corpus}
    indexed = {f for r in corpus for f in r["features"]}
    queries = [r["q"] for r in dev + holdout]
    if len(keys) != len(corpus) or len(queries) != len(set(queries)) or indexed.intersection(queries):
        raise ValueError("记录键重复、问题跨集重复或与索引问法相同")
    if any(set(r["expected"]) - keys for r in dev + holdout):
        raise ValueError("标注包含未知记录键")


def score(corpus, samples):
    texts = [s["q"] for s in samples]
    for row in corpus:
        texts.extend([row["content"], qa(row), *row["features"]])
    unique = list(dict.fromkeys(texts))
    lookup = {}
    for start in range(0, len(unique), 10):
        chunk = unique[start:start+10]
        vectors, _ = embed(chunk)
        for text, vector in zip(chunk, vectors):
            v = np.array(vector, dtype=np.float64)
            lookup[text] = v / np.linalg.norm(v)
    queries = np.array([lookup[s["q"]] for s in samples])
    result = []
    for r in corpus:
        features = r["features"]
        qq = np.full(len(samples), -np.inf)
        if features:
            qq = (queries @ np.array([lookup[f] for f in features]).T).max(axis=1)
        result.append([queries @ lookup[r["content"]], queries @ lookup[qa(r)], qq])
    # channel x question x record
    return np.array(result).transpose(1, 2, 0)


def passing(scores, threshold):
    return np.where(scores >= threshold, scores, -np.inf)


def evaluate(scores, keys, samples):
    details = []
    positive = negative = hit1 = false_positives = 0
    recall = reciprocal = 0.0
    for values, sample in zip(scores, samples):
        ordered = sorted(((key, float(v)) for key, v in zip(keys, values) if np.isfinite(v)),
                         key=lambda item: (-item[1], item[0]))
        ids = [key for key, _ in ordered]
        relevant = set(sample["expected"])
        if relevant:
            positive += 1
            hit1 += int(bool(ids) and ids[0] in relevant)
            recall += len(relevant.intersection(ids[:5])) / len(relevant)
            first = next((i for i, key in enumerate(ids, start=1) if key in relevant), None)
            reciprocal += 1/first if first else 0
        else:
            negative += 1
            false_positives += int(bool(ids))
        details.append({**sample, "top5": ordered[:5]})
    def rate(numerator, denominator):
        return {"numerator": numerator, "denominator": denominator,
                "rate": numerator/denominator if denominator else None}
    return {"hit1": rate(hit1, positive), "recall5": rate(recall, positive),
            "mrr": rate(reciprocal, positive), "out_of_scope_false_positive": rate(false_positives, negative),
            "rankings": details}


def calibrate(scores, keys, samples):
    def objective(t):
        metrics = evaluate(passing(scores, t), keys, samples)
        return (metrics["hit1"]["rate"] - metrics["out_of_scope_false_positive"]["rate"],
                metrics["recall5"]["rate"], metrics["mrr"]["rate"], t)
    return max(GRID, key=objective)


def run(mode, freeze_path, output):
    if freeze_path.resolve() == output.resolve():
        raise ValueError("冻结配置和运行报告需要两个不同路径")
    corpus = load("records")
    dev, holdout = load("dev"), load("holdout")
    validate(corpus, dev, holdout)
    samples = dev if mode == "dev" else holdout
    keys = [r["key"] for r in corpus]
    signature = signed_inputs()
    if mode == "holdout":
        frozen = json.loads(freeze_path.read_text())
        if frozen["inputs"] != signature:
            raise ValueError("冻结配置的语料、模型、开发集、保留集或模板与当前输入不符")
    elif freeze_path.exists():
        raise ValueError("冻结文件已存在，请选择新的输出目录以保留原有基线")
    a, b, c = score(corpus, samples)
    if mode == "dev":
        thresholds = {channel: calibrate(values, keys, dev) for channel, values in
                      (("content", a), ("qa", b), ("qq", c))}
        frozen = {"inputs": signature, "thresholds": thresholds}
    thresholds = frozen["thresholds"]
    ranked_a = passing(a, thresholds["content"])
    ranked_b = passing(b, thresholds["qa"])
    ranked_c = passing(c, thresholds["qq"])
    reports = {name: evaluate(values, keys, samples) for name, values in
               (("A", ranked_a), ("B", ranked_b), ("C", ranked_c), ("D", np.maximum(ranked_b, ranked_c)))}
    for report in reports.values():
        report["examples_to_review"] = [r for r in report["rankings"] if (
            (r["expected"] and (not r["top5"] or r["top5"][0][0] not in r["expected"]))
            or (not r["expected"] and r["top5"])
            or (set(r["expected"]) - {key for key, _ in r["top5"]}))][:5]
    if mode == "dev":
        with freeze_path.open("x") as file:
            file.write(json.dumps(frozen, ensure_ascii=False, indent=2) + "\n")
    improvements = {}
    for name1, name2 in (("A", "B"), ("B", "D")):
        gained, lost = [], []
        for left, right in zip(reports[name1]["rankings"], reports[name2]["rankings"]):
            left_hit = bool(left["top5"] and left["top5"][0][0] in left["expected"])
            right_hit = bool(right["top5"] and right["top5"][0][0] in right["expected"])
            if left_hit != right_hit:
                (gained if right_hit else lost).append({"q": left["q"], "group": left["group"]})
        improvements[name1 + "_to_" + name2] = {"gained_first": gained, "lost_first": lost}
    output.write_text(json.dumps({"split": mode, "sample_count": len(samples), "split_sha256": digest(mode),
                                  **frozen, "comparisons": improvements, "variants": reports},
                                 ensure_ascii=False, indent=2) + "\n")


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("mode", choices=("dev", "holdout"))
    parser.add_argument("frozen", type=Path)
    parser.add_argument("output", type=Path)
    args = parser.parse_args()
    run(args.mode, args.frozen, args.output)
