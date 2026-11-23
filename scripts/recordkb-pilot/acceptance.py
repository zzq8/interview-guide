"""Shared access to the deployed API, read-only PostgreSQL and ticket 01 fixtures."""

import json
import math
import os
from pathlib import Path
from urllib.request import Request, urlopen
from uuid import uuid4

from provider import DIMENSIONS, MODEL, TEMPLATE


class ApiError(RuntimeError):
    def __init__(self, code, message):
        self.code = code
        super().__init__(f"业务码 {code}: {message}")


def send(request, timeout=30):
    with urlopen(request, timeout=timeout) as response:
        envelope = json.loads(response.read())
    if not isinstance(envelope, dict) or "code" not in envelope:
        raise ValueError("应用未返回 Result 业务响应")
    if envelope["code"] != 200:
        raise ApiError(envelope["code"], envelope.get("message", ""))
    return envelope["data"]


def api(base, method, path, payload=None, timeout=30):
    headers = {"Accept": "application/json"}
    body = None
    if payload is not None:
        headers["Content-Type"] = "application/json"
        body = json.dumps(payload, ensure_ascii=False).encode("utf-8")
    return send(Request(base.rstrip("/") + path, data=body, headers=headers, method=method), timeout)


def upload_request(base, kb_id, path):
    """Prepare all bytes locally so P3 can start its clock immediately before sending."""
    boundary = "recordkb-" + uuid4().hex
    intro = (f"--{boundary}\r\n"
             'Content-Disposition: form-data; name="file"; filename="records.xlsx"\r\n'
             "Content-Type: application/vnd.openxmlformats-officedocument.spreadsheetml.sheet\r\n\r\n")
    body = intro.encode() + Path(path).read_bytes() + f"\r\n--{boundary}--\r\n".encode()
    return Request(f"{base.rstrip('/')}/api/record-kbs/{kb_id}/imports", data=body,
                   headers={"Content-Type": f"multipart/form-data; boundary={boundary}"}, method="POST")


def pg():
    import psycopg

    connection = psycopg.connect(os.environ["PILOT_PG_DSN"], autocommit=True, connect_timeout=10)
    try:
        connection.execute("SET default_transaction_read_only = on")
        return connection
    except Exception:
        connection.close()
        raise


def manifest(directory):
    with (Path(directory) / "manifest.jsonl").open(encoding="utf-8") as source:
        rows = [json.loads(line) for line in source]
    if len(rows) != 10000 or len({r["title"] for r in rows}) != 10000:
        raise ValueError("请使用 01 生成的 10,000 行唯一标题清单")
    if any(r["key"] != f"L{i:05d}" for i, r in enumerate(rows, 1)):
        raise ValueError("清单记录键缺失或排序与 01 不一致")
    return rows


def environment(path):
    data = json.loads(Path(path).read_text(encoding="utf-8"))
    text_fields = ("storage", "network", "provider", "model", "region", "revision", "rate_limit_observation")
    numeric_fields = ("vcpus", "memory_gib", "consumers", "qa_threshold", "qq_threshold", "quota_rpm", "quota_tpm")
    for key in text_fields:
        if not isinstance(data.get(key), str) or not data[key].strip():
            raise ValueError(f"环境文件须填写 {key}")
    for key in numeric_fields:
        value = data.get(key)
        if key in ("quota_rpm", "quota_tpm") and key in data and value is None:
            continue
        if type(value) not in (float, int) or not math.isfinite(value):
            raise ValueError(f"环境文件须填写数值 {key}")
        if key.endswith("_threshold"):
            if not -1 <= value <= 1:
                raise ValueError(f"{key} 应在 [-1,1] 内")
        elif value <= 0:
            raise ValueError(f"{key} 必须大于零")
    if type(data["consumers"]) is not int:
        raise ValueError("consumers 应为实际消费者数（整数）")
    return {key: data[key] for key in (*text_fields, *numeric_fields)}


def frozen_configuration(path, env):
    frozen = json.loads(path.read_text(encoding="utf-8"))
    if (env["provider"] != "dashscope" or env["model"] != MODEL or
            (frozen["inputs"]["model"], frozen["inputs"]["dimensions"], frozen["inputs"]["template"])
            != (MODEL, DIMENSIONS, TEMPLATE)):
        raise ValueError("冻结实验或环境声明与验收供应商、模型、模板或维度不符")
    if (frozen["thresholds"]["qa"], frozen["thresholds"]["qq"]) != (env["qa_threshold"], env["qq_threshold"]):
        raise ValueError("01 冻结阈值与运行环境声明不一致")
    return frozen
