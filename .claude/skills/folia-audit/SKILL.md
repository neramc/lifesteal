---
name: folia-audit
description: Folia 스레드 안전성 감사. 스케줄러 소유권, 리전 간 접근, Player 참조 보관, 엔티티 소멸, DB 콜백, 종료 처리를 검토하고 심각도 순서의 한국어 보고서를 만든다. 파일은 수정하지 않는다.
argument-hint: "[검토할 경로, 생략하면 전체]"
disallowed-tools: Edit, Write, NotebookEdit
---

# Folia 감사

대상: $ARGUMENTS (비어 있으면 `src/main/java` 전체)

이 스킬은 **읽기 전용**이다. 문제를 찾아도 고치지 말고 보고한다.

## 절차

1. `.claude/rules/folia.md`와 `docs/FOLIA.md`를 읽는다.
2. 위험한 패턴을 찾는다.

   ```bash
   grep -rnE 'BukkitScheduler|BukkitRunnable|getScheduler\(\)\.(run|schedule)Task|\.join\(\)|\.get\(\)|\.teleport\(|Thread\.sleep' src/main/java
   grep -rnE '(private|protected|static).*\b(Player|Entity|World|Location|Chunk|Block)\b.*[;=]' src/main/java
   grep -rnE 'getScheduler\(\)|getRegionScheduler|getGlobalRegionScheduler|getAsyncScheduler' src/main/java
   ```

3. 각 이벤트 핸들러, 명령, `CompletableFuture` 콜백마다 어느 스레드에서 실행되는지 추적한다.
4. 아래 항목을 하나씩 판정한다.

| 항목 | 확인할 것 |
| --- | --- |
| EntityScheduler | 플레이어 변경이 모두 소유 스레드에서 일어나는가 |
| RegionScheduler | 위치 작업 전에 청크 로드 여부를 확인하고 강제 로드하지 않는가 |
| GlobalRegionScheduler | 전역 작업에만 쓰이는가 |
| 비동기 경계 | 불변 값만 넘어가는가 |
| 공유 상태 | 여러 리전이 동시에 접근하는 필드가 안전한가 |
| Player 보관 | 필드, 맵, 람다가 `Player`를 붙잡지 않는가 |
| 리전 간 접근 | 이벤트의 다른 엔티티에서 UUID와 이름만 읽는가 |
| 엔티티 소멸 | `null` 반환과 retired 콜백이 처리되는가 |
| 접속 종료 | 진행 중인 작업이 DB 대기 상태로 복구되는가 |
| DB 콜백 | DB 스레드에서 Bukkit 상태를 바꾸지 않는가 |
| 종료 | 비활성화 이후 스케줄링하지 않고 DB 큐를 비우는가 |

## 보고 형식

심각도 순(치명적 → 높음 → 보통 → 낮음)으로 정리한다. 항목마다 다음을 적는다.

- 위치: `파일:줄`
- 문제: 어떤 스레드가 무엇에 접근하는가
- 재현 조건: 실제로 문제가 되는 상황
- 권장 수정

추측은 "확인 필요"로 따로 묶는다. 문제가 없으면 확인한 범위와 함께 없다고 쓴다.
