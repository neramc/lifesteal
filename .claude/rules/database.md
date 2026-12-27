---
paths:
  - "src/main/java/dev/lifesteal/persistence/**/*.java"
  - "src/main/java/dev/lifesteal/application/**/*.java"
  - "src/main/resources/db/**/*.sql"
  - "src/test/java/dev/lifesteal/persistence/**/*.java"
---

# 데이터베이스 규칙

자세한 내용은 `docs/DATABASE.md`에 있다.

- JDBC `Connection`은 `Database`의 전용 스레드 밖으로 나가지 않는다. 저장소 객체를 필드에 보관하지 않는다.
- 모든 쓰기는 `BEGIN IMMEDIATE` 트랜잭션 하나 안에서 끝낸다. 외부 콜백이나 대기를 트랜잭션 안에 넣지 않는다.
- 검증은 Java 검사에만 의존하지 않는다. 조건부 `UPDATE`의 변경 행 수, `CHECK`, `UNIQUE`, 외래 키로 함께 보장한다.
- 하트가 바뀌면 `operations`, `heart_transactions`, 통계를 같은 트랜잭션에서 기록한다.
- 값은 항상 `PreparedStatement` 파라미터로 바인딩한다.
- 배포된 마이그레이션 파일은 수정하지 않는다. 스키마 변경은 새 `V<번호>__<이름>.sql`로 추가한다. (`/database-migration`)
- 기존 데이터베이스를 삭제하거나 초기화하는 코드를 추가하지 않는다. 열 수 없으면 플러그인을 비활성화하고 이유를 알린다.
- 전투 타격마다 쓰지 않는다. 사망, 거래, 부활처럼 의미 있는 변화만 기록한다.
- 커넥션 풀과 ORM은 측정 근거 없이 도입하지 않는다.
