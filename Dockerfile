# syntax=docker/dockerfile:1

FROM node:20-alpine AS frontend
WORKDIR /web
COPY frontend/package.json frontend/package-lock.json* ./
RUN if [ -f package-lock.json ]; then npm ci; else npm install; fi
COPY frontend/ ./
RUN npm run build

FROM python:3.12-slim
ENV PYTHONDONTWRITEBYTECODE=1 \
    PYTHONUNBUFFERED=1 \
    TZ=Asia/Shanghai \
    UPLOAD_DIR=/data/uploads \
    STATIC_DIR=/app/static
WORKDIR /app
COPY backend/requirements.txt ./requirements.txt
RUN pip install --no-cache-dir -r requirements.txt
COPY backend/app ./app
COPY --from=frontend /web/dist ./static
RUN mkdir -p /data/uploads
EXPOSE 9080
# 不启用 uvicorn 的 --proxy-headers：客户端 IP 由应用按 TRUSTED_PROXIES 白名单自行解析，
# 避免外部直连时伪造 X-Forwarded-For 绕过登录限速与 IP 黑名单
CMD ["uvicorn", "app.main:app", "--host", "0.0.0.0", "--port", "9080"]
