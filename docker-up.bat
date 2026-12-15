@echo off
chcp 65001 >nul
setlocal
rem 위 세 줄(한글 출력을 UTF-8로)은 한글이 나오기 전에 둔다.
rem Docker Compose 이미지 빌드와 컨테이너 실행 스크립트 (Windows).
rem 탐색기에서 두 번 누르거나 명령 프롬프트·PowerShell에서 실행한다.
rem 사용법: docker-up.bat [dev|prod]

cd /d "%~dp0"

rem 탐색기에서 두 번 눌러 실행한 경우(인자 없이 cmd /c 로 시작) 결과를 볼 수 있게 창을 유지한다.
set "KEEP_OPEN=0"
if defined CI goto :after_keep_open
if not "%~1"=="" goto :after_keep_open
set "RAW_CMD=%cmdcmdline:"=%"
if /i not "%RAW_CMD%"=="%RAW_CMD:/c=%" set "KEEP_OPEN=1"
:after_keep_open

if not "%~2"=="" goto :err_args

set "PROFILE=%~1"
if "%PROFILE%"=="" (
  echo 실행할 프로필을 선택하세요: dev 또는 prod
  set /p "PROFILE=프로필 입력 [dev]: "
)
if "%PROFILE%"=="" set "PROFILE=dev"

if /i "%PROFILE%"=="-h" goto :show_help
if /i "%PROFILE%"=="--help" goto :show_help
if "%PROFILE%"=="/?" goto :show_help

if /i "%PROFILE%"=="dev" goto :profile_dev
if /i "%PROFILE%"=="prod" goto :profile_prod
call :usage
set "MSG=알 수 없는 프로필입니다: %PROFILE%"
goto :fail

:profile_dev
set "PROFILE=dev"
goto :check_env

:profile_prod
set "PROFILE=prod"
goto :check_env

:check_env
set "ENV_FILE=.env"
set "COMPOSE_ENV="
if defined COMPOSE_ENV_FILE (
  set "ENV_FILE=%COMPOSE_ENV_FILE%"
  set "COMPOSE_ENV=--env-file "%COMPOSE_ENV_FILE%""
)
set "WAIT_TIMEOUT=300"
if defined DOCKER_WAIT_TIMEOUT set "WAIT_TIMEOUT=%DOCKER_WAIT_TIMEOUT%"

if not exist "%ENV_FILE%" (
  echo [오류] %ENV_FILE% 파일이 없습니다. 먼저 .env.example 을 복사해 값을 채워 주세요.
  echo   Copy-Item .env.example .env
  goto :fail_silent
)

rem docker-compose.yml 의 기본 db 서비스가 DB_USERNAME·DB_PASSWORD 를 확인하므로 둘 다 비어 있지 않아야 한다.
call :require_env DB_USERNAME
if errorlevel 1 goto :fail
call :require_env DB_PASSWORD
if errorlevel 1 goto :fail

if "%PROFILE%"=="prod" (
  call :require_env PROD_DB_PASSWORD
  if errorlevel 1 goto :fail
)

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

rem 외부에서 COMPOSE_PROJECT_NAME 을 지정하면 -p 로 전달해 compose 의 name: 보다 우선 적용한다.
set "COMPOSE_P="
if defined COMPOSE_PROJECT_NAME set "COMPOSE_P=-p "%COMPOSE_PROJECT_NAME%""

if "%PROFILE%"=="dev" goto :run_dev
goto :run_prod

:run_dev
echo [1/3] dev 이미지 빌드 중...
call docker compose %COMPOSE_P% %COMPOSE_ENV% --profile dev build
if errorlevel 1 (
  set "MSG=dev 이미지 빌드가 실패했습니다. 위의 오류를 확인해 주세요."
  goto :fail
)

echo [2/3] dev 컨테이너 시작 및 준비 대기 중(최대 %WAIT_TIMEOUT%초)...
call docker compose %COMPOSE_P% %COMPOSE_ENV% --profile dev up -d --wait --wait-timeout %WAIT_TIMEOUT%
if errorlevel 1 goto :fail_dev_up

echo [3/3] 컨테이너 상태
call docker compose %COMPOSE_P% %COMPOSE_ENV% --profile dev ps

call :published_port db 5432 DB_PORT_VAL
if errorlevel 1 goto :fail
call :published_port backend-dev 8080 BACKEND_PORT_VAL
if errorlevel 1 goto :fail
call :published_port frontend-dev 5173 FRONTEND_PORT_VAL
if errorlevel 1 goto :fail

