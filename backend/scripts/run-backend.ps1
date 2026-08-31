# HealthMe 后端守护脚本：node 进程退出后 5 秒自动重启
# 由计划任务 "HealthMe-Backend" 在用户登录时以隐藏窗口方式启动
$ErrorActionPreference = "Continue"
$backendDir = "E:\Health Me\healthme_native\backend"
$node = "C:\Program Files\nodejs\node.exe"
$logDir = Join-Path $backendDir "logs"
if (-not (Test-Path $logDir)) { New-Item -ItemType Directory -Path $logDir | Out-Null }

Set-Location $backendDir
while ($true) {
    $ts = Get-Date -Format "yyyy-MM-dd HH:mm:ss"
    "[$ts] starting node src/app.js" | Out-File -Append (Join-Path $logDir "guard.log") -Encoding utf8
    & $node "src/app.js" *>> (Join-Path $logDir "server.log")
    $code = $LASTEXITCODE
    $ts = Get-Date -Format "yyyy-MM-dd HH:mm:ss"
    "[$ts] node exited with code $code, restarting in 5s" | Out-File -Append (Join-Path $logDir "guard.log") -Encoding utf8
    Start-Sleep -Seconds 5
}
