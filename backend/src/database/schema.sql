-- ============================================
-- HealthMe SQLite 数据库表结构
-- ============================================

-- 1. 用户表
CREATE TABLE IF NOT EXISTS users (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    phone VARCHAR(20) UNIQUE NOT NULL,
    password VARCHAR(255) NOT NULL,
    nickname VARCHAR(50) NOT NULL,
    gender INTEGER DEFAULT 0,
    birthDate DATE DEFAULT NULL,
    avatarUrl VARCHAR(500) DEFAULT '',
    bio VARCHAR(200) DEFAULT '',
    securityQuestion VARCHAR(100) DEFAULT '',
    securityAnswer VARCHAR(100) DEFAULT '',
    isRestricted INTEGER DEFAULT 0,
    isPaidUser INTEGER DEFAULT 0,
    isAdmin INTEGER DEFAULT 0,
    isDeleted INTEGER DEFAULT 0,
    lastLoginAt DATETIME DEFAULT NULL,
    createdAt DATETIME DEFAULT CURRENT_TIMESTAMP,
    updatedAt DATETIME DEFAULT CURRENT_TIMESTAMP
);
CREATE INDEX IF NOT EXISTS idx_users_phone ON users(phone);
CREATE INDEX IF NOT EXISTS idx_users_nickname ON users(nickname);
CREATE INDEX IF NOT EXISTS idx_users_created ON users(createdAt);

-- 2. 用户详细信息表
CREATE TABLE IF NOT EXISTS user_info (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    userId INTEGER NOT NULL,
    height DECIMAL(5,1) DEFAULT NULL,
    weight DECIMAL(5,1) DEFAULT NULL,
    targetSteps INTEGER DEFAULT 8000,
    targetSleep DECIMAL(4,1) DEFAULT 8.0,
    targetCalories INTEGER DEFAULT 2000,
    targetWater INTEGER DEFAULT 8,
    city VARCHAR(50) DEFAULT '',
    province VARCHAR(50) DEFAULT '',
    createdAt DATETIME DEFAULT CURRENT_TIMESTAMP,
    updatedAt DATETIME DEFAULT CURRENT_TIMESTAMP,
    UNIQUE(userId),
    FOREIGN KEY (userId) REFERENCES users(id) ON DELETE CASCADE
);

-- 3. 步数记录表
CREATE TABLE IF NOT EXISTS step_records (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    userId INTEGER NOT NULL,
    steps INTEGER NOT NULL DEFAULT 0,
    distance DECIMAL(6,2) DEFAULT 0,
    calories DECIMAL(6,1) DEFAULT 0,
    recordDate DATE NOT NULL,
    createdAt DATETIME DEFAULT CURRENT_TIMESTAMP,
    updatedAt DATETIME DEFAULT CURRENT_TIMESTAMP,
    UNIQUE(userId, recordDate),
    FOREIGN KEY (userId) REFERENCES users(id) ON DELETE CASCADE
);
CREATE INDEX IF NOT EXISTS idx_step_records_userId ON step_records(userId);
CREATE INDEX IF NOT EXISTS idx_step_records_recordDate ON step_records(recordDate);

-- 4. 睡眠记录表
CREATE TABLE IF NOT EXISTS sleep_records (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    userId INTEGER NOT NULL,
    date DATE NOT NULL,
    startTime VARCHAR(10) NOT NULL,
    endTime VARCHAR(10) NOT NULL,
    duration DECIMAL(4,1) NOT NULL,
    quality INTEGER DEFAULT 0,
    note TEXT DEFAULT NULL,
    createdAt DATETIME DEFAULT CURRENT_TIMESTAMP,
    FOREIGN KEY (userId) REFERENCES users(id) ON DELETE CASCADE
);
CREATE INDEX IF NOT EXISTS idx_sleep_records_userId ON sleep_records(userId);
CREATE INDEX IF NOT EXISTS idx_sleep_records_date ON sleep_records(date);

