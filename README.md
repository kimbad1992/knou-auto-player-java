# KNOU Auto Player - JAVA

방송통신대학교(KNOU) 강의 영상 자동 재생기

<p align="center">
  <img src="docs/screenshot.png" width="544" alt="KNOU Auto Player 실행 화면">
</p>

같이 방통대 다니는 친구들이 파이썬 설치 없이 쓸 수 있도록
Aiden Lee님의 [knou-auto-player](https://github.com/leegeunhyeok/knou-auto-player)를 Java Swing으로 포팅했습니다.

## 주요 기능

- 선택한 과목의 아직 안 본 강의 영상을 차례로 재생
- 일일 수강 한도에 도달하면 다음 과목으로 넘기기
- 수강 과목 선택, 선택한 과목 기억
- 볼 영상과 남은 시간 표시
- 연습문제 자동 제출 (정답 여부와 상관없이 무작위로 선택)
- 자동 로그인 (비밀번호는 OS 자격 증명 저장소에 보관)
- 새 로그인 방식(아이디 탭 + 추가 인증) 지원
- Chrome 창 숨기기, 음소거
- 다른 일을 하는 동안 끝나면 운영체제 알림으로 알림
- 기록 복사·저장

## 설치

[Releases](../../releases)에서 OS에 맞는 파일을 내려받으세요.
Java 런타임이 포함되어 있어 JDK 설치 없이 실행됩니다. **Chrome은 설치되어 있어야 합니다.**

| OS | 파일 |
| --- | --- |
| Windows (x64) | `KNOUAuto-x.x.x.msi` |
| Windows 포터블 (설치 없음) | `KNOUAuto-x.x.x-windows-portable.zip` |
| macOS Apple Silicon (M1 이후) | `KNOUAuto-x.x.x-macos-arm64.dmg` |
| macOS Intel | `KNOUAuto-x.x.x-macos-x64.dmg` |

### Windows

`.msi`를 실행하면 설치됩니다. 설치 후 시작 메뉴나 바탕화면 바로가기로 실행하세요.

설치 없이 쓰려면 `-windows-portable.zip`을 원하는 곳에 압축 풀고 `KNOU Auto Player` 폴더의 `KNOU Auto Player.exe`를 실행하세요.

- 관리자 권한이 필요 없고, 폴더째 옮겨도 됩니다.
- 설정과 자동 로그인 정보는 앱 폴더가 아니라 사용자 계정에 저장됩니다. (설치판과 같은 설정을 함께 씀)

서명되지 않은 파일이라 처음 실행 시 Windows SmartScreen 경고가 뜹니다. `추가 정보 > 실행`을 누르면 됩니다.

### macOS

`.dmg`를 열어 앱을 `Applications`로 끌어다 놓으면 설치됩니다.

서명되지 않은 앱이라 처음 실행 시 "확인되지 않은 개발자" 경고로 열리지 않습니다.
`시스템 설정 > 개인정보 보호 및 보안`에서 `그래도 열기`를 누르거나, 터미널에서 아래 명령을 실행하세요.

```bash
xattr -dr com.apple.quarantine "/Applications/KNOU Auto Player.app"
```

## 사용법

1. `설정`에서 아이디와 비밀번호를 입력하고 `수강 시작`을 누릅니다.
2. 처음 로그인할 때 추가 인증 창이 뜨면 인증번호를 입력합니다. (아래 참고)
3. 강의 목록을 불러오면 `수강` 화면에서 들을 과목을 고르고 `수강 시작`을 누릅니다.
4. `수강` 화면에 볼 영상과 남은 시간이, 아래 막대에 지금 보는 영상이 표시됩니다. `중지`를 누르면 멈춥니다.
5. 끝나면 결과가 남고(창을 보고 있지 않으면 알림이 옵니다), 보지 못한 영상에는 까닭이 표시됩니다. `N개 다시 보기`를 누르면 그 과목만 다시 봅니다.

시간 순서로 남는 기록은 `수강` 화면의 `자세한 기록`에서 보고, 복사하거나 저장할 수 있습니다.

진행률은 영상 길이가 아니라 넘어가는 기준(영상 길이의 60%, 전에 보던 영상은 1분 더)까지를 셉니다. 한 강의에 플레이어가 여러 개면 플레이어마다 따로 셉니다.

`Chrome 창 숨기기`, `음소거`, `하루 한도에 도달하면 다음 과목 수강`은 처음부터 켜져 있습니다. 바꾸면 바로 저장되어 다음에 켤 때도 그대로이고, 수강 중에는 바꿀 수 없습니다. 켜 둔 방식은 처음 시작하기 전 아래 막대에, 시작한 뒤에는 기록 첫 줄에 표시됩니다.

| 옵션 | 설명 |
| --- | --- |
| Chrome 창 숨기기 | Chrome 창을 띄우지 않고 뒤에서 수강합니다. |
| 음소거 | 영상 소리를 끕니다. |
| 하루 한도에 도달하면 다음 과목 수강 | 일일 수강 한도에 도달하면 다음 과목으로 넘어갑니다. 끄면 그 자리에서 종료합니다. |
| 자동 로그인 | 로그인에 성공하면 정보를 저장하고, 다음 실행 시 바로 시작합니다. (아래 참고) |
| 지난번 과목으로 바로 시작 | 과목을 묻지 않고 기억된 과목으로 바로 시작합니다. |

### 로그인과 추가 인증

학교의 (구)아이디/비밀번호 로그인이 2026-12-22에 종료되어, `학생/직원 → 아이디` 탭으로 로그인합니다.

- 처음 로그인할 때 학교 사이트가 추가 인증을 요구하면 프로그램에 `추가 인증` 창이 뜹니다.
  - `이메일`: `인증번호 받기`를 누르고, 등록된 이메일로 온 번호를 입력합니다. (남은 시간은 입력란 안에 보입니다)
  - `통합인증 앱`: 방송대 통합인증 앱에 표시된 번호를 입력합니다.
- 인증할 때 사이트의 `이 브라우저에서 추가 인증 사용 안함`을 함께 체크하므로, 이후 6개월 동안은 추가 인증 없이 로그인됩니다. (면제 기간은 학교 사이트 정책을 따릅니다)
- 면제가 유지되도록 프로그램 전용 Chrome 정보(쿠키)를 아이디별로 아래 폴더에 남깁니다. 평소 쓰는 Chrome과는 별개입니다.
  - Windows: `%LOCALAPPDATA%\KNOU Auto Player\browser`
  - macOS: `~/Library/Application Support/KNOU Auto Player/browser`
- 추가 인증을 다시 받고 싶거나 로그인이 꼬였을 때는 프로그램을 끄고 위 폴더를 지우면 처음 상태로 돌아갑니다.
- 프로그램을 두 개 띄우는 등 전용 Chrome 정보를 쓸 수 없을 때는 임시 브라우저로 실행하며, 이때는 추가 인증을 다시 물을 수 있습니다.

### 자동 로그인

`자동 로그인`을 켜고 `수강 시작`을 누르면, 로그인에 성공했을 때 아이디/비밀번호를 저장하고 다음 실행 시 바로 시작합니다.

- 비밀번호는 OS 자격 증명 저장소에 저장됩니다. (Windows: 자격 증명 관리자, macOS: 키체인)
- 끄면 저장된 아이디/비밀번호가 바로 삭제됩니다. (수강 방식은 그대로 둡니다)
- 저장된 아이디/비밀번호를 학교 사이트가 거부하면 저장된 정보를 삭제하고 자동 로그인을 해제합니다. (직접 입력해서 실패한 경우, 추가 인증을 취소했거나 사이트 응답이 없었던 경우는 유지)
- macOS에서는 처음 실행할 때 키체인 접근 허용 창이 뜰 수 있습니다. `항상 허용`을 누르면 됩니다.

### 과목 선택 기억

- 과목을 고르고 `수강 시작`으로 확정한 과목은 기억해 두었다가 다음 실행 때 기본으로 선택됩니다.
- `지난번 과목으로 바로 시작`을 켜면 기억된 과목으로 바로 시작합니다. 기억된 과목이 없거나 현재 강의 목록과 맞지 않으면 다시 고르게 합니다.

## 소스 빌드

직접 빌드할 때만 [JDK 21](https://adoptium.net/temurin/releases/?version=21)이 필요합니다.

| 결과물 | 명령 | 출력 위치 |
| --- | --- | --- |
| fat jar | `./gradlew shadowJar` | `build/libs/` |
| Windows `.msi` | `gradlew packageWindows` | `build\jpackage\dist\` |
| Windows 포터블 `.zip` | `gradlew packageWindowsPortable` | `build\jpackage\portable\` |
| macOS `.dmg` | `./gradlew packageMac` | `build/jpackage/dist/` |

- jpackage는 크로스 빌드가 안 되므로 설치 파일은 각 OS에서 빌드합니다.
- Windows `.msi` 빌드에는 [WiX Toolset 3.x](https://github.com/wixtoolset/wix3/releases)가 필요합니다. 포터블 zip은 WiX 없이 빌드됩니다.
- GitHub Actions의 `Build Release` 워크플로를 수동 실행하면 Windows(x64) `.msi`·포터블 `.zip`, macOS(arm64/x64) `.dmg`가 Artifacts로 올라옵니다.
- `v*` 태그를 push하면 같은 파일이 `KNOUAuto-x.x.x*` 이름으로 draft 릴리즈에 첨부됩니다. 릴리즈 노트를 작성한 뒤 공개하면 됩니다.
- 이미 공개한 릴리즈에 빠진 파일만 추가하려면 워크플로를 수동 실행하면서 `release_tag`에 태그(예: `v1.0.7`)를 넣습니다. 이미 올라간 파일은 덮어쓰지 않습니다.

### 테스트

- `./gradlew test`: 로컬 모의 서버와 Chrome(창 숨김)으로 로그인·추가 인증 흐름을 확인합니다. 화면은 `build/ui-snapshots/`에 PNG로 남습니다.
- `./gradlew test -Dknou.mock.live=true`: 학교의 실제 로그인 화면(스크립트 포함)을 받아 와 같은 흐름을 확인합니다. 사이트 화면이 바뀌었는지 볼 때 씁니다. 실제 계정 정보는 쓰지 않습니다.

## 글꼴

UI 글꼴은 [Pretendard](https://github.com/orioncactus/pretendard) (SIL Open Font License)를 jar에 포함해 사용합니다. 라이선스는 `src/main/resources/fonts/LICENSE-Pretendard.txt`에 있습니다.

## 원본 프로젝트

- **원본 프로젝트:** [knou-auto-player](https://github.com/leegeunhyeok/knou-auto-player)
- **원작자:** [이근혁(Aiden Lee)](https://www.linkedin.com/in/dev-ghlee)
- **라이선스:** MIT License
