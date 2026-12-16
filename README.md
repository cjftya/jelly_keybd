# Jelly Keyboard

Jelly Keyboard는 폴더블과 태블릿에서 크기와 위치를 조절할 수 있는 천지인 기반 Android 시스템 키보드예요. Android 7.0(API 24) 이상을 지원해요.

[Jelly Keyboard 1.0.12 APK 다운로드](https://github.com/cjftya/jelly_keybd/releases/download/v1.0.12/JellyKeyboard-debug.apk)

## 설치 및 사용

1. APK를 설치하고 **Jelly Keyboard** 앱을 열어요.
2. **시스템에서 키보드 활성화**를 눌러 Jelly Keyboard를 켜요.
3. **사용할 키보드 선택**에서 Jelly Keyboard를 선택한 뒤 **입력 테스트**를 눌러요.
4. 키보드 윗변을 드래그하면 높이, 양쪽 변을 드래그하면 너비, 윗모서리를 드래그하면 둘 다 바뀌어요. 가운데 핸들은 키보드를 이동해요. **↺**는 현재 화면의 크기와 위치를 초기화해요.

천지인 한글, 영문 QWERTY, 숫자·전화번호·기호를 지원해요. 천지인 자음 키를 연속으로 누르면 자음이 순환해요. 조합 중에 스페이스를 누르면 글자만 확정되고, 다시 누르면 공백이 들어가요. 다음 글자를 같은 자음으로 시작할 때도 스페이스로 조합을 끊을 수 있어요. 테마, 글자 크기, 햅틱, 연속 삭제 및 연속 입력 시간은 설정에서 바꿀 수 있어요.

키보드 상단의 이모지 버튼을 누르면 이모지 목록을 열어요. 클립보드 버튼을 누르면 최근 복사한 텍스트와 이미지가 정사각형 카드로 표시돼요. 항목을 누르면 붙여넣어요. 카드를 길게 누르거나 상단의 핀 또는 휴지통 아이콘을 누르면 선택 모드가 열려요. 전체 버튼으로 모든 페이지의 항목을 한 번에 선택하거나 해제할 수 있어요. 선택 개수는 상단에 표시되고 삭제는 확인 후 실행돼요. 핀 아이콘으로 선택한 항목을 한꺼번에 고정할 수 있어요. 모두 고정된 상태에서 다시 누르면 고정이 풀려요. 이미지는 지원하는 입력란에서 붙여넣을 수 있어요. 클립보드 상단의 키보드 버튼을 누르면 자판으로 돌아와요.

## 화면과 개인정보

크기와 위치는 화면 크기와 방향별로 저장해요. 접힘 상태는 IME가 받는 화면 폭과 화면 구성으로 추정해요. 상하 이동은 화면 하단 기준 최대 112dp 범위이며, 작은 화면에서는 범위가 줄어들 수 있어요. 이동·크기 조절 중에도 Android의 기본 IME 인셋 정책을 사용하므로 키보드 아래에 투명한 여백이 생기면 입력 앱의 회피 영역에 포함될 수 있어요.

인터넷 권한 없이 입력을 기기 안에서 처리해요. 기기에 저장하는 데이터는 테마나 위치 같은 키보드 설정이에요. Jelly Keyboard가 읽은 클립보드 기록은 앱 전용 저장소에 최대 20개까지 저장해요. 이미지 한 개는 최대 10MB예요. 삼성 키보드 등 다른 키보드가 저장한 과거 목록은 가져올 수 없어요. 앱이 민감하다고 표시한 항목은 기록에서 제외하고, 비밀번호 입력란에서는 클립보드 메뉴를 숨겨요.

## 빌드와 검증

Veyra View의 Kotlin DSL, Version Catalog, Gradle 9.6.0, AGP 9.4.1, Kotlin Compose 플러그인 2.2.10, SDK 37 구성을 참고했어요. 빌드에는 JDK 21을 사용하고 앱 바이트코드 타깃은 Java 11이에요.

```sh
sdkmanager "platforms;android-37.0" "build-tools;37.0.0"
./gradlew :app:testDebugUnitTest :app:assembleDebug :app:assembleRelease
```

설치용 디버그 APK는 `app/build/outputs/apk/debug/app-debug.apk`에 생성돼요. 정식 서명 키가 없으면 Release APK는 미서명 상태예요. 디버그 APK의 서명이 서로 다른 빌드 사이에는 삭제 후 재설치가 필요할 수 있어요. GitHub Actions는 main 빌드를 검증한 뒤 새 앱 버전의 APK를 GitHub Releases에 게시해요.

실기기 검증 대상은 일반폰, Z Fold 접힘·펼침, 태블릿, 회전, 좌우·상하 분할 화면, 브라우저·메신저·비밀번호 입력, 시스템 뒤로가기, 입력 중 이동·크기 변경, 재실행 이후 설정 복원이에요.

## 오픈소스

AndroidX(Compose, DataStore, Activity, Core, CustomView)와 Kotlin 및 kotlinx.coroutines를 사용해요. Apache 2.0 라이선스 전문은 앱 설정과 [동봉 파일](app/src/main/assets/apache-2.0.txt)에서 확인할 수 있어요. Gradle Wrapper와 JUnit 4는 빌드 및 테스트에 사용해요.
