# HealthMe 后端部署文档

## 系统要求

- Node.js >= 16.0.0
- npm >= 8.0.0

## 快速开始

### 1. 安装依赖

```bash
cd backend
npm install
```

### 2. 配置环境变量

复制 `.env.example` 为 `.env`：

```bash
cp .env.example .env
```

编辑 `.env` 文件，配置以下参数：

```env
# 服务器配置
PORT=3000
NODE_ENV=development

# 数据库配置（SQLite）
DB_PATH=./data/healthme.db

# JWT 配置
JWT_SECRET=your_jwt_secret_key_change_this_in_production
JWT_EXPIRES_IN=7d

# 应用配置
APP_NAME=HealthMe
API_VERSION=v1
```

**重要提示：**
- 生产环境必须修改 `JWT_SECRET` 为随机字符串
- `DB_PATH` 可以自定义数据库文件路径

### 3. 初始化数据库

```bash
npm run db:init
```

这会：
- 创建 SQLite 数据库文件
- 创建所有数据表
- 插入默认标签分类和标签
- 插入默认模块数据

### 4. 启动服务

开发环境：
```bash
npm run dev
```

生产环境：
```bash
npm start
```

服务启动后，API 地址为：`http://localhost:3000/api/v1`

## Docker Compose 部署（推荐上云方式）

单机 PM2 方案适合内网/家庭部署；正式发布到互联网建议用本方案（Linux 云主机装 Docker 后一键起）。

架构：`nginx(80/443, TLS) → http(Node cluster) → ws(象棋单实例)`，SQLite 数据在命名卷 `healthme-data`。

```bash
cd backend
cp .env.docker.example .env      # 填 JWT_SECRET（openssl rand -hex 32）、HTTP_WORKERS 等
mkdir -p docker/certs            # 放 fullchain.pem / privkey.pem（Let's Encrypt/云厂商证书）
# 编辑 deploy/nginx.docker.conf 把 server_name 换成真实域名
docker compose up -d --build
docker compose ps                # 三个服务应全部 healthy
```

说明与注意：

- 首次启动 entrypoint 自动建库+灌默认数据（仅 http 服务执行，ws 服务不碰数据库）
- 已有 SQLite 文件时放入卷即可平滑接管：`docker compose cp` 或挂 bind mount 后 `docker compose up`
- 数据备份（WAL 下必须用 SQLite Backup API，不能裸复制文件）：
  `docker compose exec http node -e "require('better-sqlite3')('./data/healthme.db').backup('./data/healthme-backup.db').then(()=>console.log('ok'))"`，
  再把卷里的备份文件拷出：`docker compose cp http:/app/data/healthme-backup.db ./backup-$(date +%F).db`
- 升级：`git pull && docker compose up -d --build`（无停机要求低时可接受秒级重启）
- 日志：`docker compose logs -f http`；worker 数改 `.env` 的 `HTTP_WORKERS` 后 `docker compose up -d` 重建 http
- 从内网版迁移：App 端 release 的 `SERVER_URL` 改 `https://你的域名`，删除 network_security_config.xml 的明文 IP 例外后重新打包

## API 接口文档

### 认证接口

#### 用户注册
```
POST /api/v1/auth/register
Content-Type: application/json

{
  "phone": "13800138000",
  "password": "123456",
  "nickname": "用户昵称"
}
```

#### 用户登录
```
POST /api/v1/auth/login
Content-Type: application/json

{
  "phone": "13800138000",
  "password": "123456"
}
```

响应：
```json
{
  "success": true,
  "data": {
    "token": "jwt_token_here",
    "user": {
      "id": 1,
      "phone": "13800138000",
      "nickname": "用户昵称",
      "avatar": ""
    }
  }
}
```

### 健康数据接口

所有健康数据接口需要在请求头中携带 JWT Token：
```
Authorization: Bearer <token>
```

#### 同步步数数据
```
POST /api/v1/health/steps
Authorization: Bearer <token>
Content-Type: application/json

{
  "steps": 8000,
  "distance": 5.5,
  "calories": 300,
  "recordDate": "2024-01-15"
}
```

#### 获取步数记录
```
GET /api/v1/health/steps?startDate=2024-01-01&endDate=2024-01-31
Authorization: Bearer <token>
```

#### 同步睡眠数据
```
POST /api/v1/health/sleep
Authorization: Bearer <token>
Content-Type: application/json

{
  "date": "2024-01-15",
  "startTime": "23:00",
  "endTime": "07:00",
  "duration": 8.0,
  "quality": 2
}
```

#### 同步饮食数据
```
POST /api/v1/health/diet
Authorization: Bearer <token>
Content-Type: application/json

{
  "date": "2024-01-15",
  "mealType": "lunch",
  "foodName": "米饭",
  "calories": 500,
  "tasteLevel": 4
}
```

#### 同步光照数据
```
POST /api/v1/health/light
Authorization: Bearer <token>
Content-Type: application/json

{
  "date": "2024-01-15",
  "startTime": "10:00",
  "endTime": "11:30",
  "duration": 1.5
}
```

### 社交接口

#### 获取标签列表
```
GET /api/v1/social/tags
Authorization: Bearer <token>
```

#### 添加用户标签
```
POST /api/v1/social/tags/user
Authorization: Bearer <token>
Content-Type: application/json

{
  "tagId": 1
}
```

