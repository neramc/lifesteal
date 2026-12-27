---
name: test-and-verify
description: 컴파일, 단위 테스트, SQLite 통합 테스트, 동시성·회귀 테스트를 실행하고 결과를 보고한다. 자동으로 검증할 수 없는 Folia 항목은 수동 체크리스트로 분리한다.
---

# 테스트와 검증

1. `git status --short --branch`로 검증 대상 상태를 기록한다.
2. 전체 검증을 실행한다.

   ```bash
   scripts/check.sh
   ```

   실패하면 해당 단계만 다시 실행해 원인을 찾는다: `./gradlew compileJava`, `./gradlew test`, `./gradlew sqliteTest`, `./gradlew spotlessCheck`.

3. 결과 XML에서 실제 실행 수를 확인한다. 캐시된 결과인지도 함께 적는다.

   ```bash
   grep -ho '<testsuite [^>]*' build/test-results/*/*.xml | grep -oE '(name|tests|skipped|failures|errors)="[^"]*"' | paste - - - - -
   ```

4. 다음 범주가 모두 다뤄졌는지 확인한다: 트랜잭션, 아이템 사용, 경계값, 동시성, 회귀. 빠진 범주가 있으면 보고한다.
5. 서버 JAR이 있으면 `scripts/folia-smoke-test.sh <server.jar>`를 실행한다. 없으면 실행하지 못했다고 적는다.
6. `docs/TESTING.md`의 수동 검증 체크리스트에서 이번 변경과 관련된 항목을 뽑아 제시한다.

## 보고 형식

| 구분 | 내용 |
| --- | --- |
| 자동 테스트 | 실행한 명령, 통과·실패·건너뜀 수 |
| 실제 Folia 서버 | 확인한 항목과 서버 빌드 번호 |
| 확인하지 못한 항목 | 이유와 수동 확인 방법 |

실행하지 않은 테스트를 통과로 적지 않는다.
