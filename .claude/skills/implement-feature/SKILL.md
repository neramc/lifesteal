---
name: implement-feature
description: Lifesteal 플러그인에 기능을 추가하거나 기존 동작을 바꿀 때 사용한다. 요구 사항 확인, 영향 범위 파악, 최소 설계, 구현, 회귀 테스트, Folia 검토, 문서 갱신까지의 절차를 따른다.
argument-hint: "[기능 설명]"
---

# 기능 구현

요청: $ARGUMENTS

1. **상태 확인**: `git status --short --branch`로 `main`인지, 기존 변경이 있는지 확인한다. `main`이 아니면 멈추고 알린다.
2. **요구 사항 정리**: `docs/GAMEPLAY.md`와 비교해 새 규칙인지, 기존 규칙의 변경인지 구분한다. 결과가 크게 달라지는 모호함이 있을 때만 질문한다.
3. **영향 범위 파악**: `domain`, `application`, `persistence`, `platform`, `config`, `messages_ko.yml` 중 무엇이 바뀌는지 찾는다. 스키마가 바뀌면 `/database-migration` 절차를 따른다.
4. **설계**: 가장 작은 올바른 변경을 고른다. 다음 질문에 답할 수 있어야 한다.
   - 하트 총량이 보존되는가? 어디서 생기고 어디서 사라지는가?
   - 같은 요청이 두 번 오면 어떻게 되는가?
   - DB 커밋 직후 서버가 종료되면 어떻게 복구되는가?
   - 처리 중에 플레이어가 나가거나 다른 리전으로 이동하면 어떻게 되는가?
5. **구현**: 규칙은 `domain`, 트랜잭션은 `application`, 서버 연동은 `platform`에 둔다. 새 문구는 `messages_ko.yml`, 새 수치는 `config.yml`에 둔다.
6. **테스트**: 정상, 경계, 중복, 동시, 실패 롤백을 다루는 회귀 테스트를 추가한다.
7. **Folia 검토**: 바뀐 코드의 스레드 소유권과 엔티티 소멸 처리를 `.claude/rules/folia.md`로 점검한다. 리스너나 스케줄링을 크게 바꿨다면 `folia-reviewer` 에이전트를 사용한다.
8. **문서**: 관련 `docs/`와 `CHANGELOG.md`를 갱신한다.
9. **검증**: `scripts/check.sh`를 실행한다. 실패하면 원인을 고친다.

보고에는 바뀐 동작, 실행한 검증과 결과, 실제 서버에서 확인하지 못한 항목을 구분해서 적는다.
