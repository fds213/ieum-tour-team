@echo off
chcp 65001 >nul
setlocal EnableExtensions DisableDelayedExpansion
rem 이음여행 로컬 DB를 db/와 맞춘다. 0 = 일치, 1 = 실패, 2 = 그대로 둠.
set "MODE=%~1"
set "RESULT=1"
set "CHECK_FILE="
set "MSG=저장소 폴더를 열지 못했습니다."
cd /d "%~dp0" || goto :fail

rem 켜기 스크립트에서는 이미 docker compose up을 실행했다.
if "%MODE%"=="--from-start" goto :check
set "MSG=.env 파일이 없습니다. README 「처음 한 번」 3번대로 만든 뒤 다시 실행하세요."
if not exist ".env" goto :fail
rem docker가 .cmd로 감싸져 있어도 돌아오도록 call로 부른다.
set "MSG=도커가 꺼져 있습니다. Docker Desktop을 켜고 잠시 기다린 뒤 다시 실행하세요."
call docker info >nul 2>&1
if errorlevel 1 goto :fail
call :start_db
if errorlevel 1 goto :fail

:check
rem 명령의 실패와 결과가 0개인 경우를 구분하려고 출력을 파일로 받는다.
set "CHECK_FILE=%TEMP%\ieum-db-%RANDOM%-%RANDOM%.txt"
call :db_files check
if not "%errorlevel%"=="0" goto :fail
for %%F in ("%CHECK_FILE%") do if %%~zF==0 goto :matched

echo 다음 db/ 파일이 로컬 DB에서 빠졌을 수 있습니다.
type "%CHECK_FILE%"
echo 로컬 DB를 지우고 새로 만들면 db/ 파일이 모두 다시 들어갑니다.
echo 로컬에서 넣은 데이터(상품·예약 등)는 모두 지워집니다.
set "ANSWER="
set /p "ANSWER=로컬 DB를 새로 만들까요? [y/N] "
rem 입력한 특수 문자가 명령으로 해석되지 않게 비교할 때만 지연 확장을 쓴다.
setlocal EnableDelayedExpansion
if /i "!ANSWER!"=="y" (
  endlocal
  goto :refresh
)
endlocal
echo 그대로 둡니다. 새 표·칸이 없어 서버가 켜지지 않거나 오류가 날 수 있습니다.
echo 나중에 db-refresh.bat으로 맞출 수 있습니다.
set "RESULT=2"
goto :finish

:get_db_id
rem 현재 DB 컨테이너가 하나일 때만 그 번호를 쓴다.
set "MSG=로컬 DB 컨테이너를 확인하지 못했습니다."
call docker compose ps -q db >"%CHECK_FILE%"
if not "%errorlevel%"=="0" exit /b 1
set "DB_ID="
for /f "usebackq delims=" %%I in ("%CHECK_FILE%") do (
  if defined DB_ID exit /b 1
  set "DB_ID=%%I"
)
if not defined DB_ID exit /b 1
exit /b 0

:get_db_volume
rem 복구 안내와 실제 삭제 모두 현재 DB 컨테이너에 연결된 볼륨 이름을 쓴다.
set "MSG=로컬 DB 볼륨 이름을 확인하지 못해 아무것도 지우지 않았습니다."
call docker inspect --type container --format "{{range .Mounts}}{{if and (eq .Type `volume`) (eq .Destination `/var/lib/postgresql`)}}{{.Name}}{{end}}{{end}}" "%DB_ID%" >"%CHECK_FILE%"
if not "%errorlevel%"=="0" exit /b 1
set "DB_VOLUME="
set /p "DB_VOLUME="<"%CHECK_FILE%"
if not defined DB_VOLUME exit /b 1
exit /b 0

:refresh
rem 실제로 연결된 볼륨을 확인한 뒤에만 컨테이너를 내린다.
call :get_db_id
if errorlevel 1 goto :fail
call :get_db_volume
if errorlevel 1 goto :fail
set "MSG=로컬 DB 컨테이너를 지우지 못했습니다."
call docker compose rm -sf db
if errorlevel 1 goto :fail
set "MSG=로컬 DB 볼륨을 지우지 못했습니다."
call docker volume rm "%DB_VOLUME%"
if errorlevel 1 goto :fail
call :start_db
if errorlevel 1 goto :fail
call :db_files record
if not "%errorlevel%"=="0" goto :fail
for %%F in ("%CHECK_FILE%") do if %%~zF==0 goto :refreshed
type "%CHECK_FILE%"
set "MSG=새로 만든 로컬 DB의 기록에 없는 파일이 남아 있습니다."
goto :fail

:refreshed
echo 로컬 DB를 새로 만들었습니다.
:matched
echo 로컬 DB가 db/ 파일과 맞습니다.
set "RESULT=0"
goto :finish

:fail
echo 멈춤: %MSG%
:finish
if defined CHECK_FILE del "%CHECK_FILE%" >nul 2>&1
if not "%MODE%"=="--from-start" pause
exit /b %RESULT%

rem 로컬 DB만 켠다. 초기화가 끝났는지는 파일을 확인할 때 본다.
:start_db
set "MSG=DB가 켜지지 않았습니다. 이 폴더에서 docker compose logs db 로 이유를 보세요."
call docker compose up -d --wait db
exit /b %errorlevel%

rem db-refresh.sh의 초기화 대기와 기록 확인을 컨테이너 안에서 실행한다. Windows에 sh가 없어도 된다.
:db_files
call :get_db_id
if errorlevel 1 exit /b 1
set "MSG=로컬 DB 초기화나 db/ 파일 확인에 실패했습니다. 이 폴더에서 docker compose logs db 로 이유를 보세요."
call docker exec -i "%DB_ID%" sh -s -- --in-db %1 <"db-refresh.sh" >"%CHECK_FILE%"
if not "%errorlevel%"=="3" exit /b %errorlevel%

rem 완료 표시가 없으면 같은 컨테이너의 전체 초기화 완료 로그가 있어야만 기록한다.
call docker logs "%DB_ID%" 2>nul | call docker exec -i "%DB_ID%" grep -Fx "PostgreSQL init process complete; ready for start up." >nul
if not "%errorlevel%"=="0" goto :missing_log
call docker exec -i "%DB_ID%" sh -s -- --in-db %1 init-complete <"db-refresh.sh" >"%CHECK_FILE%"
exit /b %errorlevel%

:missing_log
echo PostgreSQL 초기화 완료 표시와 로그를 확인하지 못해 파일 목록을 기록하지 않았습니다.
echo 첫 확인 전에 docker compose down 등으로 컨테이너를 지웠다면 정상 DB도 한 번 새로 만들어야 합니다.
echo 먼저 docker compose logs db 로 SQL 오류를 확인하고 해결하세요. 보관할 데이터가 있으면 DB 담당과 상의하세요.
call :get_db_volume
if errorlevel 1 exit /b 1
echo 로컬 DB에 직접 넣은 상품·예약 등 모든 데이터를 지워도 될 때만 저장소 맨 위에서 한 줄씩 실행하세요. 실패하면 멈추세요.
echo   docker compose rm -sf db
echo   docker volume rm %DB_VOLUME%
echo   .\db-refresh.bat
set "MSG=로컬 DB 초기화 완료를 확인하지 못했습니다."
exit /b 1
