# Lifesteal

[![CI](https://github.com/neramc/lifesteal/actions/workflows/ci.yml/badge.svg)](https://github.com/neramc/lifesteal/actions/workflows/ci.yml)

작은 Folia 서버를 위한 라이프스틸 플러그인이다. 플레이어를 처치하면 하트를 빼앗고, 하트를 모두 잃으면 탈락한다. 약 5~6명이 쓰는 서버에 맞춰 만들었고, 하트가 복제되거나 사라지지 않는 것을 가장 중요하게 다룬다.

## 기능

- PvP로 하트를 빼앗고, 환경 사망으로도 하트를 잃는다
- 하트를 아이템으로 바꿔 거래하거나 보관한다
- 하트가 0이 되면 관전 모드로 탈락하고, 부활 신호기로 되살아난다
- 전투 중에 접속을 끊으면 상대에게 죽은 것으로 처리한다
- 같은 상대를 반복해서 처치해 하트를 옮기지 못하게 한다
- 순위와 개인 기록을 보여 준다
- 인벤토리가 가득 차거나 서버가 갑자기 꺼져도 아이템을 보관해 두었다가 돌려준다

자세한 규칙은 [게임 규칙](docs/GAMEPLAY.md)에 있다.

## 요구 사항

| 항목 | 버전 |
| --- | --- |
| 서버 | Folia 26.3 |
| Java | 25 |

다른 플러그인은 필요 없다. 실제로 확인한 버전은 [호환성](docs/COMPATIBILITY.md)에 정리했다.

## 설치

1. [릴리스](https://github.com/neramc/lifesteal/releases)에서 `Lifesteal-<버전>.jar`을 받는다.
2. JAR을 서버의 `plugins` 폴더에 넣고 서버를 시작한다.
3. `plugins/Lifesteal/config.yml`을 고친 뒤 `/lifesteal reload`를 실행한다. ([설정](docs/CONFIGURATION.md))

리눅스 콘솔에서 한글이 `?`로 보이면 서버 시작 명령에 `-Dstdout.encoding=UTF-8 -Dstderr.encoding=UTF-8`을 추가한다. `logs/latest.log`는 영향을 받지 않는다.

## 기본 사용법

| 명령어 | 설명 |
| --- | --- |
| `/hearts [이름]` | 하트 확인 |
| `/withdraw <개수>` | 하트를 아이템으로 바꾸기 |
| `/lifesteal top` | 하트 순위 |
| `/lifesteal revive <이름>` | 부활 신호기로 되살리기 |
| `/lifesteal claim` | 보관된 아이템 받기 |
| `/lifesteal help` | 전체 명령어 |

관리자 명령어와 권한은 [명령어 표](docs/GAMEPLAY.md#명령어)에 있다.

## 직접 빌드

JDK 25가 필요하다.

```bash
./gradlew shadowJar
```

결과는 `build/libs/Lifesteal-<버전>.jar`에 생긴다. `main`의 최신 빌드는 [CI 실행 결과](https://github.com/neramc/lifesteal/actions/workflows/ci.yml)의 `Lifesteal` 아티팩트로도 받을 수 있다.

## 백업

하트는 `plugins/Lifesteal/lifesteal.db`에 저장된다. 월드와 함께 백업한다. 서버가 켜져 있을 때 복사하지 않는다. ([백업과 복구](docs/DATABASE.md#백업과-복구))

## 문서

- [아키텍처](docs/ARCHITECTURE.md), [Folia 스레드 규칙](docs/FOLIA.md), [데이터베이스](docs/DATABASE.md), [성능](docs/PERFORMANCE.md)
- [테스트](docs/TESTING.md), [호환성](docs/COMPATIBILITY.md), [설계 결정](docs/decisions)
- [기여 안내](CONTRIBUTING.md), [보안 정책](SECURITY.md), [변경 기록](CHANGELOG.md)

## 라이선스

[MIT](LICENSE)
