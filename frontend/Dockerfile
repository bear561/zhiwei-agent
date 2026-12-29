# 运行时镜像：依赖宿主机 npm run build 产出的 dist（nginx 直接静态托管 + /api 反代）
FROM nginx:1.27-alpine

COPY nginx.conf /etc/nginx/conf.d/default.conf
COPY security-headers.conf /etc/nginx/snippets/security-headers.conf
COPY dist /usr/share/nginx/html
# 种子图（public/imgs）；首次启动复制到共享卷 /data/imgs，上传文件也落该卷
COPY public/imgs /seed-imgs

EXPOSE 80
CMD ["sh", "-c", "mkdir -p /data/imgs; [ -f /data/imgs/.seeded ] || { cp -a /seed-imgs/. /data/imgs/; touch /data/imgs/.seeded; }; exec nginx -g 'daemon off;'"]
