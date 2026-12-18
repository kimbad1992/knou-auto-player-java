# KNOU Auto Player - JAVA

![](https://i.imgur.com/fDiGa4j.png)

방통대 형성평가 자동 재생기

같이 방통대 다니는 친구들에게 파이썬 설치방법을 알려주기 귀찮아서  
Aiden Lee님의 [knou-auto-player](https://github.com/leegeunhyeok/knou-auto-player)을  
자바 Swing UI를 사용해 한번에 실행할 수 있도록 포팅 시도

Release에는 Java 런타임이 포함된 설치 파일(Windows `.msi`, macOS `.dmg`)을 올리므로 JDK 설치 없이 실행됩니다. (Chrome은 설치되어 있어야 함)

- 과목 당 일일 수강 한도 초과 시 다음 과목으로 넘기기
- 수강 과목 선택 추가
- 연습문제 풀이 추가 (정답 여부와 상관 없이 랜덤한 선택지를 찍도록 작동)
- 자동 로그인 추가 (아래 참고)
- 새 로그인 방식(아이디 탭 + 추가 인증) 지원 (아래 참고)
- 화면을 `기록`과 `설정`으로 나누고, 아래 판에 지금 재생 중인 강의와 진행률 표시
- `브라우저 창 숨기기`, `음소거`, `한도 도달 시 다음 과목으로`는 처음부터 켜져 있음 (설정에서 끌 수 있고, 시작할 때 기록 첫 줄에 표시)
- Windows / macOS 설치 파일 빌드 추가 (아래 참고)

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

`자동 로그인`을 켜고 `수강 시작`을 누르면, 로그인에 성공했을 때 아이디/비밀번호와 실행 옵션을 저장하고 다음 실행 시 바로 시작합니다.

- 비밀번호는 OS 자격 증명 저장소에 저장됩니다. (Windows: 자격 증명 관리자, macOS: 키체인)
- 끄면 저장된 정보가 바로 삭제됩니다.
- 저장된 아이디/비밀번호를 학교 사이트가 거부하면 저장된 정보를 삭제하고 자동 로그인을 해제합니다. (직접 입력해서 실패한 경우, 추가 인증을 취소했거나 사이트 응답이 없었던 경우는 유지)
- 과목 선택 창에서 `수강 시작`으로 확정한 과목은 기억해 두었다가 다음 실행 때 기본으로 선택됩니다.
- `이전 선택으로 바로 시작`을 켜면 기억된 과목으로 선택 창 없이 바로 시작합니다. (기억된 과목이 없거나 현재 강의 목록과 맞지 않으면 선택 창을 띄움)
- macOS에서는 처음 실행할 때 키체인 접근 허용 창이 뜰 수 있습니다. `항상 허용`을 누르면 됩니다.

### Windows

[Releases](../../releases)에서 `KNOU Auto Player-x.x.x.msi`를 내려받아 실행하면 설치됩니다. 설치 후 시작 메뉴와 바탕화면 바로가기로 실행하세요.

서명되지 않은 설치 파일이라 처음 실행 시 Windows SmartScreen 경고가 뜹니다. `추가 정보 > 실행`을 누르면 됩니다.

### macOS

[Releases](../../releases)에서 `.dmg`를 내려받아 앱을 `Applications`로 끌어다 놓으면 설치됩니다. (Apple Silicon은 arm64, Intel Mac은 x64)

서명되지 않은 앱이라 처음 실행 시 "확인되지 않은 개발자" 경고로 열리지 않습니다.
`시스템 설정 > 개인정보 보호 및 보안`에서 `그래도 열기`를 누르거나, 터미널에서 아래 명령을 실행하세요.

```bash
xattr -dr com.apple.quarantine "/Applications/KNOU Auto Player.app"
```

### 소스 빌드

직접 빌드할 때만 JDK 21이 필요합니다. 설치 파일로 실행하는 경우에는 필요 없습니다.

__GitHub Actions__
- `Build Release` 워크플로를 수동 실행하거나 `v*` 태그를 push하면 Windows(x64) `.msi`, macOS(arm64/x64) `.dmg`가 Artifacts로 올라옵니다.

__로컬 빌드__ (jpackage는 크로스 빌드가 안 되므로 각 OS에서 실행)
- Windows: [WiX Toolset 3.x](https://github.com/wixtoolset/wix3/releases) 설치 후 `gradlew packageWindows` → `build\jpackage\dist\`
- macOS: `./gradlew packageMac` → `build/jpackage/dist/`
- fat jar만 필요하면 `./gradlew shadowJar` → `build/libs/`

__테스트__
- `./gradlew test`: 로컬 모의 서버와 Chrome(창 숨김)으로 로그인·추가 인증 흐름을 확인합니다. 화면은 `build/ui-snapshots/`에 PNG로 남습니다.
- `./gradlew test -Dknou.mock.live=true`: 학교의 실제 로그인 화면(스크립트 포함)을 받아 와 같은 흐름을 확인합니다. 사이트 화면이 바뀌었는지 볼 때 씁니다. 실제 계정 정보는 쓰지 않습니다.

__JDK 21 설치__
- [JDK Download Page - Oracle](https://www.oracle.com/java/technologies/downloads/)
- 설치 후 환경변수 설정

__Windows Batch 파일로 환경 설정__
 ```bash  
# 아래 내용을 메모장으로 작성 후 .bat파일로 저장하여 실행
@echo off
setx JAVA_HOME "C:\YOUR\JAVA\PATH" /M
setx PATH "%PATH%;%JAVA_HOME%\bin" /M
pause  
```  

__직접 환경 변수 수정__
> Win + Pause 키 (고급 시스템 설정) -> 환경변수 이동
> 시스템 변수에 JAVA_HOME 추가
> ![](https://i.imgur.com/oknSW7r.png)


### 글꼴
- UI 글꼴은 [Pretendard](https://github.com/orioncactus/pretendard) (SIL Open Font License)를 jar에 포함해 사용합니다. 라이선스는 `src/main/resources/fonts/LICENSE-Pretendard.txt`.

### 원본 프로젝트
- **원본 프로젝트:** [knou-auto-player](https://github.com/leegeunhyeok/knou-auto-player)
- **원작자:** [이근혁(Aiden Lee)](https://www.linkedin.com/in/dev-ghlee)
- **라이선스:** MIT License
