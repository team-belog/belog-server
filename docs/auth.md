# 인증

인증 기능은 Google·Apple 로그인, 서비스 JWT 발급·재발급, 로그아웃을 담당합니다. 사용자 온보딩과 프로필은 [사용자 문서](user.md)에서 다룹니다.

## 핵심 동작

### Google 로그인

#### API

[AuthController](../src/main/kotlin/org/com/belog/auth/controller/AuthController.kt)의 `POST /api/v1/auth/google`에 `authorizationCode`와 `redirectUri`를 JSON으로 보냅니다. `redirectUri`는 인가 코드 요청에 사용한 콜백 URL입니다.

성공 시 `200 OK`의 `data`에 `accessToken`, `expiresIn`(초), `onboardingRequired`, `socialProfileImageUrl`이 들어가고, `Set-Cookie`에 HttpOnly `refresh_token`이 들어갑니다. 검증을 통과한 Google 프로필 이미지 URL이 없으면 `socialProfileImageUrl`은 `null`입니다.

허용되지 않은 리디렉션 URI에는 `400 AUTH-E004`, 유효하지 않은 인가 코드나 ID Token에는 각각 `401 AUTH-E002`, `401 AUTH-E001`을 반환합니다. Google 인증 서버와 통신할 수 없으면 `502 AUTH-E003`을 반환합니다.

#### 서버 설정 및 검증

- `GOOGLE_CLIENT_ID`와 `GOOGLE_CLIENT_SECRET`에 Google OAuth 클라이언트 정보를 설정합니다. `GOOGLE_REDIRECT_URIS`에는 등록된 콜백 URL을 쉼표로 구분해 지정합니다.
- [GoogleAuthorizationCodeClient](../src/main/kotlin/org/com/belog/auth/infrastructure/GoogleAuthorizationCodeClient.kt)는 리디렉션 URI가 허용 목록에 있는지 확인하고 인가 코드를 ID Token으로 교환합니다. [GoogleIdTokenVerifier](../src/main/kotlin/org/com/belog/auth/infrastructure/GoogleIdTokenVerifier.kt)는 Google 공개키로 서명을 확인하고 발급자, 대상, 만료 시각, 사용자 식별자와 확인된 이메일을 검증합니다.
- [GoogleAuthenticationService](../src/main/kotlin/org/com/belog/auth/service/GoogleAuthenticationService.kt)는 검증된 Google 사용자 정보를 로그인 트랜잭션에 전달합니다. 계정은 Google 사용자 식별자(`sub`)로 조회합니다.

### Apple 로그인

#### iOS 네이티브 API

[AppleIosAuthController](../src/main/kotlin/org/com/belog/auth/controller/AppleIosAuthController.kt)는 `APPLE_AUTH_ENABLED=true`일 때 다음 두 API를 제공합니다.

1. `POST /api/v1/auth/apple/ios/start`는 요청 본문 없이 호출합니다. `201 Created`의 `data`에서 받은 `attemptId`를 보관하고, `nonce`를 iOS의 `ASAuthorizationAppleIDRequest.nonce`에 전달합니다.
2. `POST /api/v1/auth/apple/ios`에 `attemptId`와 `authorizationCode`를 JSON으로 보냅니다. 인가 코드는 `ASAuthorizationAppleIDCredential.authorizationCode`를 UTF-8 문자열로 변환한 값입니다. 성공 시 `200 OK`의 `data`에 `accessToken`, `expiresIn`(초), `onboardingRequired`가 들어가고, `Set-Cookie`에 HttpOnly `refresh_token`이 들어갑니다.

로그인 시도는 5분 동안 유효합니다. 만료되거나 사용된 뒤에는 시작 API를 다시 호출합니다. 신규 가입 시 이메일이 없으면 `400 USER-E014`, 로그인 시도·인가 코드·ID Token이 유효하지 않으면 각각 `401 AUTH-E007`, `401 AUTH-E008`, `401 AUTH-E009`를 반환합니다. Apple 인증 서버의 통신 또는 응답 오류에는 `502 AUTH-E010`을 반환합니다.

iOS 앱은 로그인 응답의 `refresh_token` 쿠키를 URLSession의 쿠키 저장소에 보관하고 재발급과 로그아웃 요청에 사용합니다. 두 요청에는 서버의 CORS 허용 목록에 등록된 `Origin` 헤더를 명시합니다. 예를 들어 `https://belog.co.kr`이 허용되어 있으면 `URLRequest.setValue("https://belog.co.kr", forHTTPHeaderField: "Origin")`을 사용합니다. Access Token이 만료되면 Authorization 헤더 없이 `POST /api/v1/auth/refresh`를 호출하고 응답의 새 Access Token 및 회전된 Refresh Token 쿠키를 사용합니다.

Apple 로그인 시작과 완료 POST는 기존 Authorization 헤더의 유효기간에 관계없이 Apple 인증 요청으로 처리됩니다.

#### 웹 API

