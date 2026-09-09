# HealthMe 后端启动脚本（由计划任务 "HealthMe-Backend" 在用户登录时执行）
# 进程守护已交给 PM2（ecosystem.config.js 定义 healthme-http / healthme-ws 两个应用），
# 本脚本只负责幂等拉起/热重载，并保存进程列表供重启后 resurrect。
$ErrorActionPreference = "Continue"
$backendDir = "E:\Health Me\healthme_native\backend"
$pm2 = "C:\Users\Administrator\AppData\Roaming\npm\pm2.cmd"

Set-Location $backendDir
& $pm2 startOrReload "ecosystem.config.js"
& $pm2 save
