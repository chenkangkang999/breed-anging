@echo off
rem 启动本地 embedding 服务（bge-small-zh-v1.5，512 维，端口 8001）
rem 依赖：ai\.venv 里已装 sentence-transformers + flask
rem 首次启动自动从 hf-mirror.com 下载模型（约 100MB）
set HF_ENDPOINT=https://hf-mirror.com
"D:\breed-anging\ai\.venv\Scripts\python.exe" "D:\breed-anging\ai\embedding_server.py"