-- 心理健康：情绪记录表
CREATE TABLE IF NOT EXISTS mood_records (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    userId INTEGER NOT NULL,
    date DATE NOT NULL,
    timestamp INTEGER NOT NULL,
    mood INTEGER NOT NULL,
    note TEXT DEFAULT '',
    tags TEXT DEFAULT '',
    createdAt DATETIME DEFAULT CURRENT_TIMESTAMP,
    FOREIGN KEY (userId) REFERENCES users(id) ON DELETE CASCADE
);
CREATE INDEX IF NOT EXISTS idx_mood_records_userId ON mood_records(userId);
CREATE INDEX IF NOT EXISTS idx_mood_records_date ON mood_records(date);

-- 5. 饮食记录表
CREATE TABLE IF NOT EXISTS taste_records (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    userId INTEGER NOT NULL,
    date DATE NOT NULL,
    mealType VARCHAR(20) NOT NULL,
    foodName VARCHAR(100) NOT NULL,
    calories INTEGER DEFAULT 0,
    tasteLevel INTEGER DEFAULT 0,
    note TEXT DEFAULT NULL,
    imageUrl VARCHAR(500) DEFAULT NULL,
    createdAt DATETIME DEFAULT CURRENT_TIMESTAMP,
    FOREIGN KEY (userId) REFERENCES users(id) ON DELETE CASCADE
);
CREATE INDEX IF NOT EXISTS idx_taste_records_userId ON taste_records(userId);
CREATE INDEX IF NOT EXISTS idx_taste_records_date ON taste_records(date);

-- 6. 光照记录表
CREATE TABLE IF NOT EXISTS light_records (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    userId INTEGER NOT NULL,
    date DATE NOT NULL,
    startTime VARCHAR(10) NOT NULL,
    endTime VARCHAR(10) NOT NULL,
    duration DECIMAL(4,1) NOT NULL,
    lightType VARCHAR(20) DEFAULT 'natural',
    note TEXT DEFAULT NULL,
    createdAt DATETIME DEFAULT CURRENT_TIMESTAMP,
    FOREIGN KEY (userId) REFERENCES users(id) ON DELETE CASCADE
);
CREATE INDEX IF NOT EXISTS idx_light_records_userId ON light_records(userId);
CREATE INDEX IF NOT EXISTS idx_light_records_date ON light_records(date);

-- 7. 标签分类表
CREATE TABLE IF NOT EXISTS tag_categories (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    categoryName VARCHAR(50) NOT NULL,
    categoryIcon VARCHAR(50) NOT NULL,
    sortOrder INTEGER NOT NULL DEFAULT 0,
    isSystem INTEGER NOT NULL DEFAULT 1,
    createdAt DATETIME DEFAULT CURRENT_TIMESTAMP,
    UNIQUE(categoryName)
);

-- 8. 标签库表
CREATE TABLE IF NOT EXISTS tag_library (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    tagName VARCHAR(50) NOT NULL,
    categoryId INTEGER NOT NULL,
    isCustom INTEGER NOT NULL DEFAULT 0,
    usageCount INTEGER NOT NULL DEFAULT 0,
    createdAt DATETIME DEFAULT CURRENT_TIMESTAMP,
    UNIQUE(tagName),
    FOREIGN KEY (categoryId) REFERENCES tag_categories(id) ON DELETE CASCADE
);
CREATE INDEX IF NOT EXISTS idx_tag_library_categoryId ON tag_library(categoryId);
CREATE INDEX IF NOT EXISTS idx_tag_library_usageCount ON tag_library(usageCount);

-- 9. 用户标签表
CREATE TABLE IF NOT EXISTS user_tags (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    userId INTEGER NOT NULL,
    tagId INTEGER NOT NULL,
    addedAt DATETIME DEFAULT CURRENT_TIMESTAMP,
    UNIQUE(userId, tagId),
    FOREIGN KEY (userId) REFERENCES users(id) ON DELETE CASCADE,
    FOREIGN KEY (tagId) REFERENCES tag_library(id) ON DELETE CASCADE
);

