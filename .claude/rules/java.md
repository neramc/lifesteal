---
paths:
  - "src/**/*.java"
  - "build.gradle.kts"
  - "gradle/libs.versions.toml"
---

# Java 규칙

- Java 25를 기준으로 한다. 값 객체는 `record`, 닫힌 결과 타입은 `sealed interface`와 패턴 매칭 `switch`를 쓴다.
- 포맷은 Spotless(palantir-java-format)가 결정한다. 손으로 맞추지 말고 `./gradlew spotlessApply`를 실행한다.
- 컴파일 경고는 오류다(`-Xlint:all -Werror`). `@SuppressWarnings`는 이유를 주석으로 남길 때만 쓴다.
- 이름은 도메인 용어를 쓴다. 약어와 `Manager`, `Util` 같은 모호한 이름은 피한다.
- 예상 가능한 실패(하트 부족, 쿨다운)는 결과 타입으로, 예상하지 못한 실패는 예외로 표현한다.
- `CompletableFuture`를 버리지 않는다. 호출자에게 반환하거나 실패를 로그로 남기는 처리를 붙인다.
- 예외를 삼키지 않는다. 로그에는 `operationId`와 플레이어 UUID를 남겨 추적할 수 있게 한다.
- 주석은 코드로 드러나지 않는 이유(스레드 소유권, 충돌 복구 순서)만 적는다.
- 의존성은 `gradle/libs.versions.toml`에 정확한 버전으로 추가하고 `gradle.lockfile`을 갱신한다. 표준 라이브러리나 Paper API로 가능하면 추가하지 않는다.
