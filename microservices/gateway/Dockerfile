# 网关微服务镜像（Spring Cloud Gateway）
# 说明：本镜像直接使用已打包的 jar，构建前需先在 microservices 目录执行 mvn package
FROM eclipse-temurin:21-jre
WORKDIR /app
COPY target/gateway-1.0.0.jar app.jar
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "app.jar"]