-- 10. 好友关系表
CREATE TABLE IF NOT EXISTS friends (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    userId INTEGER NOT NULL,
    friendId INTEGER NOT NULL,
    status INTEGER DEFAULT 1,
    createdAt DATETIME DEFAULT CURRENT_TIMESTAMP,
    UNIQUE(userId, friendId),
    FOREIGN KEY (userId) REFERENCES users(id) ON DELETE CASCADE,
    FOREIGN KEY (friendId) REFERENCES users(id) ON DELETE CASCADE
);

-- 11. 好友请求表
CREATE TABLE IF NOT EXISTS friend_requests (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    fromUserId INTEGER NOT NULL,
    toUserId INTEGER NOT NULL,
    message VARCHAR(200) DEFAULT '',
    status INTEGER DEFAULT 0,
    createdAt DATETIME DEFAULT CURRENT_TIMESTAMP,
    updatedAt DATETIME DEFAULT CURRENT_TIMESTAMP,
    FOREIGN KEY (fromUserId) REFERENCES users(id) ON DELETE CASCADE,
    FOREIGN KEY (toUserId) REFERENCES users(id) ON DELETE CASCADE
);
CREATE INDEX IF NOT EXISTS idx_friend_requests_status ON friend_requests(status);

-- 12. 游戏记录表
CREATE TABLE IF NOT EXISTS game_records (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    userId INTEGER NOT NULL,
    gameType VARCHAR(20) NOT NULL,
    gameMode VARCHAR(20) DEFAULT 'multiplayer',
    score INTEGER DEFAULT 0,
    result VARCHAR(10) DEFAULT '',
    duration INTEGER DEFAULT 0,
    opponents TEXT DEFAULT NULL,
    playedAt DATETIME DEFAULT CURRENT_TIMESTAMP,
    FOREIGN KEY (userId) REFERENCES users(id) ON DELETE CASCADE
);
CREATE INDEX IF NOT EXISTS idx_game_records_userId ON game_records(userId);
CREATE INDEX IF NOT EXISTS idx_game_records_gameType ON game_records(gameType);
CREATE INDEX IF NOT EXISTS idx_game_records_playedAt ON game_records(playedAt);

-- 13. 用户成就表
CREATE TABLE IF NOT EXISTS user_achievements (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    userId INTEGER NOT NULL,
    achievementKey VARCHAR(50) NOT NULL,
    achievementName VARCHAR(100) NOT NULL,
    unlockedAt DATETIME DEFAULT CURRENT_TIMESTAMP,
    UNIQUE(userId, achievementKey),
    FOREIGN KEY (userId) REFERENCES users(id) ON DELETE CASCADE
);

-- 14. 寿命因素表
CREATE TABLE IF NOT EXISTS lifespan_factors (
    userId INTEGER PRIMARY KEY,
    fatherLifespan INTEGER DEFAULT NULL,
    motherLifespan INTEGER DEFAULT NULL,
    fatherAlive INTEGER NOT NULL DEFAULT 1,
    motherAlive INTEGER NOT NULL DEFAULT 1,
    smoking INTEGER NOT NULL DEFAULT 0,
    drinking INTEGER NOT NULL DEFAULT 0,
    sugar INTEGER NOT NULL DEFAULT 0,
    hotFood INTEGER NOT NULL DEFAULT 0,
    preservedFried INTEGER NOT NULL DEFAULT 0,
    exercise INTEGER NOT NULL DEFAULT 0,
    dayNightExercise INTEGER NOT NULL DEFAULT 0,
    economicCondition INTEGER NOT NULL DEFAULT 0,
    psychologicalStress INTEGER NOT NULL DEFAULT 0,
    sedentary INTEGER NOT NULL DEFAULT 0,
    lateNightSnack INTEGER NOT NULL DEFAULT 0,
    sleep INTEGER NOT NULL DEFAULT 0,
    tea INTEGER NOT NULL DEFAULT 0,
    newClothesCarHouse INTEGER NOT NULL DEFAULT 0,
    regularMeals INTEGER NOT NULL DEFAULT 0,
    talking INTEGER NOT NULL DEFAULT 0,
    anger INTEGER NOT NULL DEFAULT 0,
    sunExposure INTEGER NOT NULL DEFAULT 0,
    innateLifespan INTEGER NOT NULL DEFAULT 0,
    totalScore INTEGER NOT NULL DEFAULT 0,
    predictedLifespan INTEGER NOT NULL DEFAULT 0,
    updatedAt DATETIME DEFAULT CURRENT_TIMESTAMP,
    FOREIGN KEY (userId) REFERENCES users(id) ON DELETE CASCADE
);

