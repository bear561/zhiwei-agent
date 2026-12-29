#!/usr/bin/env bash
# 全栈 Docker 部署：宿主机构建 jar / 前端 dist → compose --profile app 起 backend + frontend + admin
# 依赖：Docker、JDK 21 + Maven、Node 20+；根目录 .env（DB_PASSWORD / LLM_API_KEY / DASHSCOPE_API_KEY）
set -euo pipefail
cd "$(dirname "$0")/.."

# 本机 JAVA_HOME 若带字面引号（Windows 机器级环境变量常见），mvn 脚本会 cd 失败，这里去掉引号
export JAVA_HOME="${JAVA_HOME//\"/}"

if [ ! -f .env ]; then
  echo "缺少根目录 .env，请先参考 .env.example 配置 DB_PASSWORD / LLM_API_KEY / DASHSCOPE_API_KEY" >&2
  exit 1
fi

echo "[1/4] 构建后端 jar"
(cd backend && mvn -q clean package -DskipTests)

echo "[2/4] 构建 C 端 H5 dist"
(cd frontend && { [ -d node_modules ] || npm ci; } && npm run build)

echo "[3/4] 构建管理端 dist"
(cd admin && { [ -d node_modules ] || npm ci; } && npm run build)

echo "[4/4] 构建镜像并启动全栈容器"
docker compose --profile app up -d --build

echo "C 端:    http://localhost:8080"
echo "管理端:  http://localhost:8082"
echo "API:     http://localhost:8081 (Swagger /swagger-ui.html)"
