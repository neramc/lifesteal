---
name: release-check
description: 릴리스 준비 상태를 점검하고 한국어 보고서를 만든다. 브랜치, 빌드, 테스트, 포맷, 플러그인 메타데이터, JAR 내용, 문서, 미완성 코드를 확인한다. 커밋, 태그, 푸시, 게시는 하지 않는다.
disable-model-invocation: true
---

# 릴리스 점검

이 스킬은 **점검만** 한다. 브랜치, 커밋, 태그, 푸시, 릴리스를 만들지 않는다.

1. **저장소**: `git status --short --branch`로 `main`인지 확인한다. 커밋되지 않은 변경은 목록으로 보고하고 건드리지 않는다.
2. **깨끗한 빌드**: `./gradlew clean`으로 이전 산출물을 지운 뒤 `scripts/check.sh`를 실행한다.
3. **미완성 코드**: 결과가 없어야 한다.

   ```bash
   grep -rnE 'TODO|FIXME|XXX|UnsupportedOperationException|not implemented' src/main
   ```

4. **JAR 검사**: `scripts/verify-jar.sh build/libs/Lifesteal-<버전>.jar`로 다음을 확인한다.
   - `plugin.yml`의 `version`, `main`, `api-version`, `folia-supported: true`
   - `org/sqlite/` 클래스와 네이티브 라이브러리, `META-INF/services/java.sql.Driver`
   - 서버가 제공하는 `org/slf4j`, `net/kyori`, `org/bukkit`이 들어 있지 않음
5. **문서**: `README.md`, `CHANGELOG.md`, `docs/COMPATIBILITY.md`의 버전과 내용이 산출물과 일치하는지 확인한다.
6. **실제 서버 검증**: `docs/TESTING.md`에서 이번 버전으로 확인한 항목과 남은 항목을 구분한다.

## 보고서

`통과`, `실패`, `미확인`으로 나누고 실패와 미확인에는 이유를 적는다. 마지막에 릴리스 가능 여부를 한 문장으로 판단한다. 치명적이거나 높은 심각도의 문제, 또는 실패한 테스트가 있으면 릴리스할 수 없다고 적는다.
