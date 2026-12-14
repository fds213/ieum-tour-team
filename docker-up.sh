#!/usr/bin/env bash
# Docker Compose 이미지 빌드와 컨테이너 실행 스크립트 (macOS · Linux · Windows Git Bash).
# 사용법: ./docker-up.sh <dev|prod>
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
cd "$ROOT_DIR"

usage() {
  echo "사용법: ./docker-up.sh <dev|prod>"
  echo "  dev  : DB + 서버(소스 마운트) + 화면(Vite 개발 서버)을 빌드하고 올린다."
  echo "  prod : 내 컴퓨터에서 예시 데이터 없이 서버(jar)와 화면(Nginx)을 돌려 보는 확인용입니다."
  echo "         테스트 서버의 구성은 docs/architecture.md 6장에 있습니다."
}

if [[ $# -ne 1 ]]; then
  usage >&2
  exit 1
fi

case "$1" in
  -h|--help)
    usage
    exit 0
    ;;
  dev|prod)
    PROFILE="$1"
    ;;
  *)
    echo "[오류] 알 수 없는 프로필입니다: $1" >&2
    usage >&2
    exit 1
    ;;
esac

ENV_FILE="${COMPOSE_ENV_FILE:-.env}"
WAIT_TIMEOUT="${DOCKER_WAIT_TIMEOUT:-300}"

if [[ ! -f "$ENV_FILE" ]]; then
  echo "[오류] ${ENV_FILE} 파일이 없습니다. 먼저 .env.example 을 복사해 값을 채워 주세요." >&2
  echo "  cp .env.example .env" >&2
  exit 1
fi

# .env 에서 값 하나를 읽는다(Windows CRLF 와 앞뒤 따옴표 처리, 셸로 실행하지 않음).
read_env() {
  local key="$1"
  local line value
  line="$(grep -E "^[[:space:]]*${key}=" "$ENV_FILE" | tail -n 1 || true)"
  value="${line#*=}"
  value="${value%$'\r'}"
  if [[ "$value" == \"*\" && "$value" == *\" ]]; then
    value="${value#\"}"
    value="${value%\"}"
  elif [[ "$value" == \'*\' && "$value" == *\' ]]; then
    value="${value#\'}"
    value="${value%\'}"
  fi
  printf '%s' "$value"
}

require_env() {
  local key="$1"
  local val
  val="$(read_env "$key")"
  if [[ -z "$val" ]]; then
    echo "[오류] .env 파일에 ${key} 값을 적어 주세요." >&2
    exit 1
  fi
}

# docker-compose.yml 의 기본 db 서비스가 DB_USERNAME·DB_PASSWORD 를 확인하므로 둘 다 비어 있지 않아야 한다.
require_env DB_USERNAME
require_env DB_PASSWORD
if [[ "$PROFILE" == "prod" ]]; then
  require_env PROD_DB_PASSWORD
fi

if ! command -v docker >/dev/null 2>&1; then
  echo "[오류] docker 명령을 찾을 수 없습니다. Docker Desktop 을 설치해 주세요." >&2
  exit 1
fi

if ! docker compose version >/dev/null 2>&1; then
  echo "[오류] docker compose 를 사용할 수 없습니다. Docker Desktop(Compose v2)을 확인해 주세요." >&2
  exit 1
fi

if ! docker info >/dev/null 2>&1; then
  echo "[오류] Docker 가 실행 중이 아닙니다. Docker Desktop 을 먼저 켜 주세요." >&2
  exit 1
fi

# 외부에서 COMPOSE_PROJECT_NAME·COMPOSE_ENV_FILE 을 지정하면 compose 에 전달한다.
run_compose() {
  local extra=()
  if [[ -n "${COMPOSE_PROJECT_NAME:-}" ]]; then
    extra+=(-p "$COMPOSE_PROJECT_NAME")
  fi
  if [[ -n "${COMPOSE_ENV_FILE:-}" ]]; then
    extra+=(--env-file "$COMPOSE_ENV_FILE")
  fi
  if [[ ${#extra[@]} -gt 0 ]]; then
    docker compose "${extra[@]}" "$@"
  else
    docker compose "$@"
  fi
}

# Compose가 반환한 바인딩에서 호스트 포트를 읽는다.
published_port() {
  local binding
  binding="$(run_compose --profile "$PROFILE" port "$1" "$2")" || return 1
  printf '%s' "${binding##*:}"
}

if [[ "$PROFILE" == "dev" ]]; then
  echo "[1/3] dev 이미지 빌드 중..."
  run_compose --profile dev build

  echo "[2/3] dev 컨테이너 시작 및 준비 대기 중(최대 ${WAIT_TIMEOUT}초)..."
  if ! run_compose --profile dev up -d --wait --wait-timeout "$WAIT_TIMEOUT"; then
    echo "" >&2
    echo "[오류] dev 컨테이너가 정상 기동하지 못했습니다." >&2
    run_compose --profile dev ps -a || true
    echo "" >&2
    echo "로그 확인: docker compose --profile dev logs backend-dev" >&2
    echo "          docker compose --profile dev logs db" >&2
    echo "          docker compose --profile dev logs frontend-dev" >&2
    echo "참고: DB 인증 오류가 나면 기존 DB 볼륨을 만든 계정과 .env 의 DB_USERNAME·DB_PASSWORD 가 다른지 확인하세요." >&2
    exit 1
  fi

  echo "[3/3] 컨테이너 상태"
  run_compose --profile dev ps

  db_port="$(published_port db 5432)"
  backend_port="$(published_port backend-dev 8080)"
  frontend_port="$(published_port frontend-dev 5173)"

  echo ""
  echo "접속 주소 (dev)"
  echo "  화면    : http://localhost:${frontend_port}"
  echo "  서버 API: http://localhost:${backend_port}"
  echo "  DB      : localhost:${db_port}"
  echo "내리기: ./docker-down.sh dev"
else
  PROD_SERVICES=(db-prod backend-prod frontend-prod)

  echo "[1/3] prod 이미지 빌드 중..."
  run_compose --profile prod build "${PROD_SERVICES[@]}"

  echo "[2/3] prod 컨테이너 시작 및 준비 대기 중(최대 ${WAIT_TIMEOUT}초)..."
  if ! run_compose --profile prod up -d --wait --wait-timeout "$WAIT_TIMEOUT" "${PROD_SERVICES[@]}"; then
    echo "" >&2
    echo "[오류] prod 컨테이너가 정상 기동하지 못했습니다." >&2
    run_compose --profile prod ps -a "${PROD_SERVICES[@]}" || true
    echo "" >&2
    echo "로그 확인: docker compose --profile prod logs backend-prod" >&2
    echo "          docker compose --profile prod logs db-prod" >&2
    echo "참고: DB 인증 오류가 나면 기존 DB 볼륨을 만든 계정과 .env 의 PROD_DB_USERNAME·PROD_DB_PASSWORD 가 다른지 확인하세요." >&2
    exit 1
  fi

  echo "[3/3] 컨테이너 상태"
  run_compose --profile prod ps "${PROD_SERVICES[@]}"

  prod_port="$(published_port frontend-prod 80)"
  if [[ "$prod_port" == "80" ]]; then
    prod_url="http://localhost"
  else
    prod_url="http://localhost:${prod_port}"
  fi

  echo ""
  echo "접속 주소 (prod)"
  echo "  화면·API: ${prod_url}"
  echo "로컬 확인용입니다. prod DB는 예시 데이터를 넣지 않습니다. 테스트 서버의 구성은 docs/architecture.md 6장에 있습니다."
  echo "내리기: ./docker-down.sh prod"
fi
