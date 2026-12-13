"""本地 embedding 服务：bge-small-zh-v1.5（512 维归一化向量）。

用法（先激活 ai\\.venv 虚拟环境）：
    set HF_ENDPOINT=https://hf-mirror.com
    python embedding_server.py
接口：
    GET  /health         服务状态
    POST /embed          {"texts": ["...", ...]} -> {"vectors": [[...], ...]}
首次启动会自动从 hf-mirror.com 下载模型（约 100MB）。
"""

import os

os.environ.setdefault("HF_ENDPOINT", "https://hf-mirror.com")

from flask import Flask, jsonify, request  # noqa: E402
from sentence_transformers import SentenceTransformer  # noqa: E402

MODEL_NAME = os.environ.get("EMBED_MODEL", "BAAI/bge-small-zh-v1.5")
PORT = int(os.environ.get("EMBED_PORT", "8001"))
MAX_TEXT_LEN = 512
MAX_BATCH = 32

print(f"loading model {MODEL_NAME} ...", flush=True)
model = SentenceTransformer(MODEL_NAME)
print(
    f"model ready on 127.0.0.1:{PORT}, dim={model.get_sentence_embedding_dimension()}",
    flush=True,
)

app = Flask(__name__)


@app.get("/health")
def health():
    return {"status": "ok", "model": MODEL_NAME}


@app.post("/embed")
def embed():
    data = request.get_json(force=True) or {}
    texts = data.get("texts")
    if not isinstance(texts, list) or not texts:
        return jsonify({"error": "texts 必须是非空字符串列表"}), 400
    texts = [str(t).strip()[:MAX_TEXT_LEN] for t in texts[:MAX_BATCH]]
    vectors = model.encode(texts, normalize_embeddings=True)
    return jsonify({"vectors": [v.tolist() for v in vectors]})


if __name__ == "__main__":
    app.run(host="127.0.0.1", port=PORT, threaded=True)
