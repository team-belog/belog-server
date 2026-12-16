# 사용자

사용자 기능은 온보딩, 내 프로필과 정산 계좌, 내 티켓 달력, 회원 탈퇴를 담당합니다. Google 계정으로 로그인하고 토큰을 받는 흐름은 [인증 문서](auth.md)에서 다룹니다.

## API 진입점

[UserController](../src/main/kotlin/org/com/belog/user/controller/UserController.kt)는 `/api/v1/users` 아래에서 온보딩, 프로필, 계좌, 닉네임 중복 확인, 내 티켓 달력과 탈퇴 요청을 처리합니다. [BankController](../src/main/kotlin/org/com/belog/user/controller/BankController.kt)는 `GET /api/v1/banks`로 은행 목록을 제공합니다.

## 핵심 동작

- [UserService](../src/main/kotlin/org/com/belog/user/service/UserService.kt)는 소셜 제공자와 제공자 사용자 식별자로 활성 계정을 조회합니다. 활성 계정은 이메일 없이 다시 로그인할 수 있으며, 신규 계정을 만들 때는 이메일이 필요합니다. Apple 비공개 릴레이 이메일도 가입에 사용할 수 있습니다.
- [UserService](../src/main/kotlin/org/com/belog/user/service/UserService.kt)는 온보딩 완료 시 이름, 닉네임, 정산 계좌를 저장합니다. 이미 온보딩을 완료한 계정의 재요청과 활성 계정에서 사용 중인 닉네임은 거절합니다.
- 업로드한 프로필 이미지를 적용할 때는 스토리지의 객체를 확인한 뒤 사용자 정보를 갱신합니다. 프로필 조회에서는 이미지 출처에 따라 업로드 이미지의 조회 URL 또는 소셜 프로필 URL을 반환합니다.
- [UserWithdrawalService](../src/main/kotlin/org/com/belog/user/service/UserWithdrawalService.kt)는 사용자 행을 잠그고 미정산 여부를 확인합니다. 탈퇴가 가능하면 [그룹](group.md)과 [모임](meeting.md)의 방장 위임 또는 삭제를 처리하고, 사용자와 그룹 멤버십을 소프트 삭제하며 Refresh Token을 폐기합니다.

## 검증 경로

- [UserControllerTest](../src/test/kotlin/org/com/belog/user/controller/UserControllerTest.kt)에서 온보딩·프로필·계좌 API의 입력과 응답을 확인합니다.
- [UserServiceTest](../src/test/kotlin/org/com/belog/user/service/UserServiceTest.kt)와 [UserProfileImageTest](../src/test/kotlin/org/com/belog/user/service/UserProfileImageTest.kt)에서 온보딩과 닉네임, 프로필 이미지 처리를 확인합니다.
- `UserServiceTest`에서 소셜 제공자별 계정 구분을 확인합니다. [LoginTransactionServiceConcurrencyTest](../src/test/kotlin/org/com/belog/auth/service/LoginTransactionServiceConcurrencyTest.kt)에서 Apple 계정 생성, 이메일 없는 재로그인과 신규 가입 거절을 확인합니다.
- [UserWithdrawalServiceTest](../src/test/kotlin/org/com/belog/user/service/UserWithdrawalServiceTest.kt)에서 방장 위임, 미정산 시 변경 차단, 탈퇴와 결제 등록의 동시 실행을 검증합니다.
