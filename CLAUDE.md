# Lifesteal

Folia 우선 Minecraft Lifesteal SMP 플러그인. 약 5~6명이 쓰는 소규모 서버가 대상이다.
목표는 정확한 하트 회계, 데이터 무결성, Folia 스레드 안전성, 낮은 런타임 비용이다. 대규모 네트워크용 설계는 하지 않는다.

## 반드시 지킬 것

- **브랜치는 `main`만 사용한다.** 브랜치·worktree·PR 생성, rebase, 강제 푸시, `reset --hard`, `clean`, `stash`는 금지다.
- 편집 전에 `git status --short --branch`로 브랜치와 기존 변경을 확인한다. `main`이 아니면 파일을 수정하지 말고 사용자에게 알린다.
- 사용자의 기존 변경을 덮어쓰거나 버리지 않는다.
- 커밋과 푸시는 사용자가 명시적으로 허락했을 때만 한다. 배포와 릴리스 게시는 하지 않는다.
- 사용자와의 대화, 문서, 플레이어 메시지는 한국어로 쓴다. 코드 식별자와 파일 이름은 영어로 쓴다.
- 실행하지 않은 테스트를 통과했다고 말하지 않는다. 자동 테스트와 실제 Folia 검증을 구분해서 보고한다.

## 명령

JDK 25가 필요하다. (`JAVA_HOME`이 JDK 25를 가리켜야 한다.)

| 목적 | 명령 |
| --- | --- |
| 전체 검증 | `scripts/check.sh` |
| 단위 테스트 | `./gradlew test` |
| SQLite 통합 테스트 | `./gradlew sqliteTest` |
| 포맷 적용 / 확인 | `./gradlew spotlessApply` / `./gradlew spotlessCheck` |
| 플러그인 JAR | `./gradlew shadowJar` → `build/libs/Lifesteal-<버전>.jar` |
| 실제 서버 스모크 테스트 | `scripts/folia-smoke-test.sh <server.jar>` |
| 훅 테스트 | `python3 scripts/claude/test_hooks.py` |

의존성을 바꾸면 `./gradlew dependencies --write-locks`로 `gradle.lockfile`을 갱신한다.

## 구조

단일 Gradle 모듈이며 패키지는 `dev.lifesteal` 아래에 있다. 의존 방향은 위에서 아래로만 흐른다.

- `bootstrap`, `platform`, `item`, `messaging`, `config`: Bukkit/Folia API를 사용하는 계층
- `application`: 게임 규칙을 트랜잭션으로 묶는 서비스. Bukkit을 모른다.
- `persistence`: SQLite. 전용 스레드 하나에서만 실행되고 Bukkit을 모른다.
- `domain`: 순수 규칙과 불변 값. 다른 계층을 모른다.

## 핵심 불변 조건

1. DB가 하트의 유일한 원본이다. 메모리 스냅샷과 최대 체력은 커밋 이후에 따라간다.
2. 한 번의 게임 행위는 `operationId` 하나, 트랜잭션 하나다. 중복 요청은 DB 제약으로 막는다.
3. 토큰 하나는 하트 하나다. `ISSUED → REDEEMED` 전이는 한 번만 일어난다.
4. 리전 스레드에서 SQL, `Future.get()`, `CompletableFuture.join()`을 호출하지 않는다.
5. 플레이어 변경은 `EntityScheduler`, 위치 작업은 `RegionScheduler`, 서버 전체 작업은 `GlobalRegionScheduler`에서만 한다.
6. `Player`, `Entity`, `World`를 필드나 비동기 콜백에 보관하지 않는다. UUID와 불변 값만 넘긴다.
7. Folia는 `PlayerRespawnEvent`를 발생시키지 않고, 다른 리전에 있는 킬러에 대해 `getKiller()`가 `null`을 반환한다.
8. 매 틱 작업, 주기적 DB 조회, NMS, 리플렉션, ORM, 커넥션 풀을 추가하지 않는다.

## 민감한 코드를 고치기 전에 읽을 것

경로별 규칙은 해당 파일을 열면 자동으로 로드된다. 직접 확인할 때는 다음을 본다.

| 대상 | 규칙 | 상세 문서 |
| --- | --- | --- |
| 스케줄러, 리스너, 엔티티 | `.claude/rules/folia.md` | `docs/FOLIA.md` |
| 스키마, 트랜잭션, 저장소 | `.claude/rules/database.md` | `docs/DATABASE.md` |
| 계층과 의존성 | `.claude/rules/architecture.md` | `docs/ARCHITECTURE.md` |
| 테스트 | `.claude/rules/testing.md` | `docs/TESTING.md` |
| 게임 규칙 | `.claude/rules/java.md` | `docs/GAMEPLAY.md` |

## 기능 개발 흐름

1. 요구 사항과 관련 문서를 확인하고, 가장 작은 올바른 설계를 고른다.
2. 규칙은 `domain`, 트랜잭션은 `application`, 서버 연동은 `platform`에 둔다.
3. 회귀 테스트를 함께 추가한다. 하트가 바뀌면 총량 보존과 중복 요청을 반드시 테스트한다.
4. Folia 소유권을 검토하고, 관련 문서와 `CHANGELOG.md`를 갱신한다.
5. `scripts/check.sh`를 실행하고 결과를 사실대로 보고한다.

스킬: `/implement-feature`, `/folia-audit`, `/performance-audit`, `/database-migration`, `/test-and-verify`, `/release-check`
검토 에이전트(읽기 전용): `folia-reviewer`, `performance-auditor`, `test-engineer`. 사소한 변경에는 사용하지 않는다.
