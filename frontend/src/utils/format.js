// 分 → 元（后端金额字段为分单位）
export const formatPrice = fen => (Number(fen || 0) / 100).toFixed(2)

// 秒杀时间窗格式化
export const formatTime = t => (t ? String(t).replace('T', ' ').slice(0, 16) : '')
