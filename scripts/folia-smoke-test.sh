#!/usr/bin/env bash
# 실제 서버에 플러그인을 넣어 시작, 명령어, 정상 종료, 재시작을 확인한다.
# 사용법: LIFESTEAL_ACCEPT_EULA=true scripts/folia-smoke-test.sh <server.jar> [plugin.jar]
#
# 매번 run/ 아래에 새 서버 폴더를 만들므로 기존 서버나 월드를 건드리지 않는다. 127.0.0.1에서만 접속을 받는다.
# 플레이어가 필요한 동작은 확인하지 않는다. (docs/TESTING.md의 수동 검증 표)
set -euo pipefail
cd "$(dirname "${BASH_SOURCE[0]}")/.."

if [[ "${LIFESTEAL_ACCEPT_EULA:-}" != "true" ]]; then
  echo "서버를 실행하려면 Minecraft EULA(https://aka.ms/MinecraftEULA)에 동의해야 합니다." >&2
  echo "동의한다면 LIFESTEAL_ACCEPT_EULA=true를 지정해 다시 실행하세요." >&2
  exit 2
fi
[[ $# -ge 1 ]] || { echo "사용법: $0 <server.jar> [plugin.jar]" >&2; exit 2; }

version="$(sed -n 's/^version=//p' gradle.properties)"
server="$(realpath "$1")"
plugin="$(realpath "${2:-build/libs/Lifesteal-${version}.jar}")"
java="${JAVA_HOME:+$JAVA_HOME/bin/}java"
startup_timeout="${LIFESTEAL_STARTUP_TIMEOUT:-300}"
port="${LIFESTEAL_TEST_PORT:-25599}"

cache="$PWD/run/cache"
mkdir -p "$cache"
directory="$(mktemp -d "$PWD/run/smoke.XXXXXX")"
mkdir "$directory/plugins"
cp "$plugin" "$directory/plugins/"
echo "eula=true" >"$directory/eula.txt"
cat >"$directory/server.properties" <<PROPERTIES
server-ip=127.0.0.1
server-port=$port
online-mode=true
level-type=minecraft\:flat
view-distance=2
simulation-distance=2
spawn-protection=0
PROPERTIES

server_pid=""
cleanup() {
  if [[ -n "$server_pid" ]] && kill -0 "$server_pid" 2>/dev/null; then
    kill "$server_pid"
    wait "$server_pid" || true
  fi
}
trap cleanup EXIT

fail() {
  echo "실패: $1" >&2
  echo "로그: $log" >&2
  tail -n 40 "$log" >&2
  exit 1
}

wait_for() {
  local text="$1" limit="$2" start=$SECONDS
  until grep -qF -- "$text" "$log"; do
    kill -0 "$server_pid" 2>/dev/null || fail "서버가 종료되었습니다. 기다리던 로그: $text"
    ((SECONDS - start < limit)) || fail "${limit}초 안에 로그가 나오지 않았습니다: $text"
    sleep 0.5
  done
}

command_shows() {
  echo "$1" >&3
  wait_for "$2" 15
}

run_server() {
  log="$directory/console-$1.log"
  local console="$directory/console-$1.in"
  : >"$log"
  mkfifo "$console"
  # 시스템 로캘이 UTF-8이 아니어도 한국어 로그를 확인할 수 있게 한다.
  (cd "$directory" && exec "$java" -Xms512m -Xmx2g -Dstdout.encoding=UTF-8 -Dstderr.encoding=UTF-8 \
    -DbundlerRepoDir="$cache" -jar "$server" --nogui) \
    <"$console" >"$log" 2>&1 &
  server_pid=$!
  exec 3>"$console"

  wait_for "Done (" "$startup_timeout"
  wait_for "Lifesteal을 시작했습니다." 1
  command_shows "lifesteal help" "관리자 명령어"
  command_shows "hearts Lifesteal_None" "접속한 기록이 없습니다"
  command_shows "lifesteal top" "아직 기록이 없습니다."
  command_shows "lifesteal reload" "다시 불러왔습니다"
  echo "stop" >&3
  wait "$server_pid" || fail "서버가 비정상 종료했습니다."
  server_pid=""
  exec 3>&-

  grep -qF "모든 하트 거래를 저장하고 데이터베이스를 닫았습니다." "$log" || fail "정상 종료 로그가 없습니다."
  ! grep -nE 'dev\.lifesteal|ERROR.*Lifesteal|Lifesteal.*(ERROR|WARN)' "$log" || fail "플러그인 오류가 기록되었습니다."
  echo "확인: $1번째 실행의 시작, 명령어, 종료"
}

run_server 1
run_server 2

python3 - "$directory/plugins/Lifesteal/lifesteal.db" <<'PYTHON'
import sqlite3
import sys

connection = sqlite3.connect(f"file:{sys.argv[1]}?mode=ro", uri=True)
assert connection.execute("PRAGMA integrity_check").fetchone() == ("ok",)
assert connection.execute("SELECT COUNT(*) FROM schema_migrations").fetchone()[0] >= 1
print("확인: 데이터베이스 무결성")
PYTHON

echo "스모크 테스트 통과. 서버 폴더: $directory"
