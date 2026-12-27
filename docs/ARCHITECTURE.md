# 아키텍처

단일 Gradle 모듈로 만든 플러그인이다. 약 5~6명이 쓰는 서버에 맞춰 구조를 작게 유지하고, 하트 회계와 스레드 소유권처럼 틀리면 안 되는 경계만 엄격하게 지킨다.

## 계층

```text
LifestealPlugin → bootstrap
                     │
        platform ────┼──── item · messaging · config     Bukkit/Folia API 사용
                     ▼
                application                              게임 행위 = 트랜잭션 하나
                     ▼
                persistence                              SQLite, 전용 스레드 하나
                     ▼
                  domain                                 순수 규칙과 불변 값
```

| 패키지 | 책임 | 주요 클래스 |
| --- | --- | --- |
| `bootstrap` | 객체 생성과 시작·종료 순서 | `Lifesteal` |
| `platform` | 이벤트, 스케줄링, 플레이어 반영 | `ServerIntegration`, `Scheduling`, `PlayerSynchronizer`, `DeathSettlement`, `ItemDelivery` |
| `platform.command` | Brigadier 명령어 트리 | `LifestealCommands`, `PlayerCommands`, `AdminCommands` |
| `item` | 커스텀 아이템 식별(PDC), 생성, 조합법 | `TokenTag`, `ItemFactory`, `CustomRecipes` |
| `messaging` | MiniMessage 메시지 | `Message`, `Messages` |
| `config` | 설정 파일 읽기와 검증 | `ConfigurationFiles`, `SettingsParser`, `Settings` |
| `application` | 사망 정산, 인출, 사용, 부활, 전투 상태, 순위 | `TransferService`, `HeartService`, `RevivalService`, `ItemService`, `CombatService`, `LeaderboardService` |
| `persistence` | 연결, 트랜잭션, 마이그레이션, 저장소 | `Database`, `UnitOfWork`, `SchemaMigrator` |
| `domain` | 하트 이동 계산, 플레이어 상태, 토큰 | `TransferPolicy`, `PlayerState`, `GameRules`, `ItemToken` |

`domain`, `application`, `persistence`는 `org.bukkit`, `io.papermc`, `net.kyori`를 import하지 않는다. 역방향 의존과 함께 `ArchitectureTest`가 소스 코드에서 검사한다.

## 요청 하나가 처리되는 과정

플레이어가 다른 플레이어를 처치한 경우다.

1. 피해자를 소유한 리전 스레드에서 `CombatListener`가 `PlayerDeathEvent`를 받는다.
2. `DeathSettlement`가 이번 생명의 사망을 처음 처리하는지 확인하고, 불변 값인 `DeathReport`만 만들어 `TransferService`에 넘긴다.
3. DB 스레드가 쿨다운 확인, 하트 이동, 통계, 원장 기록, 초과 하트의 토큰 발급을 트랜잭션 하나로 커밋한다.
4. 커밋 직후 `PlayerSynchronizer`가 두 플레이어의 스냅샷을 갱신하고, 각자의 `EntityScheduler`에 최대 체력 반영을 예약한다.
5. 결과 메시지와 아이템 배송도 소유 스레드로 다시 예약한다.

리전 스레드는 DB를 기다리지 않는다. 결과 타입은 `sealed interface`라서 새 경우를 추가하면 처리하지 않은 곳에서 컴파일 오류가 난다.

## 상태의 소유자

| 상태 | 소유자 | 수명 |
| --- | --- | --- |
| 하트, 탈락, 통계, 토큰, 쿨다운 | SQLite | 영구 |
| 접속 중인 플레이어의 최신 스냅샷 | `SessionRegistry` | 접속부터 퇴장까지 |
| 전투 상태, 사망 처리 여부, 사용 중인 토큰 | `PlayerSession` | 접속부터 퇴장까지 |
| 순위 캐시 | `LeaderboardService` | 다음 상태 변경까지 |

`Player` 객체는 어디에도 보관하지 않는다. UUID로 다시 찾는다.

## 시작과 종료

시작: 설정 검증 → DB 열기(무결성 확인, 마이그레이션) → 서비스 생성 → 커밋 알림 등록 → 조합법, 이벤트, 명령어 등록.

설정이나 DB에 문제가 있으면 이유를 콘솔에 남기고 플러그인만 비활성화한다. 잘못된 설정으로 하트를 깎거나 빈 DB로 시작하는 것보다 안전하다.

종료: 새 DB 요청 차단 → 제출된 작업을 모두 커밋(최대 10초) → 연결 닫기. 화면에 반영하지 못한 결과는 DB에 있으므로 다음 접속 때 이어진다.

## 의존성

실행 JAR에는 SQLite JDBC 드라이버만 포함한다. Adventure, Brigadier, slf4j는 서버가 제공한다. DI 프레임워크, ORM, 커넥션 풀, 캐시 라이브러리는 쓰지 않는다.

관련 결정: [ADR-0001](decisions/ADR-0001-single-module.md), [ADR-0004](decisions/ADR-0004-event-driven.md), [ADR-0005](decisions/ADR-0005-single-writer.md)
