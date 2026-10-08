/**
 * 积分规则参数集中配置（所有阈值支持环境变量覆盖）
 *
 * 计算模型（服务端权威、动态计算、免回填）：
 *   earned  = min( 有效交费总额 × POINTS_PER_YUAN + 已达里程碑奖励, POINTS_CAP )
 *   balance = min( earned + 收赠净额, POINTS_CAP )
 * 赠送额外约束：单用户每日送出总额 ≤ POINTS_GIFT_DAILY_MAX（防积分转移套利）。
 */
const num = (v, d) => (v === undefined || v === '' ? d : Number(v));

// "30:100,90:300,365:1000" → [{days:30,points:100}, ...]（按天数升序）
function parseMilestones(raw) {
  const def = [
    { days: 30, points: 100 },
    { days: 90, points: 300 },
    { days: 365, points: 1000 },
  ];
  if (raw === undefined || raw === '') return def;
  try {
    const list = String(raw)
      .split(',')
      .map((s) => s.trim())
      .filter(Boolean)
      .map((pair) => {
        const [d, p] = pair.split(':').map((x) => parseInt(x, 10));
        if (!Number.isFinite(d) || !Number.isFinite(p) || d <= 0 || p <= 0) {
          throw new Error(`bad milestone: ${pair}`);
        }
        return { days: d, points: p };
      })
      .sort((a, b) => a.days - b.days);
    return list.length ? list : def;
  } catch (e) {
    console.warn('⚠️ POINTS_MILESTONES 解析失败，使用默认值:', e.message);
    return def;
  }
}

module.exports = {
  POINTS_PER_YUAN: num(process.env.POINTS_PER_YUAN, 10),
  POINTS_CAP: num(process.env.POINTS_CAP, 10000),
  POINTS_MILESTONES: parseMilestones(process.env.POINTS_MILESTONES),
  POINTS_GIFT_DAILY_MAX: num(process.env.POINTS_GIFT_DAILY_MAX, 500),
};
