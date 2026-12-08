#!/usr/bin/env bash
# Docker Compose 컨테이너 내리기 스크립트 (macOS · Linux · Windows Git Bash).
# 컨테이너만 중지·제거하고 볼륨과 데이터는 지우지 않는다.
# 사용법: ./docker-down.sh [dev|prod|all]   (인자 없으면 all)
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
cd "$ROOT_DIR"

usage() {
  echo "사용법: ./docker-down.sh [dev|prod|all]"
  echo "  dev  : dev 컨테이너(db·backend-dev·frontend-dev)만 내린다."
  echo "  prod : prod 컨테이너(db-prod·backend-prod·frontend-prod)만 내린다."
  echo "  all  : dev·prod 컨테이너를 모두 내린다(기본값)."
  echo "참고: 볼륨과 DB 데이터는 지우지 않습니다."
}

if [[ $# -gt 1 ]]; then
  echo "[오류] 인자는 하나만 적어 주세요." >&2
  usage >&2
  exit 1
fi

TARGET="${1:-all}"
case "$TARGET" in
  -h|--help)
    usage
    exit 0
    ;;
  dev|prod|all)
    ;;
  *)
    echo "[오류] 알 수 없는 대상입니다: $TARGET" >&2
    usage >&2
    exit 1
    ;;
esac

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

case "$TARGET" in
  dev)
    DEV_SERVICES=(frontend-dev backend-dev db)
    echo "[1/2] dev 컨테이너를 내리는 중(볼륨·데이터 유지)..."
    run_compose --profile dev stop "${DEV_SERVICES[@]}"
    run_compose --profile dev rm -f "${DEV_SERVICES[@]}"
    ;;
  prod)
    PROD_SERVICES=(frontend-prod backend-prod db-prod)
    echo "[1/2] prod 컨테이너를 내리는 중(볼륨·데이터 유지)..."
    run_compose --profile prod stop "${PROD_SERVICES[@]}"
    run_compose --profile prod rm -f "${PROD_SERVICES[@]}"
    ;;
  all)
    echo "[1/2] 모든 컨테이너(dev·prod)를 내리는 중(볼륨·데이터 유지)..."
    run_compose --profile dev --profile prod down
    ;;
esac

echo "[2/2] 남은 컨테이너 상태"
run_compose --profile dev --profile prod ps -a
echo "완료: 컨테이너만 내렸으며 볼륨과 데이터는 유지됩니다."
