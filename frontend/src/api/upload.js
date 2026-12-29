import http from './http'

export const uploadBlog = file => {
  const fd = new FormData()
  fd.append('file', file)
  return http.post('/upload/blog', fd)
}
// 注意：传接口原始返回路径（/blogs/...），不带 /imgs 前缀（老前端双重路径 bug 已修）；
// 删除为 DELETE 语义，后端只允许上传者本人删除
export const deleteBlogPic = name => http.delete('/upload/blog', { params: { name } })
