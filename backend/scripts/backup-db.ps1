# HealthMe 数据库每日备份：复制 data/healthme.db 到 data/backups/，保留最近 30 份
$ErrorActionPreference = "Stop"
$backendDir = "E:\Health Me\healthme_native\backend"
$db = Join-Path $backendDir "data\healthme.db"
$backupDir = Join-Path $backendDir "data\backups"
if (-not (Test-Path $db)) { throw "database not found: $db" }
if (-not (Test-Path $backupDir)) { New-Item -ItemType Directory -Path $backupDir | Out-Null }

$stamp = Get-Date -Format "yyyyMMdd-HHmmss"
$dest = Join-Path $backupDir "healthme-$stamp.db"
Copy-Item $db $dest

# 清理旧备份，只保留最近 30 份
Get-ChildItem $backupDir -Filter "healthme-*.db" | Sort-Object Name -Descending | Select-Object -Skip 30 | Remove-Item -Force

"[$(Get-Date -Format 'yyyy-MM-dd HH:mm:ss')] backup ok -> $dest" | Out-File -Append (Join-Path $backendDir "logs\backup.log") -Encoding utf8
