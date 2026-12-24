# 缴费域微服务（共享 H2 库，含支付宝 SDK）
# 说明：本镜像直接使用已打包的 jar，构建前需先在 microservices 目录执行 mvn package
FROM eclipse-temurin:21-jre
WORKDIR /app
COPY target/pay-service-1.0.0.jar app.jar
EXPOSE 8087
ENTRYPOINT ["java", "-jar", "app.jar"]
