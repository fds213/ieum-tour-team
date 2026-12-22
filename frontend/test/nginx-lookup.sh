#!/bin/sh
# 실행: sh frontend/test/nginx-lookup.sh (도커만 필요, 포트를 공개하거나 DB에 연결하지 않는다)
set -eu
cd "$(dirname "$0")"

# 가짜 서버가 받은 주소와 머리글을 돌려준다. 444로 응답 없이 연결을 닫아 프록시 오류도 만든다.
id=$(docker run -d --network none --add-host backend-prod:127.0.0.1 \
    -v "$PWD/../nginx.conf:/etc/nginx/conf.d/default.conf:ro" nginx:stable-alpine sh -ec '
    cat >/etc/nginx/conf.d/backend.conf <<\CONF
server {
    listen 127.0.0.1:8080;
    access_log off;
    location ~ ^/(oauth2|login/oauth2|files)/ {
        if ($arg_disconnect) { return 444; }
        return 200 "$request_uri|$http_host|$http_x_forwarded_host|$http_x_forwarded_proto|$http_x_forwarded_for|$http_x_forwarded_port";
    }
    location / {
        if ($arg_disconnect) { return 444; }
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

callback = "/login/oauth2/code/google?code=sampleCode76&state=sampleState76"
for path in ["/oauth2/authorization/google", callback, "/files/example"]:
    client.request("GET", path, headers={"Host": "localhost:8081", "X-Forwarded-Proto": "https",
                      "X-Forwarded-For": "192.0.2.1", "X-Forwarded-Port": "443"})
    response = client.getresponse()
    assert response.status == 200 and response.read().decode() == path + "|localhost:8081|localhost:8081|http|127.0.0.1|8081"
    if path == callback:
        assert response.headers["Referrer-Policy"] == "no-referrer"
status, _, headers = request("GET", callback + "&disconnect=1", 1)
assert status == 502 and headers["Referrer-Policy"] == "no-referrer"
client.request("GET", "/login/complete", headers={"Referer": "http://localhost:8081" + callback})
response = client.getresponse()
assert response.status == 200 and b"<html" in response.read()

for page in ["success", "fail"]:
    status, body, headers = request("GET", "/reservations/card-payment/" + page + "?paymentKey=sampleReturn12", 1)
    assert status == 200 and b"<html" in body
    assert headers["Referrer-Policy"] == "no-referrer"
    assert headers["Cache-Control"] == "no-store"
    assert headers["X-Frame-Options"] == "DENY" and headers["X-Content-Type-Options"] == "nosniff"

for base in ["/api/reservations/", "/api/me/reservations/"]:
    prepare = base + "sampleReservation12/card-payments"
    order = prepare + "/sampleOrder12"
    for method, path in [("POST", prepare), ("POST", order + "/confirm"), ("GET", order)]:
        assert request(method, path, 1)[0] == 200
        assert request(method, path + "?disconnect=1", 1)[0] == 502
for path in ["/api/admin/reservations/12/card-payments/sampleOrder12/reconcile",
             "/api/admin/refunds/12/card-cancellations"]:
    assert request("POST", path, 1)[0] == 200
    assert request("POST", path + "?disconnect=1", 1)[0] == 502
PY
# 실제로 읽은 설정에서 카드 요청 자리의 응답 제한만 확인한다.
docker exec "$id" nginx -T 2>&1 | sed -n '/location .*card-payments/,/^    }/p' | grep -q '^ *proxy_read_timeout 300s;'
logs=$(docker logs "$id" 2>&1)
echo "$logs" | grep -q '/files/example'
echo "$logs" | grep -q '/login/complete'
echo "$logs" | grep -q '"OAuth callback" 502'
if echo "$logs" | grep -Eq 'sampleCode76|sampleState76'; then
    echo "콜백 값이 nginx 기록에 남았습니다." >&2
    exit 1
fi
echo "소셜 로그인·파일·화면 경로, 콜백 성공·오류와 다음 요청 기록 확인"
echo "$logs" | grep -q '/reservations/card-payment/success'
if echo "$logs" | grep -Eq 'sampleReturn12|sampleReservation12|sampleOrder12|card-payments|card-cancellations'; then
    echo "카드 결제 주소나 복귀 값이 nginx 기록에 남았습니다." >&2
    exit 1
fi
echo "결제 복귀 머리글, 카드 요청 300초와 정상·오류 기록 확인"
