# Bill-log

Bill-log는 [모임](meeting.md)의 결제 내역, 참여자별 부담액, 정산 요청을 관리합니다. 영수증을 분석해 결제 입력에 사용할 값도 제공합니다.

## API 진입점

- [BillLogController](../src/main/kotlin/org/com/belog/billlog/controller/BillLogController.kt)는 `/api/v1/meetings/{meetingId}/bill-log` 아래에서 요약과 영수증 업로드 URL·분석을 처리합니다.
- [BillController](../src/main/kotlin/org/com/belog/billlog/controller/BillController.kt)는 결제 등록·목록·상세를, [SettlementRequestController](../src/main/kotlin/org/com/belog/billlog/controller/SettlementRequestController.kt)는 정산 요청 목록·완료·리마인드를 처리합니다.

## 핵심 동작

- [BillService](../src/main/kotlin/org/com/belog/billlog/service/BillService.kt)는 등록자가 모임에 참여하고 결제자와 부담자도 활성 계정의 모임 참여자인지 확인합니다. 결제 총액과 개인 부담액은 각각 양수이며, 결제 항목에는 0을 허용합니다. 항목 합계와 부담액 합계는 각각 총액과 일치해야 하고, 금액은 통화별 소수 자릿수와 저장 범위를 지켜야 합니다.
- 결제자가 부담하는 본인 몫은 정산 요청에서 제외합니다. 같은 모임·통화·참여자 쌍의 미완료 요청이 있으면 기존 금액에 합산하거나 반대 방향 금액을 상계합니다. 상계 결과가 0이면 요청을 자동 완료합니다. 결제 내역, 항목, 부담액과 정산 변경은 한 트랜잭션에서 저장합니다.
- [SettlementRequestService](../src/main/kotlin/org/com/belog/billlog/service/SettlementRequestService.kt)에서 송금자는 완료 처리, 수취인은 미완료 요청의 리마인드를 할 수 있습니다. 미정산 요청은 관련 모임·그룹 삭제와 회원 탈퇴를 제한합니다.
- [ReceiptAnalysisService](../src/main/kotlin/org/com/belog/billlog/service/ReceiptAnalysisService.kt)는 영수증 이미지의 분석 결과를 결제 입력용으로 반환합니다. 결제 등록은 별도 요청에서 처리합니다.

## 검증 경로

- [BillServiceTest](../src/test/kotlin/org/com/belog/billlog/service/BillServiceTest.kt)에서 0원 항목, 합계·통화 검증, 참여자 간 상계를 확인합니다.
- [BillServiceRollbackTest](../src/test/kotlin/org/com/belog/billlog/service/BillServiceRollbackTest.kt)에서 정산 저장에 실패했을 때 결제 변경이 롤백되는지 확인합니다.
- [SettlementRequestServiceTest](../src/test/kotlin/org/com/belog/billlog/service/SettlementRequestServiceTest.kt)와 [ReceiptAnalysisServiceTest](../src/test/kotlin/org/com/belog/billlog/service/ReceiptAnalysisServiceTest.kt)에서 완료·리마인드 권한과 영수증 분석 결과를 확인합니다.
