#!/usr/bin/env bash
# CHANGELOG.md에서 한 버전의 내용을 출력한다. 사용법: scripts/release-notes.sh <버전>
set -euo pipefail
cd "$(dirname "${BASH_SOURCE[0]}")/.."

version="${1:?사용법: scripts/release-notes.sh <버전>}"
notes="$(awk -v heading="## [$version]" '
  /^## / { inside = (index($0, heading) == 1); next }
  inside { print }
' CHANGELOG.md)"

if [[ -z "${notes//[[:space:]]/}" ]]; then
  echo "CHANGELOG.md에 [$version] 항목이 없습니다." >&2
  exit 1
fi
sed '/./,$!d' <<<"$notes"
