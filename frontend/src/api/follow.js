import http from './http'

export const follow = (id, isFollow) => http.put(`/follow/${id}/${isFollow}`)
export const isFollow = id => http.get(`/follow/or/not/${id}`)
export const commonFollow = id => http.get(`/follow/common/${id}`)
