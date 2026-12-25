FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /build
COPY pom.xml ./
COPY src/main ./src/main
RUN mvn -B -ntp -DskipTests package

FROM eclipse-temurin:21-jre-alpine

WORKDIR /app

# Tạo non-root user để tăng tính bảo mật
RUN addgroup -S appgroup && adduser -S appuser -G appgroup \
    && mkdir -p /app/uploads && chown appuser:appgroup /app/uploads

# Sao chép file JAR đã đóng gói vào image
COPY --from=build /build/target/*.jar app.jar
COPY docker-entrypoint.sh ./

USER appuser

EXPOSE 8080

ENTRYPOINT ["sh", "/app/docker-entrypoint.sh"]
