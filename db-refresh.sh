#!/bin/bash
# 이음여행 로컬 DB를 db/와 맞춘다. 0 = 일치, 1 = 실패, 2 = 그대로 둠.
mode=${1:-}

# 두 실행 스크립트 모두 이 파일을 컨테이너의 sh에 넘겨 아래 if 블록만 실행한다.
if [ "$mode" = --in-db ]; then
  set -eu -o pipefail
  export LC_ALL=C
  record=/var/lib/postgresql/ieum-db-files.txt
  cd /docker-entrypoint-initdb.d

  # 처음에는 임시 서버도 소켓을 연다. TCP는 본 서버가 뜰 때까지 기다리는 용도다.
  timeout 120 sh -c '
    until pg_isready -q -h 127.0.0.1 -U "$POSTGRES_USER" -d "$POSTGRES_DB"; do
      sleep 1
    done
  '

  # 초기화 대상인 SQL 파일 이름을 정렬한다. 처음 확인할 때만 -newer 조건을 받는다.
  sql_files() {
    find . -maxdepth 1 -type f -name '*.sql' "$@" -exec basename {} \; | sort
  }

  # 이름이 같아도 내용이 바뀌면 잡도록 "해시  이름"을 한 줄씩 정렬해 둔다.
  sql_hashes() {
    sql_files | while IFS= read -r f; do sha256sum "$f"; done | sort
  }

  # 처음 확인하기 전에 컨테이너를 지운 경우다. 29번 원본이 마지막일 때만
  # 그 트랜잭션의 마지막 명령으로 만든 색인이 실제로 커밋됐는지 본다.
  last_sql_applied() {
    last=29_reservation_option.sql
    [ "$(sql_files | tail -n 1)" = "$last" ] || return 1
    [ "$(sha256sum "$last")" = "9d6f31e595b3c757eeb8bcccaa5f617897d9d962cc214b7b7819f13e066304ee  $last" ] || return 1
    index_exists=$(psql -XAt -U "$POSTGRES_USER" -d "$POSTGRES_DB" -c \
      "SELECT to_regclass('public.reservation_option_option_id_idx') IS NOT NULL" </dev/null) || return 1
    [ "$index_exists" = t ]
  }

  # 실패 뒤 재시작해도 TCP가 열린다. 호스트에 같은 컨테이너의 로그 확인을 요청한다.
  if [ ! -f "$PGDATA/ieum-init-complete" ]; then
    case "${3:-}" in
      init-complete) ;;
      no-log)
        if [ "$2" != check ] || ! last_sql_applied; then
          echo "PostgreSQL 초기화 완료 로그와 마지막 SQL 실행을 확인하지 못했습니다." >&2
          echo "일치 기록을 쓰지 않았습니다. README 「main을 받은 뒤 로컬 DB 맞추기」에서 복구 방법을 확인하세요." >&2
          exit 1
        fi ;;
      *) exit 3 ;;
    esac
    # 컨테이너를 다시 만들면 로그가 사라지므로 확인한 사실은 DB와 함께 보관한다.
    touch "$PGDATA/ieum-init-complete"
  fi

  if [ "$2" = record ] || [ ! -f "$record" ]; then
    # 방금 새로 만든 DB는 수정 시각을 보지 않는다.
    if [ "$2" = check ]; then
      newer=$(sql_files -newer "$PGDATA/PG_VERSION")
      if [ -n "$newer" ]; then
        echo "이 DB에는 확인 기록이 없어 파일 수정 시각으로 봤습니다. 저장소를 새로 받았거나 브랜치를 오갔다면 빠진 파일이 없어도 표시될 수 있습니다."
        printf '%s\n' "$newer"
        exit 0
      fi
    fi
    tmp=$(mktemp "$record.XXXXXX")
    trap 'rm -f "$tmp"' EXIT
    sql_hashes > "$tmp"
    mv "$tmp" "$record"
  fi

  # 기록에 없거나 내용이 바뀐 파일 이름을 보인다. 옛 브랜치에서 기록에만 있는 줄은 무시한다.
  sql_hashes | comm -23 - "$record" | awk '{ print $2 }'
  exit 0
fi

# 따로 실행한 터미널에서만 결과를 읽을 시간을 준다.
finish() {
  if [ "$mode" != --from-start ] && [ -t 0 ]; then
    read -r -p "엔터를 누르면 끝납니다."
  fi
  exit "$1"
}

