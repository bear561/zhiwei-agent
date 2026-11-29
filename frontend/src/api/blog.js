import http from './http'

export const hotBlogs = current => http.get('/blog/hot', { params: { current } })
export const blogById = id => http.get(`/blog/${id}`)
export const likeBlog = id => http.put(`/blog/like/${id}`)
export const blogLikes = id => http.get(`/blog/likes/${id}`)
export const saveBlog = blog => http.post('/blog', blog)
export const myBlogs = current => http.get('/blog/of/me', { params: { current } })
export const userBlogs = (id, current) => http.get('/blog/of/user', { params: { id, current } })
export const followBlogs = (lastId, offset) =>
  http.get('/blog/of/follow', { params: { lastId, offset } })
