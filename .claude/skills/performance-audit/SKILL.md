---
name: performance-audit
description: 런타임 성능 감사. 폴링, 반복 작업, 이벤트 비용, SQL 패턴, 메모리 보관, 캐시, 락, 큐, 의존성을 검토하고 측정된 병목과 추측을 구분해 한국어로 보고한다. 파일은 수정하지 않는다.
argument-hint: "[검토할 경로 또는 JFR 파일]"
disallowed-tools: Edit, Write, NotebookEdit
---

# 성능 감사

대상: $ARGUMENTS

대상 서버는 5~6명 규모다. 이 규모에서 의미 있는 비용인지를 기준으로 판단한다.

## 절차

1. `docs/PERFORMANCE.md`의 설계 결정과 측정 기록을 읽는다.
2. 측정 자료가 있으면 먼저 사용한다. JFR 기록은 다음과 같이 요약한다.

   ```bash
   jfr summary recording.jfr
   jfr print --events jdk.ExecutionSample,jdk.ObjectAllocationSample --stack-depth 12 recording.jfr | grep -B2 -A12 'dev.lifesteal'
   ```

3. 코드에서 다음을 확인한다.
   - 매 틱 작업, `runAtFixedRate`, 주기적 DB 조회
   - 자주 발생하는 이벤트(피해, 상호작용, 엔티티 추가)의 조기 반환
   - 반복문 안의 SQL, 인덱스를 쓰지 않는 조회(`EXPLAIN QUERY PLAN`으로 확인)
   - 크기 제한이 없는 캐시와 큐, 퇴장 후에도 남는 세션
   - 락 경합, 불필요한 스케줄링, 반복되는 메시지와 레시피 파싱
   - 사용하지 않는 의존성
4. 발견한 항목을 반드시 세 가지로 나눈다.
   - **측정된 병목**: 프로파일이나 벤치마크 수치가 있다. 측정 조건을 함께 적는다.
   - **잠재적 비효율**: 코드에서 확인되지만 영향은 측정하지 않았다.
   - **추측**: 근거가 부족하다. 어떤 측정이 필요한지 적는다.

측정하지 않은 TPS, MSPT, CPU, 메모리 수치를 쓰지 않는다. 추측만으로 동작하는 코드를 다시 쓰자고 권하지 않는다.
