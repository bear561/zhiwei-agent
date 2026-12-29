# 运行时镜像：依赖宿主机构建好的 jar（mvn clean package -DskipTests）
FROM eclipse-temurin:21-jre-jammy

WORKDIR /app
ENV TZ=Asia/Shanghai \
    JAVA_OPTS=""

COPY target/zhiwei-agent-0.0.1-SNAPSHOT.jar app.jar
EXPOSE 8081
# 健康检查：JRE 镜像无 curl/wget，用 bash 的 /dev/tcp 探测 8081；compose 中 frontend/admin 依赖此状态
HEALTHCHECK --interval=15s --timeout=5s --start-period=90s --retries=5 \
  CMD bash -c 'exec 3<>/dev/tcp/127.0.0.1/8081' || exit 1
ENTRYPOINT ["sh", "-c", "exec java $JAVA_OPTS -jar /app/app.jar"]
