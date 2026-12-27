#!/usr/bin/env bash
# 배포 JAR의 메타데이터와 내용을 검사한다. 사용법: scripts/verify-jar.sh [JAR 경로]
set -euo pipefail
cd "$(dirname "${BASH_SOURCE[0]}")/.."

version="$(sed -n 's/^version=//p' gradle.properties)"
jar="${1:-build/libs/Lifesteal-${version}.jar}"
[[ -f "$jar" ]] || { echo "JAR이 없습니다: $jar" >&2; exit 1; }

entries="$(unzip -Z1 "$jar")"
descriptor="$(unzip -p "$jar" plugin.yml)"
failures=0

fail() { echo "실패: $1" >&2; failures=$((failures + 1)); }
require_entry() { grep -qxF "$1" <<<"$entries" || fail "필요한 항목이 없습니다: $1"; }
reject_prefix() { ! grep -q "^$1" <<<"$entries" || fail "서버가 제공하는 클래스가 포함되었습니다: $1"; }
require_line() { grep -qE "$1" <<<"$descriptor" || fail "plugin.yml에 필요한 값이 없습니다: $1"; }

require_line "^name: Lifesteal$"
require_line "^version: ['\"]?${version//./\\.}['\"]?$"
require_line "^api-version: "
require_line "^folia-supported: true$"
main_class="$(sed -n 's/^main: *//p' <<<"$descriptor")"
require_entry "${main_class//.//}.class"

require_entry config.yml
require_entry messages_ko.yml
require_entry db/migration/V1__initial_schema.sql
require_entry META-INF/LICENSE
require_entry META-INF/services/java.sql.Driver
require_entry org/sqlite/JDBC.class
for platform in Linux/x86_64 Linux/aarch64 Linux-Musl/x86_64; do
  require_entry "org/sqlite/native/$platform/libsqlitejdbc.so"
done
require_entry org/sqlite/native/Windows/x86_64/sqlitejdbc.dll
require_entry org/sqlite/native/Mac/aarch64/libsqlitejdbc.dylib

for prefix in org/slf4j/ net/kyori/ org/bukkit/ io/papermc/ com/google/ org/junit/; do
  reject_prefix "$prefix"
done

duplicates="$(sort <<<"$entries" | uniq -d)"
[[ -z "$duplicates" ]] || fail "중복 항목이 있습니다: $duplicates"

if ((failures > 0)); then
  exit 1
fi
echo "JAR 확인 완료: $jar ($(wc -l <<<"$entries")개 항목, $(du -h "$jar" | cut -f1))"
