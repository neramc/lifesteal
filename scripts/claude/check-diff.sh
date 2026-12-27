#!/usr/bin/env bash
# PostToolUse 훅: 방금 수정한 파일의 공백 오류와 충돌 표식을 검사한다.
# 문제가 있으면 종료 코드 2로 끝내 Claude에게 내용을 전달한다. 파일은 수정하지 않는다.
set -uo pipefail

project="${CLAUDE_PROJECT_DIR:-$(pwd)}"
file="$(python3 -c '
import json, sys
print(json.load(sys.stdin).get("tool_input", {}).get("file_path", ""))
')" || exit 0

[[ -n "$file" && -f "$file" ]] || exit 0
case "$file" in
  "$project"/*) ;;
  *) exit 0 ;;
esac
cd "$project" || exit 0
git check-ignore -q -- "$file" && exit 0

# --no-index 비교는 추적 여부와 관계없이 파일 전체를 검사한다.
problems="$(git -c core.whitespace=blank-at-eol,blank-at-eof,space-before-tab diff --no-index --check -- /dev/null "$file" 2>/dev/null | grep -v '^+')"
if [[ -n "$problems" ]]; then
  {
    echo "[check-diff] 공백 오류 또는 충돌 표식이 있습니다. 수정하세요:"
    echo "$problems" | head -n 20
  } >&2
  exit 2
fi
exit 0
