# 캐릭터 작업 가이드 (윤지현)

캐릭터 관련 부분은 **코드를 거의 건드리지 않고** 아래 파일만 바꾸면 앱 전체에 반영되도록 만들어 두었다.
현재 들어 있는 이미지와 대사는 모두 **임시**다.

## 1. 이미지 — `app/src/main/res/drawable/`
| 파일 | 쓰이는 곳 |
|---|---|
| `character_angel.xml` | **천사** 모드: 최근 5회 중 위반 0~1회 |
| `character_suspicious.xml` | **의심** 모드: 최근 5회 중 위반 2회 |
| `character_nagging.xml` | **잔소리** 모드: 최근 5회 중 위반 3회 |
| `character_devil.xml` | **악마** 모드: 최근 5회 중 위반 4~5회, 또는 이용 정지 중 |
| `bg_speech_bubble.xml` | 말풍선 배경 |
| `ic_notification.xml` | 상단 알림 아이콘 (흰색 단색 아이콘이어야 함) |

- **교체 방법:** 같은 이름의 PNG나 WebP 파일을 `drawable/` 폴더에 넣고, 기존 `.xml` 파일은 지운다. 예: `character_angel.png`
  - 이름이 같으면 코드는 수정하지 않아도 된다. (영문 소문자, 숫자, `_`만 사용)
- 모드는 앱 어디서나(좌석 현황, 태그 결과, 랭킹) 그 사용자의 모드로 나온다. 화면마다 바뀌지 않는다.
- **캐릭터를 더 넣고 싶을 때:** 모드 단계를 늘리려면 `CharacterMood.java`에 항목을 추가해야 한다. 정회수에게 요청할 것.

## 2. 대사 — `app/src/main/res/values/character.xml`
- **앱의 모든 캐릭터 대사는 이 파일 하나에 있다.**
- `string-array`에 `<item>`을 여러 개 넣으면 그중 하나가 **무작위로** 나온다.
- `%1$s`, `%2$s`, `%3$s`는 앱이 값을 채워 넣는 빈칸이다. 항목마다 어떤 값이 들어가는지는 파일 안 주석에 적혀 있고, 안 써도 되고 순서를 바꿔 써도 된다.
- 작은따옴표는 `\'`, 줄바꿈은 `\n`으로 쓴다.

| 구역 | 상황 |
|---|---|
| `char_idle_no_seat_*`, `char_idle_using_*` | 좌석 현황 화면 평상시 대사. **모드별로 따로** (없음=천사, `_suspicious`, `_nagging`, `_devil`) |
| `char_idle_out`, `_away`, `_overtime`, `_suspended` | 좌석 현황 화면: 외출 / 무단 자리 비움 / 시간 초과 / 정지 중 (모드와 상관없이 같은 대사) |
| `char_checkin` 등 | NFC 태그 결과 화면 (체크인, 외출, 복귀, 퇴실, 정지 중 거부, 남의 자리 등) |
| `char_rank_*` | 엉덩이 랭킹 화면 (이번 달 3위 안 / 그 외 / 기록 없음) |
| `char_morning` | 이용 정지 기간에 매일 아침 8시 푸시 알림 |
| `alert_out_*` | 외출 중 알림 (회유형): 태그 직후, 1시간 30분, 1시간 50분 |
| `alert_away_*` | 무단 자리 비움 알림 (경고형): 감지 즉시, 30분, 1시간, 1시간 30분, 1시간 50분 최종 |
| `alert_time_soon`, `alert_overtime_*` | 사용 시간 알림: 종료 10분 전, 종료, 10분 초과, 20분 초과 최종 (v0.5) |
| `char_choose_hours`, `char_extend`, `char_idle_overtime` 등 | 사용 시간 선택, 연장, 시간 초과 (v0.5) |
| `alert_returned_format` | 자동 반납 알림 |

## 3. 캐릭터 모드 규칙 — `app/src/main/java/com/libraryseat/app/character/CharacterMood.java`
- 최근 5회 이용 중 **위반으로 끝난 횟수**: 0~1회 천사 / 2회 의심 / 3회 잔소리 / 4~5회 악마
- **이용 정지 중이면 무조건 악마**
- 무단 자리 비움·시간 초과 중에는 모드(이미지)는 그대로 두고 **화난 대사**만 나온다.
- 기준을 바꾸고 싶으면 `of()` 메서드만 고치면 된다.

## 4. 그 밖의 캐릭터 자리
- `activity_login.xml`: 로그인 화면 로고/캐릭터 자리 (`TODO(지현)` 주석)
- 앱 아이콘: `res/mipmap-*` (현재 안드로이드 기본 아이콘). Android Studio의 **File → New → Image Asset**으로 교체
- `view_character.xml`: 캐릭터 영역 배치. 크기나 모양은 바꿔도 되지만, `ivCharacter`와 `tvLine` id는 유지할 것.

## 5. 확인 방법
- Android Studio에서 `character.xml`을 고친 뒤 앱을 다시 실행한다.
- 알림 문구는 `AppConfig.java`의 `DEMO_MODE = true`로 하면 1분 안에 모든 단계를 볼 수 있다. 확인한 뒤에는 꼭 `false`로 되돌릴 것.