1. FE는 [AppleWebAuthController](../src/main/kotlin/org/com/belog/auth/controller/AppleWebAuthController.kt)의 `POST /api/v1/auth/apple/web/start`를 HTML 폼으로 탐색합니다. 서버는 해당 브라우저에 5분짜리 로그인 시도 쿠키를 설정하고, `state`와 `nonce`를 포함해 Apple 인증 페이지로 `303 See Other`를 반환합니다.
2. Apple은 `POST /api/v1/auth/apple/web/callback`에 `state`와 `code` 또는 `error`를 `application/x-www-form-urlencoded`로 보냅니다. 서버는 인가 코드를 교환하기 전에 브라우저 쿠키와 `state`를 비교하고 로그인 시도를 한 번만 소비합니다.
3. 서버는 프런트엔드 결과 페이지로 `303 See Other`를 반환합니다. 결과 URL에는 `appleLogin=success`, `cancelled`, `failed` 중 하나가 들어갑니다. 만료·재사용·불일치 및 인증 처리 실패에는 `failed`를 반환합니다. FE는 성공 시 발급된 HttpOnly `refresh_token` 쿠키를 포함해 `POST /api/v1/auth/refresh`를 호출하고 응답 본문에서 Access Token과 온보딩 여부를 읽습니다.

웹 시작·콜백은 같은 HTTPS API 호스트에서 제공해야 합니다. 로그인 시도 쿠키에는 Apple의 교차 사이트 폼 제출에서 사용할 수 있도록 `SameSite=None`과 `Secure`가 적용됩니다. 로그인 시도는 DB에서 소비하고 브라우저 쿠키는 5분의 유효기간으로 만료시킵니다. 콜백 처리 중 다른 탭에서 시작한 새 로그인 시도의 쿠키를 보존하기 위해 콜백 응답에서는 로그인 시도 쿠키를 삭제하지 않습니다.

FE와 API의 출처가 다르면 서버의 CORS 허용 목록에 FE 출처를 포함하고, 재발급 요청에서 `credentials: "include"`를 지정합니다.

- `https://belog.co.kr`과 `https://api.belog.co.kr`처럼 같은 사이트의 다른 출처에서는 `SameSite=Lax` 쿠키로 재발급할 수 있습니다.
- 서로 다른 사이트에서 FE와 API를 제공하면 Refresh Token 쿠키에 `SameSite=None`과 `Secure`가 필요합니다. 브라우저의 교차 사이트 쿠키 정책에 따라 전송이 제한될 수도 있습니다. 교차 사이트 구성에서는 실효 설정인 `auth.jwt.refresh-cookie-same-site=None`, `auth.jwt.refresh-cookie-secure=true`를 확인합니다. 개발 프로필은 `None`과 `true`, 운영 프로필은 `Lax`와 `true`를 명시하므로 운영 환경에서 교차 사이트 구성을 사용하려면 운영 프로필의 재정의까지 변경해야 합니다.

#### 서버 설정 및 검증

- `APPLE_AUTH_ENABLED=true`로 인증 컴포넌트를 활성화합니다. `APPLE_IOS_CLIENT_ID`에는 Bundle ID, `APPLE_WEB_CLIENT_ID`에는 같은 Primary App ID에 연결한 웹 Services ID, `APPLE_WEB_REDIRECT_URI`에는 Apple에 등록한 백엔드 HTTPS 콜백 URL을 설정합니다. `APPLE_WEB_RESULT_REDIRECT_URI`에는 콜백 처리 후 브라우저가 이동할 프런트엔드 HTTPS URL을 설정합니다.
- `APPLE_TEAM_ID`, `APPLE_KEY_ID`, `APPLE_PRIVATE_KEY_BASE64`를 환경에서 주입합니다. 개인 키 값에는 `.p8` 파일의 PEM 시작·끝 줄과 줄바꿈을 제외한 Base64 본문을 넣습니다. 서버는 플랫폼의 client ID를 대상으로 유효기간 5분의 client secret을 서명합니다.
- [AppleAuthenticationService](../src/main/kotlin/org/com/belog/auth/service/AppleAuthenticationService.kt)는 플랫폼과 nonce를 5분짜리 MySQL 로그인 시도에 저장하고 인가 코드 교환 전에 한 번만 소비합니다. 실패한 시도는 새로 시작합니다. [AppleTokenClient](../src/main/kotlin/org/com/belog/auth/infrastructure/AppleTokenClient.kt)는 Apple 공개키로 서명을 확인하고 발급자, 플랫폼별 대상, 만료 시각, 사용자 식별자, nonce를 검증합니다.
- 검증에 성공하면 Apple 사용자 식별자(`sub`)로 계정을 조회합니다. 기존 계정은 이메일 없이도 로그인할 수 있고 신규 가입에는 확인된 이메일이 필요합니다.

#### 배포 및 롤백

