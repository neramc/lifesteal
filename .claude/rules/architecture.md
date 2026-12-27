---
paths:
  - "src/main/java/**/*.java"
---

# 아키텍처 규칙

- 의존 방향: `platform`·`item`·`messaging`·`config` → `application` → `persistence` → `domain`. 역방향 의존은 금지다.
- `domain`, `application`, `persistence`에서는 `org.bukkit`, `io.papermc`, `net.kyori`를 import하지 않는다. `ArchitectureTest`가 검사한다.
- 게임 규칙 계산은 `domain`의 순수 함수에 둔다. 리스너와 명령어에는 입력 변환과 결과 표시만 둔다.
- 객체 생성과 종료 순서는 `bootstrap`에서만 관리한다. DI 프레임워크와 전역 싱글턴을 쓰지 않는다.
- 스레드 경계를 넘는 값은 불변 `record`다.
- 구현이 하나뿐인 인터페이스, 전달만 하는 클래스, 쓰이지 않는 확장 지점을 만들지 않는다.
- 되돌리기 어려운 결정은 `docs/decisions/`에 ADR로 남긴다.
