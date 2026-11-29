import http from './http'

export const shopVouchers = shopId => http.get(`/voucher/list/${shopId}`)
export const seckill = voucherId => http.post(`/voucher-order/seckill/${voucherId}`)
