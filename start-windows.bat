@echo off
chcp 65001 >nul
setlocal
rem 위 두 줄(한글 출력을 UTF-8로)은 한글이 나오기 전에 둔다.
rem 이음여행 로컬 실행(Windows) — DB·서버·화면을 한 번에 띄운다. 탐색기에서 이 파일을 두 번 누른다.
rem 서버와 화면은 명령 창을 하나씩 새로 열어 띄운다. 끄려면 그 창에서 Ctrl+C 를 누르거나 창을 닫는다.
rem DB는 켜 둔 채로 둔다(끄기: 저장소 맨 위에서 docker compose down).
rem 하는 일은 README 「실행」의 세 명령과 같다. 맥은 start-mac.command.

cd /d "%~dp0"

if not exist ".env" (
  set "MSG=.env 파일이 없습니다. README 「처음 한 번」 3번대로 만든 뒤 다시 실행하세요."
  goto :fail
)
docker info >nul 2>&1
if errorlevel 1 (
  set "MSG=도커가 꺼져 있습니다. Docker Desktop을 켜고 잠시 기다린 뒤 다시 실행하세요."
  goto :fail
)

echo [1/3] DB를 켭니다. 준비될 때까지 기다립니다...
docker compose up -d --wait
if errorlevel 1 (
  set "MSG=DB가 켜지지 않았습니다. 이 폴더에서 docker compose logs db 로 이유를 보세요."
  goto :fail
)

echo [2/3] 서버를 켭니다...
curl -s -o nul --max-time 2 http://localhost:8080
if errorlevel 1 (
  start "이음여행 서버" /d "%~dp0backend" cmd /k gradlew.bat bootRun
) else (
  echo   서버가 이미 켜져 있어 그대로 둡니다.
)

echo [3/3] 화면을 켭니다...
curl -s -o nul --max-time 2 http://localhost:5173
if not errorlevel 1 (
  echo   화면이 이미 켜져 있어 그대로 둡니다.
  goto :wait_start
)
if not exist "frontend\node_modules" (
  echo   화면 패키지를 처음 설치합니다. npm install...
  pushd frontend
  call npm install
  if errorlevel 1 (
    popd
    set "MSG=npm install 이 실패했습니다. 위의 오류를 보세요."
    goto :fail
  )
  popd
)
start "이음여행 화면" /d "%~dp0frontend" cmd /k npm run dev

:wait_start
echo 서버와 화면이 응답하면 브라우저를 엽니다. 처음에는 몇 분 걸릴 수 있습니다...
set /a TRIES=0

:wait
curl -s -o nul --max-time 2 http://localhost:8080
if errorlevel 1 goto :not_yet
curl -s -o nul --max-time 2 http://localhost:5173
if errorlevel 1 goto :not_yet
start "" http://localhost:5173
echo 다 켰습니다: http://localhost:5173 — 이 창은 닫아도 됩니다.
timeout /t 5 >nul
exit /b 0

:not_yet
set /a TRIES+=1
if %TRIES% geq 300 (
  set "MSG=10분이 지나도 서버나 화면이 응답하지 않습니다. 서버 창과 화면 창의 오류를 보세요."
  goto :fail
)
timeout /t 2 /nobreak >nul
goto :wait

:fail
echo.
echo 멈춤: %MSG%
pause
exit /b 1
