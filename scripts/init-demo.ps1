param(
    [string]$BaseUrl = "http://localhost:8080",
    [string]$Phone = "13800000001"
)
# 演示数据初始化（2026-12-29）：
# 适用于 `docker compose up -d` + 后端已启动之后。GEO 坐标与秒杀 Redis 键由后端启动时自动同步；
# 本脚本补充需要登录态的 RAG 知识库灌库（rules.md 变更后也需要重跑）。
# 前置：演示账号需在 agent.rag.admin-user-ids 白名单中（application.yaml 默认 1014，即测试手机号 13800000001）。
$ErrorActionPreference = "Stop"
$utf8 = New-Object System.Text.UTF8Encoding($false)

function Invoke-Json($method, $uri, $headers = @{}, $body = $null) {
    $params = @{ Method = $method; Uri = $uri; Headers = $headers; TimeoutSec = 30 }
    if ($body -ne $null) {
        $params.ContentType = "application/json; charset=utf-8"
        $params.Body = [System.Text.Encoding]::UTF8.GetBytes(($body | ConvertTo-Json -Compress))
    }
    return Invoke-RestMethod @params
}

Write-Host "[1/4] 发送验证码 ($Phone)"
Invoke-Json "Post" "$BaseUrl/api/user/code?phone=$Phone" | Out-Null
Start-Sleep -Milliseconds 600

Write-Host "[2/4] 从 Redis 读取验证码"
$code = (docker exec zhiwei-redis redis-cli GET "login:code:$Phone" | Out-String).Trim()
if (-not $code) { throw "未能从 Redis 读取验证码，请确认中间件容器 zhiwei-redis 正在运行" }

Write-Host "[3/4] 登录演示账号"
$login = Invoke-Json "Post" "$BaseUrl/api/user/login" @{} @{ phone = $Phone; code = $code }
if (-not $login.success) { throw "登录失败: $($login.errorMsg)" }
$token = $login.data
$headers = @{ authorization = $token }

Write-Host "[4/4] 触发 RAG 灌库（需管理员账号）"
$ingest = Invoke-Json "Post" "$BaseUrl/api/agent/rag/ingest" $headers
if (-not $ingest.success) { throw "灌库失败: $($ingest.errorMsg)（确认账号在白名单 agent.rag.admin-user-ids 中）" }
Write-Host ("完成：documents={0}, shops={1}, blogs={2}, removed={3}" -f $ingest.data.documents, $ingest.data.shops, $ingest.data.blogs, $ingest.data.removed)
