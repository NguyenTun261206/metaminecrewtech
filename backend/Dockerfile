# ---------- Bước 1: biên dịch bằng Maven ----------
FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /app
COPY pom.xml .
RUN mvn -q -B dependency:go-offline
COPY src ./src
RUN mvn -q -B package -DskipTests

# ---------- Bước 2: chạy bằng JRE gọn nhẹ ----------
FROM eclipse-temurin:21-jre
WORKDIR /app
COPY --from=build /app/target/metamindcrew-backend.jar app.jar
ENV JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=75 -Dfile.encoding=UTF-8 -Dstdout.encoding=UTF-8"
EXPOSE 8080
CMD ["java", "-jar", "app.jar"]