#### 获取好友列表
```
GET /api/v1/social/friends
Authorization: Bearer <token>
```

#### 发送好友请求
```
POST /api/v1/social/friends/request
Authorization: Bearer <token>
Content-Type: application/json

{
  "toUserId": 2,
  "message": "请求添加好友"
}
```

### 游戏记录接口

#### 添加游戏记录
```
POST /api/v1/game/records
Authorization: Bearer <token>
Content-Type: application/json

{
  "gameType": "guandan",
  "gameMode": "multiplayer",
  "score": 100,
  "result": "win",
  "duration": 1800
}
```

#### 获取游戏统计
```
GET /api/v1/game/stats?gameType=guandan
Authorization: Bearer <token>
```

#### 获取排行榜
```
GET /api/v1/game/leaderboard?gameType=guandan&period=week&limit=50
Authorization: Bearer <token>
```

### 模块管理接口

#### 获取模块列表
```
GET /api/v1/modules
Authorization: Bearer <token>
```

#### 安装模块
```
POST /api/v1/modules/:id/install
Authorization: Bearer <token>
```

#### 卸载模块
```
POST /api/v1/modules/:id/uninstall
Authorization: Bearer <token>
```

## 数据库说明

本项目使用 SQLite 数据库，数据文件默认存储在 `./data/healthme.db`。

### 数据库表结构

- `users` - 用户表
- `user_info` - 用户详细信息表
- `step_records` - 步数记录表
- `sleep_records` - 睡眠记录表
- `taste_records` - 饮食记录表
- `light_records` - 光照记录表
- `tag_categories` - 标签分类表
- `tag_library` - 标签库表
- `user_tags` - 用户标签表
- `friends` - 好友关系表
- `friend_requests` - 好友请求表
- `game_records` - 游戏记录表
- `user_achievements` - 用户成就表
- `lifespan_factors` - 寿命因素表
- `modules` - 模块注册表
- `user_modules` - 用户模块安装表
- `module_routes` - 模块API路由表
- `sync_logs` - 数据同步日志表

### 备份数据库

SQLite 数据库是单个文件，备份只需复制数据库文件：

```bash
cp data/healthme.db data/healthme_backup.db
```

### 数据库迁移

如需重建数据库：

```bash
# 删除旧数据库
rm data/healthme.db

# 重新初始化
npm run db:init
```

## 生产环境部署

### 1. 使用 PM2 管理进程

安装 PM2：
```bash
npm install -g pm2
```

启动服务：
```bash
pm2 start npm --name "healthme-backend" -- start
```

查看状态：
```bash
pm2 status
```

查看日志：
```bash
pm2 logs healthme-backend
```

停止服务：
```bash
pm2 stop healthme-backend
```

### 2. Nginx 反向代理

```nginx
server {
    listen 80;
    server_name api.healthme.com;

    location / {
        proxy_pass http://localhost:3000;
        proxy_http_version 1.1;
        proxy_set_header Upgrade $http_upgrade;
        proxy_set_header Connection 'upgrade';
        proxy_set_header Host $host;
        proxy_cache_bypass $http_upgrade;
    }
}
```

### 3. HTTPS 配置

使用 Let's Encrypt 免费证书：

```bash
sudo apt install certbot python3-certbot-nginx
sudo certbot --nginx -d api.healthme.com
```

## 常见问题

### 1. 数据库文件权限问题

确保 Node.js 进程有权限读写数据库目录：

```bash
chmod 755 data/
chmod 644 data/healthme.db
```

### 2. 端口被占用

修改 `.env` 文件中的 `PORT` 配置：

```env
PORT=3001
```

### 3. JWT Token 过期

默认 Token 有效期为 7 天，可在 `.env` 中修改：

```env
JWT_EXPIRES_IN=30d
```

### 4. 数据库锁定问题

SQLite 在高并发写入时可能出现锁定，建议：
- 使用 WAL 模式（已默认启用）
- 限制并发写入
- 考虑迁移到 PostgreSQL

## 性能优化

### 1. 启用 Gzip 压缩

安装 compression：
```bash
npm install compression
```

在 `app.js` 中添加：
```javascript
const compression = require('compression');
app.use(compression());
```

### 2. 数据库索引优化

已为常用查询字段创建索引，可通过以下命令查看：

```sql
sqlite3 data/healthme.db ".indexes"
```

### 3. 缓存策略

对于频繁读取的数据（如标签列表），建议使用 Redis 缓存。

## 监控和日志

### 1. 应用日志

日志输出到控制台，可使用 PM2 管理：

```bash
pm2 logs --raw
```

### 2. 数据库监控

查看数据库大小：
```bash
ls -lh data/healthme.db
```

查看表统计信息：
```bash
sqlite3 data/healthme.db "SELECT name, (SELECT COUNT(*) FROM sqlite_master WHERE type='table' AND name=tables.name) as rows FROM sqlite_master AS tables WHERE type='table';"
```

## 安全建议

1. **修改默认 JWT_SECRET** - 使用随机字符串生成器
2. **启用 HTTPS** - 保护数据传输安全
3. **限制 API 请求频率** - 使用 rate-limit 中间件
4. **定期备份数据库** - 防止数据丢失
5. **更新依赖包** - 修复安全漏洞

```bash
npm audit
npm update
```

## 技术支持

如有问题，请联系开发团队。
