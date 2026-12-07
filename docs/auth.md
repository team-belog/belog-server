# 인증

인증 기능은 Google 로그인, 서비스 JWT 발급·재발급, 로그아웃을 담당합니다. 사용자 온보딩과 프로필은 [사용자 문서](user.md)에서 다룹니다.

## API 진입점

[AuthController](../src/main/kotlin/org/com/belog/auth/controller/AuthController.kt)는 `/api/v1/auth` 아래에서 Google 로그인(`POST /google`), 재발급(`POST /refresh`), 로그아웃(`POST /logout`)을 처리합니다. 로그인과 재발급 응답은 Access Token을 본문에 담고, Refresh Token은 HttpOnly 쿠키로 전달합니다.

## 핵심 동작

- [AuthService](../src/main/kotlin/org/com/belog/auth/service/AuthService.kt)가 Google 인가 코드를 ID Token으로 교환하고 검증합니다. [LoginTransactionService](../src/main/kotlin/org/com/belog/auth/service/LoginTransactionService.kt)는 검증된 Google 사용자 정보로 계정을 찾거나 만들고 토큰을 발급합니다. 사용자 저장과 Refresh Token 저장은 같은 트랜잭션에서 처리합니다.
- [RefreshTokenService](../src/main/kotlin/org/com/belog/auth/service/RefreshTokenService.kt)는 사용자별 Refresh Token 해시와 만료 시각을 저장합니다. 재발급 시 저장된 해시, 만료 시각, 계정 활성 상태를 확인하고, 행을 잠근 상태에서 토큰을 교체합니다.
- 쿠키를 사용하는 재발급과 로그아웃은 [RefreshTokenOriginInterceptor](../src/main/kotlin/org/com/belog/auth/config/RefreshTokenOriginInterceptor.kt)에서 요청 `Origin`을 확인합니다.
- 로그아웃은 저장된 토큰과 쿠키가 일치할 때 저장된 토큰을 삭제합니다. 정상 응답은 `204 No Content`이며 만료 쿠키를 내려보냅니다. [SecurityConfig](../src/main/kotlin/org/com/belog/auth/config/SecurityConfig.kt)는 로그아웃 경로에서 Access Token 헤더 해석을 생략합니다.

## 검증 경로

- [AuthControllerTest](../src/test/kotlin/org/com/belog/auth/controller/AuthControllerTest.kt)에서 로그인·재발급 응답과 쿠키를 검증합니다.
- [RefreshTokenServiceTest](../src/test/kotlin/org/com/belog/auth/service/RefreshTokenServiceTest.kt)에서 만료·불일치·탈퇴 계정의 재발급 거절과 토큰 교체를 검증합니다.
- [LoginTransactionServiceConcurrencyTest](../src/test/kotlin/org/com/belog/auth/service/LoginTransactionServiceConcurrencyTest.kt)에서 동시 로그인 후 저장된 토큰이 하나인지, 토큰 저장 실패 시 신규 계정도 롤백되는지 검증합니다.
