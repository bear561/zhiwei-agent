# 运行时镜像：依赖宿主机 npm run build 产出的 dist（nginx 直接静态托管 + /api 反代）
FROM nginx:1.27-alpine

COPY nginx.conf /etc/nginx/conf.d/default.conf
COPY security-headers.conf /etc/nginx/snippets/security-headers.conf
COPY dist /usr/share/nginx/html

EXPOSE 80