1. Apple 로그인을 최초 배포할 때 `APPLE_AUTH_ENABLED=false`로 배포하고 Google 로그인과 토큰 재발급을 확인합니다. 이 버전은 `SocialProvider.APPLE` 값을 읽을 수 있으며 V32 마이그레이션을 포함합니다.
2. Apple 로그인 활성화 전에 이 버전의 배포 가능한 이미지 digest를 복구 대상으로 확보합니다. Apple 설정을 적용하고 `APPLE_AUTH_ENABLED=true`로 배포한 뒤 실제 계정으로 로그인과 재발급을 검증합니다.
3. Apple 계정이 생성된 뒤 장애가 발생하면 Apple 인증을 비활성화하거나 `APPLE` 값을 읽을 수 있는 복구 이미지로 되돌립니다. Apple 계정 데이터는 보존합니다. 이전 Google 전용 서버에는 `APPLE` enum 값이 없어 기존 Apple 계정 조회와 인증에서 오류가 발생할 수 있습니다.

### 공통 토큰 발급·재발급 및 로그아웃

- 제공자의 인가 코드를 교환하고 검증한 뒤 [LoginTransactionService](../src/main/kotlin/org/com/belog/auth/service/LoginTransactionService.kt)가 계정 조회·생성과 Belog 토큰 발급을 처리합니다. 사용자 저장과 Refresh Token 저장은 같은 트랜잭션에서 처리합니다.
- [AuthService](../src/main/kotlin/org/com/belog/auth/service/AuthService.kt)는 토큰 재발급과 로그아웃을 처리합니다. 클라이언트는 `POST /api/v1/auth/refresh`와 `POST /api/v1/auth/logout`을 호출할 때 `refresh_token` 쿠키와 서버에 등록된 `Origin`을 함께 전송합니다. [RefreshTokenOriginInterceptor](../src/main/kotlin/org/com/belog/auth/config/RefreshTokenOriginInterceptor.kt)가 요청 `Origin`을 확인합니다.
- [RefreshTokenService](../src/main/kotlin/org/com/belog/auth/service/RefreshTokenService.kt)는 사용자별 토큰 해시와 만료 시각을 저장합니다. 재발급 시 해시, 만료 시각, 계정 활성 상태를 확인하고 행을 잠근 상태에서 토큰을 교체합니다. 응답 본문에 새 Access Token을 담고 새 Refresh Token은 HttpOnly 쿠키로 전달합니다.
- 로그아웃은 저장된 토큰과 쿠키가 일치할 때 저장된 토큰을 삭제합니다. 정상 응답은 `204 No Content`이며 만료 쿠키를 내려보냅니다. [SecurityConfig](../src/main/kotlin/org/com/belog/auth/config/SecurityConfig.kt)는 로그아웃 경로에서 Access Token 헤더 해석을 생략합니다.

## 검증 경로

- [AuthControllerTest](../src/test/kotlin/org/com/belog/auth/controller/AuthControllerTest.kt)에서 Google 로그인·재발급 응답과 쿠키를, [GoogleAuthorizationCodeClientTest](../src/test/kotlin/org/com/belog/auth/infrastructure/GoogleAuthorizationCodeClientTest.kt)와 [GoogleIdTokenVerifierTest](../src/test/kotlin/org/com/belog/auth/infrastructure/GoogleIdTokenVerifierTest.kt)에서 Google 코드 교환과 ID Token 검증을 확인합니다.
- [AppleIosAuthControllerTest](../src/test/kotlin/org/com/belog/auth/controller/AppleIosAuthControllerTest.kt)에서 인증 헤더 없는 iOS 로그인 시작·완료, 성공 응답과 쿠키, 입력 및 인증 실패를 검증합니다.
- [RefreshTokenServiceTest](../src/test/kotlin/org/com/belog/auth/service/RefreshTokenServiceTest.kt)에서 만료·불일치·탈퇴 계정의 재발급 거절과 토큰 교체를 검증합니다.
- [LoginTransactionServiceConcurrencyTest](../src/test/kotlin/org/com/belog/auth/service/LoginTransactionServiceConcurrencyTest.kt)에서 동시 로그인 후 저장된 토큰이 하나인지, 토큰 저장 실패 시 신규 계정도 롤백되는지 검증합니다.
- [AppleTokenClientTest](../src/test/kotlin/org/com/belog/auth/infrastructure/AppleTokenClientTest.kt)에서 iOS·웹 코드 교환과 실패를, [AppleLoginIntegrationTest](../src/test/kotlin/org/com/belog/auth/AppleLoginIntegrationTest.kt)에서 웹 콜백·재발급 흐름과 로그인 시도의 만료·일회성 소비를 검증합니다.
- [AppleAuthenticationServiceTest](../src/test/kotlin/org/com/belog/auth/service/AppleAuthenticationServiceTest.kt)에서 인증 검증 실패 시 계정 처리 차단을 확인합니다. `LoginTransactionServiceConcurrencyTest`에서 Apple 계정 생성, 이메일 없는 재로그인, 신규 가입 거절을 확인합니다.
