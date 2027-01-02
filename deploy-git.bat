@echo off
rem ============================================================
rem  Day code Meta-mind-crew len GitHub
rem  Repo: https://github.com/NguyenTun261206/metaminecrewtech
rem  Cach dung: bam dup vao file, hoac chay:  deploy-git.bat "Noi dung thay doi"
rem  Render se tu deploy lai sau khi code len nhanh main.
rem ============================================================
setlocal EnableExtensions
chcp 65001 >nul
cd /d "%~dp0"

set "GH_USER=NguyenTun261206"
rem Ghi ten tai khoan vao dia chi de Git dung dung tai khoan nay,
rem khong lay nham tai khoan GitHub khac da luu tren may (vd luuhainam-hht).
set "REPO_URL=https://%GH_USER%@github.com/NguyenTun261206/metaminecrewtech.git"
set "BRANCH=main"
set "GIT_TERMINAL_PROMPT=1"

echo.
echo ===== DAY CODE META-MIND-CREW LEN GITHUB =====
echo Thu muc: %CD%
echo Repo   : %REPO_URL%
echo.

rem ---- 1. Kiem tra Git ----
where git >nul 2>nul
if errorlevel 1 (
  echo [LOI] May chua cai Git. Tai tai: https://git-scm.com/download/win
  echo       Cai xong, mo lai file nay.
  goto :fail
)

rem ---- 2. Tao repo lan dau ----
if not exist ".git" (
  echo [1/6] Khoi tao Git trong thu muc du an...
  git init || goto :fail
)
git checkout -B %BRANCH% >nul 2>nul
git symbolic-ref HEAD refs/heads/%BRANCH% >nul 2>nul

rem ---- 3. Gan dia chi GitHub ----
echo [2/6] Gan repo GitHub...
git remote get-url origin >nul 2>nul
if errorlevel 1 (
  git remote add origin "%REPO_URL%" || goto :fail
) else (
  git remote set-url origin "%REPO_URL%" || goto :fail
)

rem ---- 4. Ten va email cho commit (hoi 1 lan) ----
set "GNAME="
for /f "delims=" %%i in ('git config user.name 2^>nul') do set "GNAME=%%i"
if not defined GNAME (
  set /p "GNAME=Nhap ten hien thi tren GitHub (vd: Nguyen Tuan): "
  call git config user.name "%%GNAME%%"
)
set "GMAIL="
for /f "delims=" %%i in ('git config user.email 2^>nul') do set "GMAIL=%%i"
if not defined GMAIL (
  set /p "GMAIL=Nhap email tai khoan GitHub: "
  call git config user.email "%%GMAIL%%"
)

rem ---- Lan truoc bi dung giua chung (rebase/merge do dang) ----
if exist ".git\rebase-merge" goto :stuck
if exist ".git\rebase-apply" goto :stuck
if exist ".git\MERGE_HEAD" goto :stuck

rem ---- 5. Chon file, chan file bi mat ----
echo [3/6] Chuan bi file...
git add -A || goto :fail
rem Khong bao gio day file .env that (chua mat khau CSDL, khoa AI)
git diff --cached --name-only > "%TEMP%\mmc_staged.txt"
findstr /i /r /c:"\.env$" "%TEMP%\mmc_staged.txt" | findstr /i /v /c:".env.example" > "%TEMP%\mmc_secret.txt"
for %%A in ("%TEMP%\mmc_secret.txt") do if %%~zA gtr 0 (
  echo [CANH BAO] Bo qua cac file bi mat sau, KHONG day len GitHub:
  type "%TEMP%\mmc_secret.txt"
  for /f "usebackq delims=" %%f in ("%TEMP%\mmc_secret.txt") do git rm --cached -q "%%f" >nul 2>nul
)
del "%TEMP%\mmc_staged.txt" "%TEMP%\mmc_secret.txt" >nul 2>nul

rem ---- 6. Commit ----
set "MSG=%~1"
if "%MSG%"=="" set /p "MSG=Noi dung thay doi (Enter de dung mac dinh): "
if "%MSG%"=="" set "MSG=Cap nhat Meta-mind-crew %DATE% %TIME:~0,5%"

git diff --cached --quiet
if errorlevel 1 (
  echo [4/6] Commit: %MSG%
  git commit -m "%MSG%" || goto :fail
) else (
  echo [4/6] Khong co thay doi moi de commit.
)
git rev-parse --verify HEAD >nul 2>nul
if errorlevel 1 (
  echo [LOI] Chua co commit nao de day len.
  goto :fail
)

rem ---- 7. Lay code moi tren GitHub ve truoc (neu repo da co san file, vd README) ----
echo [5/6] Dong bo voi GitHub...
git ls-remote --exit-code --heads origin %BRANCH% >nul 2>nul
if not errorlevel 1 (
  git fetch origin %BRANCH% || goto :fail
  git merge-base --is-ancestor origin/%BRANCH% HEAD >nul 2>nul
  if errorlevel 1 (
    rem Gop ban tren GitHub (vd sua tu may chu Ubuntu). Cho nao trung thi giu ban tren may nay.
    git merge --no-edit --allow-unrelated-histories -X ours -m "Gop ban moi tren GitHub" origin/%BRANCH%
    if errorlevel 1 (
      git merge --abort >nul 2>nul
      echo.
      echo [LOI] Khong gop duoc code tren GitHub voi code tren may. Gui anh man hinh nay de duoc ho tro.
      goto :fail
    )
  )
)

rem ---- 8. Day len ----
echo [6/6] Day len GitHub (lan dau se mo cua so dang nhap GitHub)...
git -c credential.username=%GH_USER% push -u origin %BRANCH%
if errorlevel 1 (
  echo.
  echo [LOI] Day len that bai. Kiem tra:
  echo   - Cua so dang nhap GitHub phai dang nhap bang tai khoan %GH_USER%
  echo     ^(neu trinh duyet dang dang nhap tai khoan khac, dang xuat tai khoan do tren github.com roi chay lai^)
  echo   - Repo metaminecrewtech co ton tai va ban co quyen ghi khong
  echo   - Mang Internet
  goto :fail
)

echo.
echo ===== XONG =====
echo Code da len: https://github.com/NguyenTun261206/metaminecrewtech
echo May chu Ubuntu ^(da bat auto-update^) se tu cap nhat trong khoang 2 phut.
echo.
pause
exit /b 0

:fail
echo.
echo ===== CHUA DAY DUOC LEN GITHUB =====
pause
exit /b 1

:stuck
echo.
echo [LOI] Lan day truoc bi dung giua chung, git dang o trang thai do dang.
echo       Gui anh man hinh nay de duoc ho tro ^(khong tu xoa thu muc .git^).
pause
exit /b 1
