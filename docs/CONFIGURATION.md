# 설정

`plugins/Lifesteal/config.yml`과 `messages_ko.yml`은 처음 시작할 때 만들어진다. 플러그인은 이미 있는 파일을 수정하지 않는다.

## 적용 방법

- 파일을 고치고 `/lifesteal reload`를 실행한다. **재시작** 표시가 있는 항목은 서버를 다시 시작해야 한다.
- 잘못된 값이 하나라도 있으면 전체를 적용하지 않는다. reload에서는 이전 설정을 유지하고, 서버 시작 때는 플러그인을 시작하지 않는다. 문제는 한 번에 모두 알려 준다.
- 빠진 항목은 기본값을 쓴다. 알 수 없는 항목은 콘솔에 경고하고 무시한다.

잘못된 설정에서 기본값으로 시작하지 않는 이유는 하트 때문이다. 예를 들어 최대 하트 40을 잘못 적어 기본값 20이 적용되면 접속하는 플레이어의 하트가 실제로 줄어든다.

## `config.yml`

| 항목 | 기본값 | 허용 값 | 설명 |
| --- | --- | --- | --- |
| `settings.language` | `ko_KR` | 언어 코드 | `ko_KR`은 `messages_ko.yml`을 사용한다 |
| `hearts.starting` | `10` | 최소~최대, 1 이상 | 처음 접속했을 때의 하트 |
| `hearts.minimum` | `0` | 0~최대 | 사망으로 내려갈 수 있는 최저값. 1 이상이면 탈락하지 않는다 |
| `hearts.maximum` | `20` | 1~512 | 최대 하트. 낮추면 넘는 하트가 사라진다 |
| `hearts.pvp-transfer` | `1` | 0~최대 | PvP로 옮겨 가는 하트 |
| `hearts.environmental-loss` | `1` | 0~최대 | 환경 사망으로 잃는 하트. 0이면 끈다 |
| `hearts.overflow-policy` | `DROP_HEART_ITEM` | `DROP_HEART_ITEM`, `DISCARD` | 킬러가 최대 하트일 때의 처리 |
| `anti-farm.enabled` | `true` | | 반복 처치 방지 |
| `anti-farm.pair-cooldown-seconds` | `600` | 0 이상 | 같은 쌍의 쿨다운 |
| `elimination.enabled` | `true` | | 끄면 하트가 1 밑으로 내려가지 않는다 |
| `elimination.gamemode` | `SPECTATOR` | `SPECTATOR`, `ADVENTURE` | 탈락한 플레이어의 게임 모드 |
| `revival.enabled` | `true` | | 신호기를 이용한 부활 |
| `revival.starting-hearts` | `5` | 1~최대 | 부활한 뒤의 하트 |
| `revival.spawn.use-world-spawn` | `true` | | 기본 월드의 스폰 사용 |
| `revival.spawn.world`, `x`, `y`, `z`, `yaw`, `pitch` | `world`, `0.5`, `64`, `0.5`, `0`, `0` | | 직접 지정한 부활 위치 |
| `combat.enabled` | `true` | | 전투 상태 |
| `combat.tag-seconds` | `15` | 1~3600 | 전투 상태 유지 시간 |
| `combat.logout-penalty` | `true` | | 전투 중 접속 종료 처벌 |
| `heart-item.enabled` | `true` | | 인출, 하트 사용, 제작 |
| `heart-item.material` | `HEART_OF_THE_SEA` | 아이템 재료 | |
| `heart-item.minimum-hearts-after-withdrawal` | `1` | 1~최대 | 인출한 뒤 남아야 하는 하트 |
| `heart-item.recipe` | [게임 규칙](GAMEPLAY.md#하트-아이템) | | **재시작** |
| `revive-beacon.enabled` | `true` | | 부활 신호기 |
| `revive-beacon.material` | `BEACON` | 아이템 재료 | |
| `revive-beacon.recipe` | [게임 규칙](GAMEPLAY.md#부활-신호기) | | **재시작** |
| `effects.actionbar`, `sounds`, `particles` | `true` | | 액션 바, 소리, 입자 |
| `effects.global-announcements` | `true` | | 탈락, 부활, 전투 중 접속 종료 공지 |
| `storage.type` | `sqlite` | `sqlite` | **재시작** |
| `storage.journal-mode` | `WAL` | `WAL`, `DELETE` | **재시작** |
| `storage.synchronous` | `FULL` | `FULL`, `NORMAL` | **재시작.** `NORMAL`은 정전 때 마지막 거래가 사라질 수 있다 |
| `storage.busy-timeout-millis` | `5000` | 0~60000 | **재시작.** 다른 프로그램이 파일을 잠갔을 때 기다리는 시간 |

`heart-item.enabled`를 끄면 이미 있는 하트 아이템도 쓸 수 없지만 사라지지는 않는다. 다시 켜면 그대로 쓸 수 있다.

### 조합법

```yaml
recipe:
  enabled: true
  shape:
    - "DGD"
    - "GNG"
    - "DGD"
  ingredients:
    D: DIAMOND_BLOCK
    G: GOLD_BLOCK
    N: NETHER_STAR
```

`shape`는 세 글자짜리 세 줄이다. 빈칸은 공백으로 적는다. 사용한 문자마다 `ingredients`에 재료를 적어야 한다.

## `messages_ko.yml`

[MiniMessage](https://docs.papermc.io/adventure/minimessage/) 형식이다. `<player>`처럼 문구에 이미 있는 자리표시자만 사용할 수 있고, 플레이어 이름에 들어 있는 태그는 해석하지 않는다. 빠진 문구는 기본값을 쓴다. 아이템의 이름과 설명도 이 파일에서 바꾼다. 이미 만들어진 아이템의 이름은 바뀌지 않는다.

다른 언어를 쓰려면 언어 코드의 앞부분으로 파일을 만들고 `settings.language`를 바꾼다. 예를 들어 `en_US`는 `messages_en.yml`을 읽는다. 파일이 없으면 한국어 기본 문구를 사용한다.