-- 15. 模块注册表
CREATE TABLE IF NOT EXISTS modules (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    moduleKey VARCHAR(50) NOT NULL,
    moduleName VARCHAR(100) NOT NULL,
    moduleDesc TEXT DEFAULT NULL,
    moduleIcon VARCHAR(100) DEFAULT '',
    moduleType VARCHAR(20) NOT NULL DEFAULT 'health',
    version VARCHAR(20) NOT NULL DEFAULT '1.0.0',
    downloadUrl VARCHAR(500) DEFAULT NULL,
    packageName VARCHAR(100) DEFAULT NULL,
    minAppVersion VARCHAR(20) DEFAULT '1.0.0',
    isOfficial INTEGER DEFAULT 1,
    status INTEGER DEFAULT 1,
    installCount INTEGER DEFAULT 0,
    createdAt DATETIME DEFAULT CURRENT_TIMESTAMP,
    updatedAt DATETIME DEFAULT CURRENT_TIMESTAMP,
    UNIQUE(moduleKey)
);
CREATE INDEX IF NOT EXISTS idx_modules_moduleType ON modules(moduleType);
CREATE INDEX IF NOT EXISTS idx_modules_status ON modules(status);

-- 16. 用户模块安装表
CREATE TABLE IF NOT EXISTS user_modules (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    userId INTEGER NOT NULL,
    moduleId INTEGER NOT NULL,
    installedAt DATETIME DEFAULT CURRENT_TIMESTAMP,
    isEnabled INTEGER DEFAULT 1,
    UNIQUE(userId, moduleId),
    FOREIGN KEY (userId) REFERENCES users(id) ON DELETE CASCADE,
    FOREIGN KEY (moduleId) REFERENCES modules(id) ON DELETE CASCADE
);

-- 18. 数据同步日志表
CREATE TABLE IF NOT EXISTS sync_logs (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    userId INTEGER NOT NULL,
    dataType VARCHAR(50) NOT NULL,
    lastSyncAt DATETIME NOT NULL,
    syncVersion INTEGER DEFAULT 0,
    UNIQUE(userId, dataType),
    FOREIGN KEY (userId) REFERENCES users(id) ON DELETE CASCADE
);

-- 19. 聊天消息表
CREATE TABLE IF NOT EXISTS chat_messages (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    fromUserId INTEGER NOT NULL,
    toUserId INTEGER NOT NULL,
    content TEXT NOT NULL,
    timestamp DATETIME DEFAULT CURRENT_TIMESTAMP,
    isRead INTEGER DEFAULT 0,
    FOREIGN KEY (fromUserId) REFERENCES users(id) ON DELETE CASCADE,
    FOREIGN KEY (toUserId) REFERENCES users(id) ON DELETE CASCADE
);
CREATE INDEX IF NOT EXISTS idx_chat_messages_fromUserId ON chat_messages(fromUserId);
CREATE INDEX IF NOT EXISTS idx_chat_messages_toUserId ON chat_messages(toUserId);
CREATE INDEX IF NOT EXISTS idx_chat_messages_timestamp ON chat_messages(timestamp);
CREATE INDEX IF NOT EXISTS idx_chat_messages_isRead ON chat_messages(isRead);

-- 20. IP 拉黑表（注册风控，运行时由 securityService.ensureTable 创建）
CREATE TABLE IF NOT EXISTS security_bans (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    ip VARCHAR(50) NOT NULL UNIQUE,
    reason VARCHAR(200) DEFAULT '',
    hits INTEGER NOT NULL DEFAULT 1,
    expiresAt INTEGER NOT NULL,
    createdAt INTEGER NOT NULL
);

