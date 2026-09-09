# HealthMe 数据库每日备份：better-sqlite3 在线备份 API（WAL 安全），保留最近 30 份
# 说明：WAL 模式下裸复制 .db 文件会漏掉 -wal 中未 checkpoint 的最近事务，
#       必须走 SQLite Backup API 保证一致性。
$ErrorActionPreference = "Stop"
$backendDir = "E:\Health Me\healthme_native\backend"
$db = Join-Path $backendDir "data\healthme.db"
$backupDir = Join-Path $backendDir "data\backups"
if (-not (Test-Path $db)) { throw "database not found: $db" }
if (-not (Test-Path $backupDir)) { New-Item -ItemType Directory -Path $backupDir | Out-Null }

$stamp = Get-Date -Format "yyyyMMdd-HHmmss"
$dest = Join-Path $backupDir "healthme-$stamp.db"

$env:HEALTHME_BACKUP_DEST = $dest
Push-Location $backendDir
node -e "const D=require('better-sqlite3');const src=new D('data/healthme.db');src.backup(process.env.HEALTHME_BACKUP_DEST).then(()=>{console.log('backup ok');process.exit(0)}).catch(e=>{console.error(e);process.exit(1)})"
if ($LASTEXITCODE -ne 0) { throw "node backup failed with exit code $LASTEXITCODE" }
Pop-Location

# 清理旧备份，只保留最近 30 份
Get-ChildItem $backupDir -Filter "healthme-*.db" | Sort-Object Name -Descending | Select-Object -Skip 30 | Remove-Item -Force

"[$(Get-Date -Format 'yyyy-MM-dd HH:mm:ss')] backup ok -> $dest" | Out-File -Append (Join-Path $backendDir "logs\backup.log") -Encoding utf8
