import http from './http'

export const shopVouchers = shopId => http.get(`/voucher/list/${shopId}`)
export const seckill = voucherId => http.post(`/voucher-order/seckill/${voucherId}`)
// 我的订单（status 可选：1 未支付 2 已支付 3 已核销 4 已取消 5 退款中 6 已退款）
export const myOrders = status => http.get('/voucher-order/list', { params: status ? { status } : {} })
// 支付订单（演示：余额支付）
export const payOrder = orderId => http.post(`/voucher-order/pay/${orderId}`)
