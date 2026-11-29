import http from './http'

export const shopById = id => http.get(`/shop/${id}`)
export const shopsByType = (typeId, current, x, y) =>
  http.get('/shop/of/type', { params: { typeId, current, x, y } })
export const shopsByName = (name, current) =>
  http.get('/shop/of/name', { params: { name, current } })
export const shopTypes = () => http.get('/shop-type/list')
