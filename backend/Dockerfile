# 运行时镜像：依赖宿主机构建好的 jar（mvn clean package -DskipTests）
FROM eclipse-temurin:21-jre

WORKDIR /app
ENV TZ=Asia/Shanghai \
    JAVA_OPTS=""

COPY target/zhiwei-agent-0.0.1-SNAPSHOT.jar app.jar
EXPOSE 8081
ENTRYPOINT ["sh", "-c", "exec java $JAVA_OPTS -jar /app/app.jar"]
