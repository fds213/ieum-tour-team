#!/usr/bin/env bash
# Docker Compose 이미지 빌드와 컨테이너 실행 스크립트 (macOS · Linux · Windows Git Bash).
# 사용법: ./docker-up.sh <dev|prod>
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
cd "$ROOT_DIR"

usage() {
  echo "사용법: ./docker-up.sh <dev|prod>"
  echo "  dev  : DB + 서버(소스 마운트) + 화면(Vite 개발 서버)을 빌드하고 올린다."
  echo "  prod : 운영 DB(예시 데이터 제외) + 서버(jar) + 화면(Nginx)을 빌드하고 올린다."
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

if [[ ! -f .env ]]; then
  echo "[오류] .env 파일이 없습니다. 먼저 .env.example 을 복사해 값을 채워 주세요." >&2
  echo "  cp .env.example .env" >&2
  exit 1
fi

# .env 에서 값 하나를 읽는다(Windows CRLF 와 앞뒤 따옴표 처리, 셸로 실행하지 않음).
read_env() {
  local key="$1"
  local line value
  line="$(grep -E "^[[:space:]]*${key}=" .env | tail -n 1 || true)"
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
  require_env PROD_DB_USERNAME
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

# 외부에서 COMPOSE_PROJECT_NAME 을 지정하면 -p 로 전달해 compose 의 name: 보다 우선 적용한다.
run_compose() {
  if [[ -n "${COMPOSE_PROJECT_NAME:-}" ]]; then
    docker compose -p "$COMPOSE_PROJECT_NAME" "$@"
  else
    docker compose "$@"
  fi
}

if [[ "$PROFILE" == "dev" ]]; then
  echo "[1/3] dev 이미지 빌드 중..."
  run_compose --profile dev build

  echo "[2/3] dev 컨테이너 시작 중..."
  run_compose --profile dev up -d

  echo "[3/3] 컨테이너 상태"
  run_compose --profile dev ps

  db_port="$(read_env DB_PORT)"
  backend_port="$(read_env BACKEND_PORT)"
  frontend_port="$(read_env FRONTEND_PORT)"
  db_port="${db_port:-5433}"
  backend_port="${backend_port:-8080}"
  frontend_port="${frontend_port:-5173}"

  echo ""
  echo "접속 주소 (dev)"
  echo "  화면    : http://localhost:${frontend_port}"
  echo "  서버 API: http://localhost:${backend_port}"
  echo "  DB      : localhost:${db_port}"
  echo "내리기: docker compose --profile dev down"
else
  PROD_SERVICES=(db-prod backend-prod frontend-prod)

  echo "[1/3] prod 이미지 빌드 중..."
  run_compose --profile prod build "${PROD_SERVICES[@]}"

  echo "[2/3] prod 컨테이너 시작 중..."
  run_compose --profile prod up -d "${PROD_SERVICES[@]}"

  echo "[3/3] 컨테이너 상태"
  run_compose --profile prod ps "${PROD_SERVICES[@]}"

  prod_port="$(read_env PROD_FRONTEND_PORT)"
  prod_port="${prod_port:-8081}"
  if [[ "$prod_port" == "80" ]]; then
    prod_url="http://localhost"
  else
    prod_url="http://localhost:${prod_port}"
  fi

  echo ""
  echo "접속 주소 (prod)"
  echo "  화면·API: ${prod_url}"
  echo "참고: prod DB 는 예시 데이터(db/*_sample.sql)를 넣지 않습니다."
  echo "내리기: docker compose --profile prod down"
fi
