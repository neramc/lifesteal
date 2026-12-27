---
paths:
  - "src/main/java/dev/lifesteal/platform/**/*.java"
  - "src/main/java/dev/lifesteal/bootstrap/**/*.java"
  - "src/main/java/dev/lifesteal/item/**/*.java"
  - "src/main/java/dev/lifesteal/messaging/**/*.java"
  - "src/main/java/dev/lifesteal/LifestealPlugin.java"
---

# Folia 규칙

전역 메인 스레드는 없다. 자세한 근거는 `docs/FOLIA.md`에 있다.

## 소유권

| 작업 | 실행 위치 |
| --- | --- |
| 체력, 게임 모드, 인벤토리, 개인 효과 | 해당 플레이어의 `EntityScheduler` |
| 블록 조회, 아이템 드롭 | 해당 위치의 `RegionScheduler` |
| 서버 전체 공지 | `GlobalRegionScheduler` |
| SQL | `Database` 전용 스레드 |

- 스케줄러는 `platform`의 스케줄링 어댑터를 통해서만 호출한다. `BukkitScheduler`와 `BukkitRunnable`은 금지다.
- 이벤트 핸들러는 필요한 값을 불변 객체로 복사한 뒤 비동기 작업을 제출한다.
- DB 콜백은 DB 스레드에서 실행된다. 콜백에서는 다시 스케줄링만 하고 Bukkit 객체를 만지지 않는다.
- 콜백에서 플레이어는 UUID로 다시 찾는다. 이전에 받은 `Player` 참조를 쓰지 않는다.
- 엔티티가 사라진 경우(retired 콜백, `null` 반환)를 항상 처리한다. 유실되면 안 되는 작업은 DB에 대기 상태로 남긴다.
- 동기화 작업은 전달받은 값이 아니라 실행 시점의 최신 스냅샷을 적용한다.

## 확인된 Folia 동작 (26.3)

- `PlayerRespawnEvent`, `PlayerPostRespawnEvent`는 발생하지 않는다. 리스폰은 `EntityAddToWorldEvent`로 감지한다.
- `getKiller()`는 킬러가 현재 리전에 없으면 `null`이다. 자체 공격 기록으로 보완한다.
- `Entity#teleport`는 예외를 던진다. `teleportAsync`를 쓴다.
- 종료 시 플러그인이 플레이어 퇴장 처리보다 먼저 비활성화되고, 리전 스케줄러는 이미 멈춰 있다.
- 새 API를 쓰기 전에 대상 버전의 Folia 소스나 Javadoc에서 존재와 스레드 조건을 확인한다.
