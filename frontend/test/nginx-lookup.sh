#!/bin/sh
# 실행: sh frontend/test/nginx-lookup.sh (도커만 필요, 포트를 공개하거나 DB에 연결하지 않는다)
set -eu
cd "$(dirname "$0")"

# 가짜 서버가 전달받은 주소를 돌려준다. 서버에서 온 429는 본문으로 구별한다.
id=$(docker run -d --network none --add-host backend-prod:127.0.0.1 \
    -v "$PWD/../nginx.conf:/etc/nginx/conf.d/default.conf:ro" nginx:stable-alpine sh -ec '
    cat >/etc/nginx/conf.d/backend.conf <<\CONF
server {
    listen 127.0.0.1:8080;
    location / {
        if ($arg_limited) { return 429 "backend"; }
        return 200 "$http_x_forwarded_for|$http_x_forwarded_port";
    }
}
CONF
    nginx -t
    exec nginx -g "daemon off;"
')
# 시작에 실패하면 설정 검사 결과를 남기고, 이 시험이 띄운 컨테이너만 정리한다.
cleanup() {
    if [ "$(docker inspect -f '{{.State.Pid}}' "$id")" -gt 0 ]; then
        docker stop "$id" >/dev/null
    else
        docker logs "$id" >&2
    fi
    docker rm "$id" >/dev/null
}
trap cleanup EXIT

# 같은 네트워크 공간에서 127.0.0.1로만 보낸다.
docker run --rm -i --network "container:$id" python:3-alpine python - <<'PY'
from http.client import HTTPConnection
import json
import time

lookup = "/api/reservations/lookup"
client = HTTPConnection("127.0.0.1", timeout=3)
for attempt in range(30):
    try:
        client.connect()
        break
    except ConnectionRefusedError:
        time.sleep(0.1)
else:
    raise RuntimeError("nginx 연결 실패")

# 매번 전달 머리글과 쿼리 문자열을 바꿔도 한도를 같이 써야 한다.
def request(method, path, i):
    client.request(method, path, headers={"X-Forwarded-For": f"192.0.2.{i}", "X-Forwarded-Port": "1111"})
    response = client.getresponse()
    return response.status, response.read(), response.headers

assert request("POST", lookup + "?limited=1", 1)[:2] == (429, b"backend")
for i in range(2, 21):
    assert request("POST", lookup + f"?n={i}", i)[:2] == (200, b"127.0.0.1|")
status, body, headers = request("POST", lookup, 21)
assert status == 429 and headers["Content-Type"] == "application/json"
assert headers["Cache-Control"] == "no-store" and headers["X-Content-Type-Options"] == "nosniff"
assert json.loads(body) == {
    "success": False, "data": None,
    "error": {"code": "RESERVATION_LOOKUP_LIMITED", "message": "잠시 뒤에 다시 시도해 주세요.", "fieldErrors": []}
}
assert request("GET", lookup, 22)[0] == 200
assert request("POST", "/api/reservations", 23)[0] == 200
print("조회 POST 제한, 전달 머리글, 서버 429, 다른 요청 통과 확인")
PY