-- 21. 注册审计日志表（成功/受限/被拒均记录）
CREATE TABLE IF NOT EXISTS registration_log (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    phone VARCHAR(20) NOT NULL,
    ip VARCHAR(50) DEFAULT '',
    ua VARCHAR(200) DEFAULT '',
    flags VARCHAR(200) DEFAULT '',
    outcome VARCHAR(20) NOT NULL,
    createdAt INTEGER NOT NULL,
    deviceId VARCHAR(64) DEFAULT ''
);
CREATE INDEX IF NOT EXISTS idx_reglog_ip ON registration_log(ip, createdAt);
CREATE INDEX IF NOT EXISTS idx_reglog_created ON registration_log(createdAt);
CREATE INDEX IF NOT EXISTS idx_reglog_device_created ON registration_log(deviceId, createdAt);

-- 22. 设备拉黑表（Phase 2；expiresAt = NULL 表示永久）
CREATE TABLE IF NOT EXISTS device_bans (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    deviceId VARCHAR(64) NOT NULL UNIQUE,
    reason VARCHAR(200) DEFAULT '',
    hits INTEGER NOT NULL DEFAULT 1,
    expiresAt INTEGER,
    createdAt INTEGER NOT NULL
);

-- 22b. 登录失败计数表（防爆破；每次失败 INSERT 一行 = 滑动窗口，
--      跨 cluster worker 共享，重启不清零。key: 'acc:<phone>' | 'ip:<ip>'）
CREATE TABLE IF NOT EXISTS login_fails (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    key VARCHAR(120) NOT NULL,
    createdAt INTEGER NOT NULL
);
CREATE INDEX IF NOT EXISTS idx_login_fails_key_time ON login_fails(key, createdAt);

-- 23. 图形人机验证码表（Phase 2；答案只存服务端，一次性消费）
CREATE TABLE IF NOT EXISTS captchas (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    captchaId VARCHAR(36) NOT NULL UNIQUE,
    code VARCHAR(8) NOT NULL,
    attempts INTEGER NOT NULL DEFAULT 0,
    consumed INTEGER NOT NULL DEFAULT 0,
    ip VARCHAR(50) DEFAULT '',
    deviceId VARCHAR(64) DEFAULT '',
    expiresAt INTEGER NOT NULL,
    createdAt INTEGER NOT NULL
);
CREATE INDEX IF NOT EXISTS idx_captcha_ip ON captchas(ip, createdAt);

-- 24. 交费记录表（积分金额来源；管理员代录，录错软删作废、积分实时回退）
CREATE TABLE IF NOT EXISTS payment_records (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    userId INTEGER NOT NULL,
    amount DECIMAL(10,2) NOT NULL,
    paidAt DATE NOT NULL,
    note VARCHAR(200) DEFAULT '',
    recordedBy INTEGER NOT NULL,
    status INTEGER NOT NULL DEFAULT 1,
    createdAt DATETIME DEFAULT CURRENT_TIMESTAMP,
    FOREIGN KEY (userId) REFERENCES users(id) ON DELETE CASCADE
);
CREATE INDEX IF NOT EXISTS idx_payment_user ON payment_records(userId, status);

-- 25. 积分流水账本（只记赠送转移；earned 由交费+时长动态计算，不落账本）
CREATE TABLE IF NOT EXISTS points_ledger (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    fromUserId INTEGER NOT NULL,
    toUserId INTEGER NOT NULL,
    amount INTEGER NOT NULL,
    message VARCHAR(100) DEFAULT '',
    createdAt DATETIME DEFAULT CURRENT_TIMESTAMP,
    FOREIGN KEY (fromUserId) REFERENCES users(id) ON DELETE CASCADE,
    FOREIGN KEY (toUserId) REFERENCES users(id) ON DELETE CASCADE
);
CREATE INDEX IF NOT EXISTS idx_ledger_from ON points_ledger(fromUserId, createdAt);
CREATE INDEX IF NOT EXISTS idx_ledger_to ON points_ledger(toUserId, createdAt);

