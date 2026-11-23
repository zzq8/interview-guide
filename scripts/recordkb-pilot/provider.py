"""DashScope OpenAI-compatible embeddings for the isolated V1 experiment."""

import json
import math
import os
import time
from pathlib import Path
from urllib.error import HTTPError, URLError
from urllib.request import HTTPRedirectHandler, Request, build_opener

MODEL = "text-embedding-v3"
DIMENSIONS = 1024
TEMPLATE = "record-kb-v1"
ENDPOINT = "https://dashscope.aliyuncs.com/compatible-mode/v1/embeddings"
ROOT = Path(__file__).resolve().parents[2]


class NoRedirect(HTTPRedirectHandler):
    def redirect_request(self, *args):
        return None


def api_key():
    value = os.getenv("AI_BAILIAN_API_KEY")
    if value:
        return value
    path = ROOT / ".env"
    for line in path.read_text().splitlines() if path.is_file() else ():
        if line.startswith("AI_BAILIAN_API_KEY="):
            return line.partition("=")[2].strip().strip("\"'")
    raise ValueError("请在环境中设置 AI_BAILIAN_API_KEY")


def embed(texts):
    if not 1 <= len(texts) <= 10:
        raise ValueError("每批须有 1–10 条输入")
    payload = {"model": MODEL, "input": texts, "dimensions": DIMENSIONS, "encoding_format": "float"}
    request = Request(ENDPOINT, data=json.dumps(payload).encode(),
                      headers={"Authorization": "Bearer " + api_key(), "Content-Type": "application/json"})
    opener = build_opener(NoRedirect())
    rate_limits = 0
    for attempt in range(4):
        try:
            with opener.open(request, timeout=30) as response:
                result = json.load(response)
                limits = {k.lower(): v for k, v in response.headers.items() if "ratelimit" in k.lower()}
            break
        except HTTPError as error:
            if error.code == 429:
                rate_limits += 1
            if error.code not in (429, 500, 502, 503, 504) or attempt == 3:
                raise RuntimeError(f"DashScope HTTP {error.code}") from None
            delay = error.headers.get("Retry-After", "")
            time.sleep(float(delay) if delay.isdigit() else 2 ** attempt)
        except (TimeoutError, URLError):
            if attempt == 3:
                raise
            time.sleep(2 ** attempt)
    rows = sorted(result["data"], key=lambda row: row["index"])
    if result["model"] != MODEL or [row["index"] for row in rows] != list(range(len(texts))):
        raise ValueError("模型或输出序号与请求不符")
    vectors = [row["embedding"] for row in rows]
    for vector in vectors:
        if len(vector) != DIMENSIONS or not all(map(math.isfinite, vector)) or not any(vector):
            raise ValueError("返回无效余弦向量")
    return vectors, {"retries": attempt, "rate_limit_count": rate_limits, "tokens": result["usage"]["total_tokens"], "quota_headers": limits}


if __name__ == "__main__":
    vectors, stats = embed(["线程关闭后如何处理新请求？"])
    print(MODEL, len(vectors[0]), stats)
