// Asia/Shanghai 本地日期工具。
// 背景：SQLite CURRENT_TIMESTAMP / datetime('now') 均为 UTC，而"今日步数"、
// 交费日期、周年提醒、每日限额等按用户所在时区（东八区）划分日界；
// 直接用 toISOString() 会在北京时间 00:00–08:00 错算成"昨天"。
const TZ = 'Asia/Shanghai';
const fmt = new Intl.DateTimeFormat('en-CA', { timeZone: TZ, year: 'numeric', month: '2-digit', day: '2-digit' });

/** 本地（东八区）日期字符串 YYYY-MM-DD */
function localTodayStr(date = new Date()) {
  return fmt.format(date);
}

/** 把 UTC DATETIME 文本（'YYYY-MM-DD HH:MM:SS'）或 epoch 毫秒转为本地日期字符串 */
function toLocalDateStr(value) {
  if (value == null) return '';
  const s = String(value).trim();
  if (/^\d+$/.test(s)) return localTodayStr(new Date(Number(s)));
  const iso = s.includes('T') ? s : `${s.replace(' ', 'T')}Z`;
  const d = new Date(iso);
  return isNaN(d.getTime()) ? s.slice(0, 10) : localTodayStr(d);
}

/** SQL 片段：最近一个本地（东八区）午夜对应的 UTC 值，用于与 UTC DATETIME 列比较 */
const LOCAL_DAY_START_SQL = "datetime('now','+8 hours','start of day','-8 hours')";

module.exports = { localTodayStr, toLocalDateStr, LOCAL_DAY_START_SQL };
