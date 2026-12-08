@echo off
chcp 65001 >nul
setlocal
rem 위 세 줄(한글 출력을 UTF-8로)은 한글이 나오기 전에 둔다.
rem Docker Compose 컨테이너 내리기 스크립트 (Windows).
rem 컨테이너만 중지·제거하고 볼륨과 데이터는 지우지 않는다.
rem 사용법: docker-down.bat [dev|prod|all]   (인자 없으면 all)

cd /d "%~dp0"

rem 탐색기에서 두 번 눌러 실행한 경우(인자 없이 cmd /c 로 시작) 결과를 볼 수 있게 창을 유지한다.
set "KEEP_OPEN=0"
if defined CI goto :after_keep_open
if not "%~1"=="" goto :after_keep_open
set "RAW_CMD=%cmdcmdline:"=%"
if /i not "%RAW_CMD%"=="%RAW_CMD:/c=%" set "KEEP_OPEN=1"
:after_keep_open

if not "%~2"=="" goto :err_args

set "TARGET=%~1"
if "%TARGET%"=="" set "TARGET=all"

if /i "%TARGET%"=="-h" goto :show_help
if /i "%TARGET%"=="--help" goto :show_help
if "%TARGET%"=="/?" goto :show_help

if /i "%TARGET%"=="dev" goto :target_dev
if /i "%TARGET%"=="prod" goto :target_prod
if /i "%TARGET%"=="all" goto :target_all
call :usage
set "MSG=알 수 없는 대상입니다: %TARGET%"
goto :fail

:target_dev
set "TARGET=dev"
goto :check_docker

:target_prod
set "TARGET=prod"
goto :check_docker

:target_all
set "TARGET=all"
goto :check_docker

:check_docker
where docker >nul 2>&1
if errorlevel 1 (
  set "MSG=docker 명령을 찾을 수 없습니다. Docker Desktop 을 설치해 주세요."
  goto :fail
)

rem docker 는 call 로 부른다(배치 파일 .cmd 래퍼여도 스크립트가 중간에 끝나지 않게).
call docker compose version >nul 2>&1
if errorlevel 1 goto :err_compose

call docker info >nul 2>&1
if errorlevel 1 (
  set "MSG=Docker 가 실행 중이 아닙니다. Docker Desktop 을 먼저 켜 주세요."
  goto :fail
)

set "COMPOSE_P="
if defined COMPOSE_PROJECT_NAME set "COMPOSE_P=-p "%COMPOSE_PROJECT_NAME%""
set "COMPOSE_ENV="
if defined COMPOSE_ENV_FILE set "COMPOSE_ENV=--env-file "%COMPOSE_ENV_FILE%""

if "%TARGET%"=="dev" goto :down_dev
if "%TARGET%"=="prod" goto :down_prod
goto :down_all

:down_dev
echo [1/2] dev 컨테이너를 내리는 중(볼륨·데이터 유지)...
call docker compose %COMPOSE_P% %COMPOSE_ENV% --profile dev stop frontend-dev backend-dev db
if errorlevel 1 goto :fail_down
call docker compose %COMPOSE_P% %COMPOSE_ENV% --profile dev rm -f frontend-dev backend-dev db
if errorlevel 1 goto :fail_down
goto :show_ps

:down_prod
echo [1/2] prod 컨테이너를 내리는 중(볼륨·데이터 유지)...
call docker compose %COMPOSE_P% %COMPOSE_ENV% --profile prod stop frontend-prod backend-prod db-prod
if errorlevel 1 goto :fail_down
call docker compose %COMPOSE_P% %COMPOSE_ENV% --profile prod rm -f frontend-prod backend-prod db-prod
if errorlevel 1 goto :fail_down
goto :show_ps

:down_all
echo [1/2] 모든 컨테이너(dev·prod)를 내리는 중(볼륨·데이터 유지)...
call docker compose %COMPOSE_P% %COMPOSE_ENV% --profile dev --profile prod down
if errorlevel 1 goto :fail_down
goto :show_ps

:show_ps
echo [2/2] 남은 컨테이너 상태
call docker compose %COMPOSE_P% %COMPOSE_ENV% --profile dev --profile prod ps -a
echo 완료: 컨테이너만 내렸으며 볼륨과 데이터는 유지됩니다.
goto :done

:fail_down
set "MSG=컨테이너를 내리는 중 오류가 발생했습니다. 위의 오류를 확인해 주세요."
goto :fail

:show_help
call :usage
goto :done

:done
if "%KEEP_OPEN%"=="1" pause
exit /b 0

:err_args
call :usage
set "MSG=인자는 하나만 적어 주세요."
goto :fail

:err_compose
set "MSG=docker compose 를 사용할 수 없습니다. Docker Desktop(Compose v2)을 확인해 주세요."
goto :fail

:fail
echo.
echo [오류] %MSG%
if "%KEEP_OPEN%"=="1" pause
exit /b 1

:usage
echo 사용법: docker-down.bat [dev^|prod^|all]
echo   dev  : dev 컨테이너(db·backend-dev·frontend-dev)만 내린다.
echo   prod : prod 컨테이너(db-prod·backend-prod·frontend-prod)만 내린다.
echo   all  : dev·prod 컨테이너를 모두 내린다(기본값).
echo 참고: 볼륨과 DB 데이터는 지우지 않습니다.
exit /b 0