-- 26. 管理员积分调整表（发放/回收；与用户间赠送流水分离）
CREATE TABLE IF NOT EXISTS points_adjustments (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    userId INTEGER NOT NULL,
    delta INTEGER NOT NULL,
    reason VARCHAR(200) DEFAULT '',
    operatorId INTEGER NOT NULL,
    createdAt DATETIME DEFAULT CURRENT_TIMESTAMP,
    FOREIGN KEY (userId) REFERENCES users(id) ON DELETE CASCADE,
    FOREIGN KEY (operatorId) REFERENCES users(id) ON DELETE CASCADE
);
CREATE INDEX IF NOT EXISTS idx_adjust_user ON points_adjustments(userId, createdAt);

-- 27. 每日健康记录云备份（App 本地 Room daily_health_records 单向备份；
--     运行时由 routes/health.js ensureDailyTable 懒建）
CREATE TABLE IF NOT EXISTS daily_health_records (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    userId INTEGER NOT NULL,
    date TEXT NOT NULL,
    waterGlasses INTEGER DEFAULT 0,
    vegetableServings INTEGER DEFAULT 0,
    fruitServings INTEGER DEFAULT 0,
    exerciseMinutes INTEGER DEFAULT 0,
    sleepBeforeMidnight INTEGER DEFAULT 0,
    sleepHours REAL DEFAULT 0,
    breakfastEaten INTEGER DEFAULT 0,
    sunExposureMinutes INTEGER DEFAULT 0,
    readingMinutes INTEGER DEFAULT 0,
    cigarettesSmoked INTEGER DEFAULT 0,
    alcoholDrinks INTEGER DEFAULT 0,
    sugarIntake INTEGER DEFAULT 0,
    friedFoodServings INTEGER DEFAULT 0,
    screenTimeHours REAL DEFAULT 0,
    lateNightSnack INTEGER DEFAULT 0,
    sedentaryHours INTEGER DEFAULT 0,
    teethBrushings INTEGER DEFAULT 0,
    dentalCleaning INTEGER DEFAULT 0,
    totalScore INTEGER DEFAULT 0,
    bonusScore INTEGER DEFAULT 0,
    penaltyScore INTEGER DEFAULT 0,
    updatedAt DATETIME DEFAULT CURRENT_TIMESTAMP,
    UNIQUE(userId, date),
    FOREIGN KEY (userId) REFERENCES users(id) ON DELETE CASCADE
);
CREATE INDEX IF NOT EXISTS idx_daily_health_user_date ON daily_health_records(userId, date);

-- 28. 登录设备记录（账号安全中心；运行时由 services/sessionService.js ensureTables 懒建，
--     存量库 users.isDeleted 列也由该服务懒 ALTER）
CREATE TABLE IF NOT EXISTS login_devices (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    userId INTEGER NOT NULL,
    deviceId VARCHAR(64) NOT NULL DEFAULT '',
    deviceName VARCHAR(60) NOT NULL DEFAULT '',
    ip VARCHAR(64) DEFAULT '',
    currentJti VARCHAR(36) NOT NULL DEFAULT '',
    tokenExpiresAt INTEGER NOT NULL DEFAULT 0,
    lastLoginAt INTEGER NOT NULL,
    UNIQUE(userId, deviceId)
);
CREATE INDEX IF NOT EXISTS idx_ld_user ON login_devices(userId);

-- 29. JWT jti 黑名单（踢出设备/改密/注销时写入；authenticateToken 查询；过期行自动清理）
CREATE TABLE IF NOT EXISTS revoked_tokens (
    jti VARCHAR(36) PRIMARY KEY,
    userId INTEGER NOT NULL,
    expiresAt INTEGER NOT NULL,
    revokedAt INTEGER NOT NULL
);
CREATE INDEX IF NOT EXISTS idx_rt_expires ON revoked_tokens(expiresAt);

-- 30. 好友位置共享（GPS/北斗上报坐标，sharing 控制是否对外可见；与 pool.js 运行时建表一致）
CREATE TABLE IF NOT EXISTS user_locations (
    userId INTEGER PRIMARY KEY,
    lat REAL NOT NULL,
    lng REAL NOT NULL,
    accuracy REAL DEFAULT 0,
    sharing INTEGER DEFAULT 1,
    updatedAt INTEGER NOT NULL
);
