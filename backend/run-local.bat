@echo off
REM Chạy backend trên Windows (cần JDK 21 + Maven). Cấu hình trong backend\.env
chcp 65001 >nul
cd /d %~dp0
call mvn -q -B package -DskipTests || exit /b 1
java -Dfile.encoding=UTF-8 -Dstdout.encoding=UTF-8 -jar target\metamindcrew-backend.jar
