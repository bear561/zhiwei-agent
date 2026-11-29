import http from './http'

export const sendCode = phone => http.post('/user/code', null, { params: { phone } })
export const login = (phone, code) => http.post('/user/login', { phone, code })
export const logout = () => http.post('/user/logout')
export const me = () => http.get('/user/me')
export const userInfo = id => http.get(`/user/info/${id}`)
export const userById = id => http.get(`/user/${id}`)
export const sign = () => http.post('/user/sign')
export const signCount = () => http.get('/user/sign/count')
