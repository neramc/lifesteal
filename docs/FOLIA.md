# Folia 스레드 규칙

Folia는 월드를 여러 리전으로 나누고 리전마다 다른 스레드에서 틱을 실행한다. 메인 스레드가 없으므로 "이 데이터는 누구의 것인가"를 항상 따져야 한다.

## 어느 스레드에서 실행하는가

| 작업 | 스레드 | 코드 |
| --- | --- | --- |
| 플레이어의 체력, 게임 모드, 인벤토리 변경 | 플레이어를 소유한 리전 | `Scheduling.onPlayer` → `EntityScheduler` |
| 아이템 떨어뜨리기, 블록 조회 | 위치를 소유한 리전 | `Scheduling.atPoint` → `RegionScheduler` |
| 서버 전체 공지 | 전역 리전 | `Scheduling.global` → `GlobalRegionScheduler` |
| 설정 파일 읽기 | 비동기 | `Scheduling.async` → `AsyncScheduler` |
| SQL | DB 전용 스레드 | `Database.submit` |

`Scheduling`이 스케줄러를 사용하는 유일한 통로다. 이벤트 핸들러와 명령어는 이미 해당 플레이어의 소유 스레드에서 실행되지만, DB 결과는 DB 스레드로 돌아오므로 반드시 다시 예약한다.

## 지켜야 할 것

1. `CompletableFuture`의 콜백에서 Bukkit 상태를 바꾸지 않는다. `Completions.handle`로 실패를 기록하고 `Scheduling`으로 넘긴다.
2. 리전 스레드에서 `join()`, `get()`, SQL을 호출하지 않는다. `join()`은 서버 시작 단계에서 DB를 여는 `Database.open`에만 있다.
3. 작업이 실행될 때 플레이어가 나갔을 수 있다. `EntityScheduler.execute`가 `false`를 반환하거나 retired 콜백이 호출되는 경우를 모두 처리한다.
4. `Player`, `Entity`, `World`, `Location`을 필드나 비동기 콜백에 보관하지 않는다. UUID, `PlayerIdentity`, `WorldPoint`만 넘긴다.
5. 다른 리전의 플레이어에게서는 UUID와 이름만 읽는다. 이 두 값은 소유 스레드 확인 없이 읽을 수 있다.
6. 이동은 `teleportAsync`만 사용한다. 청크는 `getChunkAtAsync`로 불러오고, 단순히 확인만 할 때는 `isChunkLoaded`를 쓴다.
7. 비활성화된 뒤에는 예약하지 않는다. 화면에 반영하지 못한 결과는 DB에 남아 다음 접속 때 적용된다.

## Paper와 다른 동작

Folia 26.3 소스 코드에서 확인하고 대응한 내용이다.

| Folia의 동작 | 대응 |
| --- | --- |
| `PlayerRespawnEvent`가 발생하지 않는다 | `EntityAddToWorldEvent`로 리스폰, 차원 이동, 접속을 함께 감지한다 |
| 킬러가 다른 리전에 있으면 `getKiller()`가 `null`이다 | 피해 이벤트에서 기록한 최근 5초의 공격자를 사용한다 |
| `Entity#teleport`는 예외를 던진다 | `teleportAsync`를 사용한다 |
| `Bukkit.getScheduler()`를 사용할 수 없다 | 위 표의 스케줄러만 사용한다. `ArchitectureTest`가 검사한다 |
| 종료할 때 플러그인이 먼저 비활성화되고 플레이어가 나중에 나간다 | 전투 상태로 서버가 종료되어도 처벌하지 않는다. 추가로 `isStopping()`을 확인한다 |

## 순서가 섞여도 안전한 이유

여러 리전의 사망이 동시에 도착해도 DB 스레드 하나가 순서대로 처리한다. 커밋 결과를 반영하는 작업은 순서가 바뀌거나 여러 번 실행될 수 있으므로, 전달받은 값이 아니라 실행 시점의 최신 스냅샷을 적용한다. 스냅샷은 `version`이 더 높을 때만 교체된다.

## 확인 방법

`/folia-audit` 스킬과 `folia-reviewer` 에이전트가 이 문서를 기준으로 코드를 검토한다. 자동 테스트로는 스레드 소유권을 증명할 수 없으므로 실제 서버에서 확인한 항목을 [테스트 문서](TESTING.md)에 따로 기록한다.

관련 결정: [ADR-0003](decisions/ADR-0003-folia-first.md)