# 이유를 보여 주고 멈춘다.
fail() {
  echo "멈춤: $1" >&2
  finish 1
}

# 로컬 DB만 켠다. 초기화가 끝났는지는 파일을 확인할 때 본다.
start_db() {
  docker compose up -d --wait db || fail "DB가 켜지지 않았습니다. 이 폴더에서 docker compose logs db 로 이유를 보세요."
}

# 컨테이너에서 기록을 확인하거나(check) 새로 쓰고(record) 빠진 이름을 받는다.
db_files() {
  local id result evidence
  id=$(docker compose ps -q db) || return 1
  [ -n "$id" ] || return 1
  docker exec -i "$id" sh -s -- --in-db "$1" < db-refresh.sh
  result=$?
  [ "$result" = 3 ] || return "$result"

  # PostgreSQL 이미지가 모든 초기화 파일을 실행한 뒤 남기는 줄을 같은 컨테이너에서 찾는다.
  evidence=no-log
  if docker logs "$id" 2>/dev/null | docker exec -i "$id" grep -Fx 'PostgreSQL init process complete; ready for start up.' >/dev/null; then
    evidence=init-complete
  fi
  docker exec -i "$id" sh -s -- --in-db "$1" "$evidence" < db-refresh.sh
}

cd "$(dirname "$0")" || fail "저장소 폴더를 열지 못했습니다."
# Git Bash가 컨테이너 안의 경로를 Windows 경로로 바꾸지 않게 한다.
export MSYS_NO_PATHCONV=1

# 켜기 스크립트에서는 이미 docker compose up을 실행했다.
if [ "$mode" != --from-start ]; then
  [ -f .env ] || fail ".env 파일이 없습니다. README 「처음 한 번」 3번대로 만든 뒤 다시 실행하세요."
  docker info >/dev/null 2>&1 || fail "도커가 꺼져 있습니다. Docker Desktop을 켜고 잠시 기다린 뒤 다시 실행하세요."
  start_db
fi

files=$(db_files check) || fail "로컬 DB 초기화나 db/ 파일 확인에 실패했습니다. 이 폴더에서 docker compose logs db 로 이유를 보세요."
if [ -z "$files" ]; then
  echo "로컬 DB가 db/ 파일과 맞습니다."
  finish 0
fi

echo "다음 db/ 파일이 로컬 DB에서 빠졌을 수 있습니다."
printf '%s\n' "$files"
echo "로컬 DB를 지우고 새로 만들면 db/ 파일이 모두 다시 들어갑니다."
echo "로컬에서 넣은 데이터(상품·예약 등)는 모두 지워집니다."
printf '로컬 DB를 새로 만들까요? [y/N] '
IFS= read -r answer || answer=
if [ "$answer" != y ] && [ "$answer" != Y ]; then
  echo "그대로 둡니다. 새 표·칸이 없어 서버가 켜지지 않거나 오류가 날 수 있습니다."
  echo "나중에 ./db-refresh.sh 로 맞출 수 있습니다."
  finish 2
fi

# 실제로 연결된 볼륨을 확인한 뒤에만 컨테이너를 내린다.
db_id=$(docker compose ps -q db) || fail "로컬 DB 컨테이너를 확인하지 못했습니다."
[ -n "$db_id" ] || fail "로컬 DB 컨테이너를 찾지 못했습니다."
volume_format='{{range .Mounts}}{{if and (eq .Type "volume") (eq .Destination "/var/lib/postgresql")}}{{.Name}}{{end}}{{end}}'
volume=$(docker inspect --type container --format "$volume_format" "$db_id") || fail "로컬 DB 볼륨을 확인하지 못했습니다."
[ -n "$volume" ] || fail "로컬 DB 볼륨 이름을 찾지 못해 아무것도 지우지 않았습니다."
docker compose rm -sf db || fail "로컬 DB 컨테이너를 지우지 못했습니다."
docker volume rm "$volume" || fail "로컬 DB 볼륨을 지우지 못했습니다."
start_db

files=$(db_files record) || fail "새로 만든 로컬 DB를 확인하지 못했습니다. 이 폴더에서 docker compose logs db 로 이유를 보세요."
if [ -n "$files" ]; then
  printf '%s\n' "$files"
  fail "새로 만든 로컬 DB의 기록에 없는 파일이 남아 있습니다."
fi
echo "로컬 DB를 새로 만들었습니다. db/ 파일과 맞습니다."
finish 0
