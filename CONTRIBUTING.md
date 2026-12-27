# 기여 안내

## 준비

JDK 25와 Python 3가 필요하다. Gradle은 저장소에 포함된 `./gradlew`를 사용한다.

```bash
scripts/check.sh
```

포맷, 훅 테스트, 컴파일, 단위 테스트, SQLite 통합 테스트, JAR 검사를 한 번에 실행한다.

## 저장소 관리자의 작업 방식

- `main` 브랜치에서만 작업한다. 기능 브랜치, worktree, 강제 푸시를 사용하지 않는다.
- 커밋하기 전에 `scripts/check.sh`를 통과시킨다.
- 커밋 메시지는 `feat:`, `fix:`, `docs:`, `test:`, `build:` 같은 접두사와 한국어 요약으로 쓴다. 본문에는 이유를 적는다.
- 사용자에게 영향을 주는 변경은 `CHANGELOG.md`에 추가한다.

## 외부 기여

이슈로 먼저 알려 주면 좋다. 포크에서 보낸 풀 리퀘스트에도 같은 CI가 실행된다.

Dependabot은 의존성 갱신을 제안할 때 스스로 브랜치와 풀 리퀘스트를 만든다. 검토한 뒤 `main`에 직접 같은 변경을 적용하거나 GitHub에서 병합한다.

## 코드 규칙

- 의존 방향과 계층은 [아키텍처](docs/ARCHITECTURE.md)를, 스레드 규칙은 [Folia 문서](docs/FOLIA.md)를 따른다.
- 포맷은 `./gradlew spotlessApply`로 맞춘다. 컴파일 경고는 오류로 처리한다.
- 하트를 바꾸는 코드에는 총량 보존, 경계값, 중복 요청 테스트를 추가한다.
- 결함은 실패하는 테스트를 먼저 작성하고 고친다.
- 의존성은 `gradle/libs.versions.toml`에 정확한 버전으로 적고 `./gradlew dependencies --write-locks`를 실행한다.
- 스키마는 새 마이그레이션 파일로만 바꾼다. 이미 배포한 파일은 수정하지 않는다.
- 문서와 플레이어 메시지는 한국어, 코드 식별자는 영어로 쓴다.

## 릴리스

1. `gradle.properties`의 `version`을 정하고 `CHANGELOG.md`에 `## [<버전>] - <날짜>` 항목을 쓴다. 이 내용이 릴리스 설명이 된다.
2. `/release-check`와 실제 서버 검증을 마치고 `main`에 푸시한다.
3. GitHub의 Actions 탭에서 [Release](https://github.com/neramc/lifesteal/actions/workflows/release.yml) 워크플로를 `main`에서 실행한다.

워크플로는 캐시 없이 전체 검증을 다시 실행하고, 통과하면 `v<버전>` 태그와 릴리스를 만들어 JAR과 SHA-256 체크섬을 올린다. 태그가 이미 있거나 변경 기록이 없으면 멈춘다. `릴리스 게시`를 끄면 게시하지 않고 빌드와 검증만 한다. 푸시만으로는 릴리스가 게시되지 않는다.

## Claude Code

저장소에 Claude Code 설정이 포함되어 있다. `CLAUDE.md`가 시작점이고, 세부 규칙은 `.claude/rules/`에서 작업하는 파일에 맞춰 로드된다.

| 종류 | 이름 | 용도 |
| --- | --- | --- |
| 스킬 | `/implement-feature` | 기능 추가와 변경 |
| 스킬 | `/database-migration` | 스키마 변경 |
| 스킬 | `/test-and-verify` | 테스트 실행과 보고 |
| 스킬 | `/folia-audit`, `/performance-audit` | 읽기 전용 감사 |
| 스킬 | `/release-check` | 릴리스 준비 점검. 직접 입력할 때만 실행 |
| 에이전트 | `folia-reviewer`, `performance-auditor`, `test-engineer` | 읽기 전용 검토 |

### 훅

훅은 `.claude/settings.json`에 등록되어 있고 스크립트는 `scripts/claude/`에 있다.

| 훅 | 실행 시점 | 동작 |
| --- | --- | --- |
| `git_guard.py` | Bash 명령 실행 전 | 브랜치와 worktree 생성·이동·삭제, 다른 브랜치 병합, rebase, 강제 푸시, `reset --hard`, `clean`, `stash`, 풀 리퀘스트와 릴리스 생성을 차단한다. 커밋, 일반 푸시, 태그 생성, 파일의 변경을 되돌리는 `restore`와 `checkout`은 사용자에게 승인을 요청한다. `main`이 아니면 커밋을 차단한다 |
| `check-diff.sh` | 파일을 쓰거나 고친 뒤 | 그 파일의 공백 오류와 충돌 표식을 찾아 Claude에게 알린다. 파일을 고치지 않는다 |

- 훅은 권한 확인을 대신 승인하지 않는다. `git_guard.py`는 차단하거나 사용자에게 묻기만 한다.
- 셸 문법을 완전히 해석하지는 못하는 보조 장치다. `permissions` 규칙과 함께 쓰며, GitHub의 브랜치 보호를 대신하지 않는다.
- 두 훅 모두 네트워크를 사용하지 않고 파일을 수정하지 않는다. 동작은 `python3 scripts/claude/test_hooks.py`로 검증한다.
