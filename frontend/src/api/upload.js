import http from './http'

export const uploadBlog = file => {
  const fd = new FormData()
  fd.append('file', file)
  return http.post('/upload/blog', fd)
}
// 注意：传接口原始返回路径（/blogs/...），不带 /imgs 前缀（老前端双重路径 bug 已修）
export const deleteBlogPic = name => http.get('/upload/blog/delete', { params: { name } })
