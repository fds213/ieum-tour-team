@echo off
chcp 65001 >nul
setlocal
rem 위 두 줄(한글 출력을 UTF-8로)은 한글이 나오기 전에 둔다.
rem 이음여행 로컬 실행(Windows) — DB·서버·화면을 한 번에 띄운다. 탐색기에서 이 파일을 두 번 누른다.
rem 서버와 화면은 명령 창을 하나씩 새로 열어 띄운다. 끄려면 그 창에서 Ctrl+C 를 누르거나 창을 닫는다.
rem DB는 켜 둔 채로 둔다(끄기: 저장소 맨 위에서 docker compose down).
rem 하는 일은 README 「실행」의 세 명령과 같다. 맥은 start-mac.command.

cd /d "%~dp0"

rem 응답에 이 글자가 있으면 이음여행 서버·화면으로 본다(서버는 공통 응답의 success, 화면은 index.html 의 시작 파일).
set "SERVER_URL=http://localhost:8080/api/categories"
set "SERVER_MARK=success"
set "FRONT_URL=http://localhost:5173/"
set "FRONT_MARK=src/main.jsx"

rem 관리자 권한으로 켜면 그때 생긴 파일·폴더의 주인이 관리자 그룹이 되어, 다음에 보통 권한으로 켤 때 그것 때문에 멈출 수 있다.
rem net session 은 관리자 권한일 때만 성공한다. 늘 관리자로 도는 시험 서버(CI 값이 있는 곳)에서는 건너뛴다.
if not defined CI (
  net session >nul 2>&1
  if not errorlevel 1 (
    set "MSG=관리자 권한으로 실행했습니다. 이 창을 닫고 파일을 그냥 두 번 눌러 다시 실행하세요. 관리자 권한으로 켜면 그때 생긴 파일의 주인이 관리자가 되어, 다음에 보통 권한으로 켤 때 멈출 수 있습니다."
    goto :fail
  )
)

if not exist ".env" (
  set "MSG=.env 파일이 없습니다. README 「처음 한 번」 3번대로 만든 뒤 다시 실행하세요."
  goto :fail
)
rem docker·npm 은 call 로 부른다. 배치 파일(.cmd)로 감싼 명령을 call 없이 부르면 끝날 때 이 스크립트도 같이 끝난다.
call docker info >nul 2>&1
if errorlevel 1 (
  set "MSG=도커가 꺼져 있습니다. Docker Desktop을 켜고 잠시 기다린 뒤 다시 실행하세요."
  goto :fail
)

echo [1/3] DB를 켭니다. 준비될 때까지 기다립니다...
call docker compose up -d --wait db
if errorlevel 1 (
  set "MSG=DB가 켜지지 않았습니다. 이 폴더에서 docker compose logs db 로 이유를 보세요."
  goto :fail
)
call "%~dp0db-refresh.bat" --from-start
rem DB가 맞거나 그대로 두기로 했을 때만 계속한다.
if not "%errorlevel%"=="0" if not "%errorlevel%"=="2" (
  pause
  exit /b 1
)

echo [2/3] 서버를 켭니다...
call :probe "%SERVER_URL%" "%SERVER_MARK%"
if "%PROBE%"=="0" echo   서버가 이미 켜져 있어 그대로 둡니다.
if "%PROBE%"=="1" (
  set "MSG=8080 포트를 다른 프로그램이 쓰고 있습니다. 그 프로그램을 끄고 다시 실행하세요."
  goto :fail
)
if "%PROBE%"=="2" start "이음여행 서버" /d "%~dp0backend" cmd /k gradlew.bat bootRun

echo [3/3] 화면을 켭니다...
call :probe "%FRONT_URL%" "%FRONT_MARK%"
if "%PROBE%"=="0" (
  echo   화면이 이미 켜져 있어 그대로 둡니다.
  goto :wait_start
)
if "%PROBE%"=="1" (
  set "MSG=5173 포트를 다른 프로그램이 쓰고 있습니다. 그 프로그램을 끄고 다시 실행하세요."
  goto :fail
)
rem .package-lock.json 은 npm install 이 끝까지 됐을 때 생긴다. 설치가 중간에 끊겼으면 다시 한다.
if not exist "frontend\node_modules\.package-lock.json" (
  echo   화면 패키지를 설치합니다. npm install...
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
echo 서버와 화면이 응답하면 브라우저를 엽니다. 처음에는 몇 분 걸릴 수 있습니다.
echo 그사이 서버 창이나 화면 창에 오류가 나오면 이 창을 닫고 그 오류를 보세요.
set /a TRIES=0

:wait
call :probe "%SERVER_URL%" "%SERVER_MARK%"
if not "%PROBE%"=="0" goto :not_yet
call :probe "%FRONT_URL%" "%FRONT_MARK%"
if not "%PROBE%"=="0" goto :not_yet
start "" "%FRONT_URL%"
echo 다 켰습니다: %FRONT_URL% — 이 창은 닫아도 됩니다.
rem 쉴 때 timeout 대신 ping 을 쓴다. timeout 은 입력이 콘솔이 아니면(IDE·Git Bash에서 실행) 기다리지 않고 바로 끝난다.
ping -n 6 127.0.0.1 >nul
exit /b 0

:not_yet
set /a TRIES+=1
if %TRIES% geq 300 (
  set "MSG=10분이 지나도 서버나 화면이 응답하지 않습니다. 서버 창과 화면 창의 오류를 보세요."
  goto :fail
)
ping -n 3 127.0.0.1 >nul
goto :wait

:fail
echo.
echo 멈춤: %MSG%
pause
exit /b 1

rem 주소(첫째 값)가 이음여행 것인지 PROBE 에 적는다. 0 = 이음여행이 응답, 1 = 다른 프로그램이 응답, 2 = 응답 없음.
rem 응답은 한 번만 받아 임시 파일에 두고 그 파일에서 찾는다(파이프로 넘기면 findstr 이 아주 긴 줄을 놓친다).
:probe
set "PROBE_FILE=%TEMP%\ieum-probe.txt"
del "%PROBE_FILE%" >nul 2>&1
curl -s --max-time 5 -o "%PROBE_FILE%" %1
if errorlevel 1 (
  set "PROBE=2"
  exit /b
)
findstr /l /c:%2 "%PROBE_FILE%" >nul 2>&1
if errorlevel 1 (
  set "PROBE=1"
) else (
  set "PROBE=0"
)
exit /b