echo.
echo 접속 주소 (dev)
echo   화면    : http://localhost:%FRONTEND_PORT_VAL%
echo   서버 API: http://localhost:%BACKEND_PORT_VAL%
echo   DB      : localhost:%DB_PORT_VAL%
echo 내리기: docker-down.bat dev
goto :done

:fail_dev_up
echo.
echo [오류] dev 컨테이너가 정상 기동하지 못했습니다.
call docker compose %COMPOSE_P% %COMPOSE_ENV% --profile dev ps -a
echo.
echo 로그 확인: docker compose --profile dev logs backend-dev
echo           docker compose --profile dev logs db
echo           docker compose --profile dev logs frontend-dev
echo 참고: DB 인증 오류가 나면 기존 DB 볼륨을 만든 계정과 .env 의 DB_USERNAME·DB_PASSWORD 가 다른지 확인하세요.
goto :fail_silent

:run_prod
echo [1/3] prod 이미지 빌드 중...
call docker compose %COMPOSE_P% %COMPOSE_ENV% --profile prod build db-prod backend-prod frontend-prod
if errorlevel 1 (
  set "MSG=prod 이미지 빌드가 실패했습니다. 위의 오류를 확인해 주세요."
  goto :fail
)

echo [2/3] prod 컨테이너 시작 및 준비 대기 중(최대 %WAIT_TIMEOUT%초)...
call docker compose %COMPOSE_P% %COMPOSE_ENV% --profile prod up -d --wait --wait-timeout %WAIT_TIMEOUT% db-prod backend-prod frontend-prod
if errorlevel 1 goto :fail_prod_up

echo [3/3] 컨테이너 상태
call docker compose %COMPOSE_P% %COMPOSE_ENV% --profile prod ps db-prod backend-prod frontend-prod

call :published_port frontend-prod 80 PROD_PORT_VAL
if errorlevel 1 goto :fail
if "%PROD_PORT_VAL%"=="80" (
  set "PROD_URL=http://localhost"
) else (
  set "PROD_URL=http://localhost:%PROD_PORT_VAL%"
)

echo.
echo 접속 주소 (prod)
echo   화면·API: %PROD_URL%
echo 로컬 확인용입니다. prod DB는 예시 데이터를 넣지 않습니다. 테스트 서버의 구성은 docs/architecture.md 6장에 있습니다.
echo 내리기: docker-down.bat prod
goto :done

:fail_prod_up
echo.
echo [오류] prod 컨테이너가 정상 기동하지 못했습니다.
call docker compose %COMPOSE_P% %COMPOSE_ENV% --profile prod ps -a db-prod backend-prod frontend-prod
echo.
echo 로그 확인: docker compose --profile prod logs backend-prod
echo           docker compose --profile prod logs db-prod
echo 참고: DB 인증 오류가 나면 기존 DB 볼륨을 만든 계정과 .env 의 PROD_DB_USERNAME·PROD_DB_PASSWORD 가 다른지 확인하세요.
goto :fail_silent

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
:fail_silent
if "%KEEP_OPEN%"=="1" pause
exit /b 1

:usage
echo 사용법: docker-up.bat [dev^|prod]
echo   dev  : DB + 서버(소스 마운트) + 화면(Vite 개발 서버)을 빌드하고 올린다.
echo   prod : 내 컴퓨터에서 예시 데이터 없이 서버(jar)와 화면(Nginx)을 돌려 보는 확인용입니다.
echo          테스트 서버의 구성은 docs/architecture.md 6장에 있습니다.
echo   인자 없이 실행하면 프로필을 물어본다.
exit /b 0

rem .env 에서 키 값을 읽는다(주석 # 제외, 값 안의 = 유지).
:read_env
set "%~2="
for /f "usebackq eol=# tokens=1,* delims==" %%A in ("%ENV_FILE%") do (
  for /f "tokens=1" %%K in ("%%A") do (
    if "%%K"=="%~1" set "%~2=%%B"
  )
)
exit /b 0

:require_env
call :read_env "%~1" _REQ_VAL
if not defined _REQ_VAL (
  set "MSG=.env 파일에 %~1 값을 적어 주세요."
  exit /b 1
)
exit /b 0

rem Compose가 반환한 바인딩에서 마지막 콜론 뒤의 호스트 포트를 읽는다.
:published_port
set "_PORT_BINDING="
for /f "delims=" %%A in ('docker compose %COMPOSE_P% %COMPOSE_ENV% --profile %PROFILE% port %~1 %~2') do set "_PORT_BINDING=%%A"
if not defined _PORT_BINDING (
  set "MSG=%~1의 공개 포트를 확인하지 못했습니다."
  exit /b 1
)
for %%P in ("%_PORT_BINDING::=" "%") do set "%~3=%%~P"
exit /b 0
