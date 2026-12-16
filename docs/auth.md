# 인증

인증 기능은 Google 로그인, 서비스 JWT 발급·재발급, 로그아웃을 담당합니다. 사용자 온보딩과 프로필은 [사용자 문서](user.md)에서 다룹니다.

## API 진입점

[AuthController](../src/main/kotlin/org/com/belog/auth/controller/AuthController.kt)는 `/api/v1/auth` 아래에서 Google 로그인(`POST /google`), 재발급(`POST /refresh`), 로그아웃(`POST /logout`)을 처리합니다. 로그인과 재발급 응답은 Access Token을 본문에 담고, Refresh Token은 HttpOnly 쿠키로 전달합니다.

## 핵심 동작

- [LoginTransactionService](../src/main/kotlin/org/com/belog/auth/service/LoginTransactionService.kt)는 검증된 Google 또는 Apple 사용자 정보로 계정을 찾거나 만들고 Belog 토큰을 발급합니다. 사용자 저장과 Refresh Token 저장은 같은 트랜잭션에서 처리합니다.
- [RefreshTokenService](../src/main/kotlin/org/com/belog/auth/service/RefreshTokenService.kt)는 사용자별 Refresh Token 해시와 만료 시각을 저장합니다. 재발급 시 저장된 해시, 만료 시각, 계정 활성 상태를 확인하고, 행을 잠근 상태에서 토큰을 교체합니다.
- 쿠키를 사용하는 재발급과 로그아웃은 [RefreshTokenOriginInterceptor](../src/main/kotlin/org/com/belog/auth/config/RefreshTokenOriginInterceptor.kt)에서 요청 `Origin`을 확인합니다.
- 로그아웃은 저장된 토큰과 쿠키가 일치할 때 저장된 토큰을 삭제합니다. 정상 응답은 `204 No Content`이며 만료 쿠키를 내려보냅니다. [SecurityConfig](../src/main/kotlin/org/com/belog/auth/config/SecurityConfig.kt)는 로그아웃 경로에서 Access Token 헤더 해석을 생략합니다.

## Google 인증 서버 설정

- `GOOGLE_CLIENT_ID`와 `GOOGLE_CLIENT_SECRET`에 Google OAuth 클라이언트 정보를 설정합니다. `GOOGLE_REDIRECT_URIS`에는 등록된 콜백 URL을 쉼표로 구분해 지정합니다.
- [AuthService](../src/main/kotlin/org/com/belog/auth/service/AuthService.kt)는 요청의 리디렉션 URI가 허용 목록에 있는지 확인한 뒤 Google 인가 코드를 ID Token으로 교환합니다. [GoogleIdTokenVerifier](../src/main/kotlin/org/com/belog/auth/infrastructure/GoogleIdTokenVerifier.kt)는 Google 공개키로 서명을 확인하고 발급자, 대상, 만료 시각, 사용자 식별자, 이메일과 인증 여부를 검증합니다.

## Apple 인증 서버 설정

- `APPLE_AUTH_ENABLED=true`로 인증 컴포넌트를 활성화합니다. `APPLE_IOS_CLIENT_ID`에는 Bundle ID, `APPLE_WEB_CLIENT_ID`에는 같은 Primary App ID에 연결한 웹 Services ID, `APPLE_WEB_REDIRECT_URI`에는 등록된 HTTPS 콜백 URL을 설정합니다.
- `APPLE_TEAM_ID`, `APPLE_KEY_ID`, `APPLE_PRIVATE_KEY_BASE64`를 환경에서 주입합니다. 개인 키 값에는 `.p8` 파일의 PEM 시작·끝 줄과 줄바꿈을 제외한 Base64 본문을 넣습니다. 서버는 플랫폼의 client ID를 대상으로 유효기간 5분의 client secret을 서명합니다.
- [AppleAuthenticationService](../src/main/kotlin/org/com/belog/auth/service/AppleAuthenticationService.kt)는 플랫폼과 nonce를 5분짜리 MySQL 로그인 시도에 저장하고 인가 코드 교환 전에 한 번만 소비합니다. 실패한 시도는 새로 시작합니다. [AppleTokenClient](../src/main/kotlin/org/com/belog/auth/infrastructure/AppleTokenClient.kt)는 Apple 공개키로 서명을 확인하고 발급자, 플랫폼별 대상, 만료 시각, 사용자 식별자, nonce를 검증합니다.
- Apple 인가 코드는 계정 및 토큰 저장 트랜잭션 밖에서 교환합니다. 검증에 성공하면 Apple 사용자 식별자로 계정을 조회합니다. 기존 계정은 이메일 없이도 로그인할 수 있고 신규 가입에는 확인된 이메일이 필요합니다.

## 검증 경로

- [AuthControllerTest](../src/test/kotlin/org/com/belog/auth/controller/AuthControllerTest.kt)에서 로그인·재발급 응답과 쿠키를 검증합니다.
- [RefreshTokenServiceTest](../src/test/kotlin/org/com/belog/auth/service/RefreshTokenServiceTest.kt)에서 만료·불일치·탈퇴 계정의 재발급 거절과 토큰 교체를 검증합니다.
- [LoginTransactionServiceConcurrencyTest](../src/test/kotlin/org/com/belog/auth/service/LoginTransactionServiceConcurrencyTest.kt)에서 동시 로그인 후 저장된 토큰이 하나인지, 토큰 저장 실패 시 신규 계정도 롤백되는지 검증합니다.
- [AppleTokenClientTest](../src/test/kotlin/org/com/belog/auth/infrastructure/AppleTokenClientTest.kt)에서 iOS·웹 코드 교환과 실패를, [AppleLoginAttemptStoreTest](../src/test/kotlin/org/com/belog/auth/repository/AppleLoginAttemptStoreTest.kt)에서 로그인 시도의 만료와 일회성 소비를 검증합니다.
- [AppleAuthenticationServiceTest](../src/test/kotlin/org/com/belog/auth/service/AppleAuthenticationServiceTest.kt)에서 검증 성공 시 로그인 처리와 검증 실패 시 계정 처리 차단을 확인합니다. `LoginTransactionServiceConcurrencyTest`에서 Apple 계정 생성, 이메일 없는 재로그인, 신규 가입 거절을 확인합니다.
