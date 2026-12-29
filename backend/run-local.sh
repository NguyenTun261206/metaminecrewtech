#!/usr/bin/env bash
# Chạy backend trên macOS/Linux (cần JDK 21 + Maven). Cấu hình trong backend/.env
set -e
cd "$(dirname "$0")"
mvn -q -B package -DskipTests
java -Dfile.encoding=UTF-8 -jar target/metamindcrew-backend.jar
