import axios from 'axios'
import router from '@/router'

const http = axios.create({ baseURL: '/api', timeout: 15000 })

http.interceptors.request.use(cfg => {
  const t = sessionStorage.getItem('adminToken')
  if (t) cfg.headers['authorization'] = t
  return cfg
})

http.interceptors.response.use(
  resp => {
    const r = resp.data
    if (r && r.success === false) return Promise.reject(new Error(r.errorMsg || '请求失败'))
    return r
  },
  err => {
    if (err.response?.status === 401) {
      sessionStorage.removeItem('adminToken')
      router.replace('/login')
      return Promise.reject(new Error('请先登录管理端'))
    }
    return Promise.reject(new Error(err.message || '服务器异常'))
  }
)

export default http