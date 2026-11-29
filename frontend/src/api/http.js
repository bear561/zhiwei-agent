import axios from 'axios'
import router from '@/router'

const http = axios.create({ baseURL: '/api', timeout: 10000 })

http.interceptors.request.use(cfg => {
  // 每请求读取（修正老 common.js 加载时读一次的缺陷）；头名 authorization 无 Bearer
  const t = sessionStorage.getItem('token')
  if (t) cfg.headers['authorization'] = t
  return cfg
})

http.interceptors.response.use(
  resp => {
    const r = resp.data
    if (r && r.success === false) return Promise.reject(new Error(r.errorMsg || '请求失败'))
    return r // {success, data, total}
  },
  err => {
    if (err.response?.status === 401) {
      sessionStorage.removeItem('token')
      router.replace('/login')
      return Promise.reject(new Error('请先登录'))
    }
    return Promise.reject(new Error(err.message || '服务器异常'))
  }
)

export default http
