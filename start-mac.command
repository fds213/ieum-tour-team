#!/bin/bash
# 이음여행 로컬 실행(맥) — DB·서버·화면을 한 번에 띄운다. Finder에서 이 파일을 두 번 누른다.
# 서버와 화면은 터미널 창을 하나씩 새로 열어 띄운다. 끄려면 그 창에서 Ctrl+C 를 누르거나 창을 닫는다.
# DB는 켜 둔 채로 둔다(끄기: 저장소 맨 위에서 docker compose down).
# 하는 일은 README 「실행」의 세 명령과 같다. Windows는 start-windows.bat.

cd "$(dirname "$0")" || exit 1
ROOT="$PWD"

# 이유를 보여 주고 멈춘다. 엔터를 누를 때까지 창을 남긴다.
fail() {
  echo
  echo "멈춤: $1"
  read -r -p "엔터를 누르면 끝납니다."
  exit 1
}

# 주소가 응답하면(상태 코드는 상관없다) 켜진 것으로 본다.
is_up() {
  curl -s -o /dev/null --max-time 2 "$1"
}

# 터미널 창을 새로 열고 그 폴더에서 명령을 돌린다.
open_window() {
  osascript - "$1" "$2" >/dev/null <<'EOF'
on run argv
  tell application "Terminal"
    do script "cd " & quoted form of (item 1 of argv) & " && " & (item 2 of argv)
    activate
  end tell
end run
EOF
}

[ -f .env ] || fail ".env 파일이 없습니다. README 「처음 한 번」 3번대로 만든 뒤 다시 실행하세요."
docker info >/dev/null 2>&1 || fail "도커가 꺼져 있습니다. Docker Desktop을 켜고 잠시 기다린 뒤 다시 실행하세요."

echo "[1/3] DB를 켭니다. 준비될 때까지 기다립니다..."
docker compose up -d --wait || fail "DB가 켜지지 않았습니다. 이 폴더에서 docker compose logs db 로 이유를 보세요."

echo "[2/3] 서버를 켭니다..."
if is_up http://localhost:8080; then
  echo "  서버가 이미 켜져 있어 그대로 둡니다."
else
  open_window "$ROOT/backend" "./gradlew bootRun" || fail "서버 창을 열지 못했습니다."
fi

echo "[3/3] 화면을 켭니다..."
if is_up http://localhost:5173; then
  echo "  화면이 이미 켜져 있어 그대로 둡니다."
else
  if [ ! -d frontend/node_modules ]; then
    echo "  화면 패키지를 처음 설치합니다(npm install)..."
    (cd frontend && npm install) || fail "npm install 이 실패했습니다. 위의 오류를 보세요."
  fi
  open_window "$ROOT/frontend" "npm run dev" || fail "화면 창을 열지 못했습니다."
fi

echo "서버와 화면이 응답하면 브라우저를 엽니다. 처음에는 몇 분 걸릴 수 있습니다..."
for _ in $(seq 1 300); do
  if is_up http://localhost:8080 && is_up http://localhost:5173; then
    open http://localhost:5173
    echo "다 켰습니다: http://localhost:5173 — 이 창은 닫아도 됩니다."
    exit 0
  fi
  sleep 2
done
fail "10분이 지나도 서버나 화면이 응답하지 않습니다. 서버 창과 화면 창의 오류를 보세요."
