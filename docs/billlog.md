# Bill-log

Bill-log는 [만남](meeting.md)의 결제 내역, 참여자별 부담액, 정산 요청을 관리합니다. 영수증을 분석해 결제 입력에 사용할 값도 제공합니다.

## API 진입점

- [BillLogController](../src/main/kotlin/org/com/belog/billlog/controller/BillLogController.kt)는 `/api/v1/meetings/{meetingId}/bill-log` 아래에서 요약과 영수증 업로드 URL·분석을 처리합니다.
- [BillController](../src/main/kotlin/org/com/belog/billlog/controller/BillController.kt)는 결제 등록·목록·상세를, [SettlementRequestController](../src/main/kotlin/org/com/belog/billlog/controller/SettlementRequestController.kt)는 정산 요청 목록·상세 내역·완료·리마인드를 처리합니다.

## 핵심 동작

- [BillService](../src/main/kotlin/org/com/belog/billlog/service/BillService.kt)는 등록자가 만남에 참여하고 결제자와 부담자도 활성 계정의 만남 참여자인지 확인합니다. 결제 총액과 개인 부담액은 각각 양수이며, 결제 항목에는 0을 허용합니다. 항목 합계와 부담액 합계는 각각 총액과 일치해야 하고, 금액은 통화별 소수 자릿수와 저장 범위를 지켜야 합니다.
- 결제자가 부담하는 본인 몫은 정산 요청에서 제외합니다. 같은 만남·통화·참여자 쌍의 미완료 요청이 있으면 기존 금액에 합산하거나 반대 방향 금액을 상계합니다. 상계 결과가 0이면 요청을 자동 완료합니다. 결제 내역, 항목, 부담액과 정산 변경은 한 트랜잭션에서 저장합니다.
- [SettlementRequestService](../src/main/kotlin/org/com/belog/billlog/service/SettlementRequestService.kt)에서 송금자는 완료 처리, 수취인은 미완료 요청의 리마인드를 할 수 있습니다. 연속 리마인드를 막는 대기 시간은 [SettlementRequest](../src/main/kotlin/org/com/belog/billlog/domain/SettlementRequest.kt)에서 관리합니다. 미정산 요청은 관련 만남·그룹 삭제와 회원 탈퇴를 제한합니다.
- [BillLogService](../src/main/kotlin/org/com/belog/billlog/service/BillLogService.kt)는 정산 요청 하나에 반영된 원본 거래(결제자 외 참여자의 부담액)를 최신순으로 반환합니다. 부담액은 반영된 정산 요청을 참조하므로, 정산이 완료된 뒤 등록한 결제는 새 정산 요청의 거래로만 조회됩니다. 완료된 요청도 조회할 수 있으며, 권한은 정산 현황과 같이 그룹 활성 멤버로 제한합니다.
- 상세 내역의 방향과 누적 금액은 조회 시점의 송금자·수취인 기준입니다. 오래된 거래부터 같은 방향은 더하고 반대 방향은 빼서 누적 금액을 계산하므로, 가장 최근 거래의 누적 금액은 최종 정산 금액과 같습니다. 상계 중 방향이 바뀐 요청에서는 이전 거래의 누적 금액이 음수일 수 있습니다.
- [ReceiptAnalysisService](../src/main/kotlin/org/com/belog/billlog/service/ReceiptAnalysisService.kt)는 영수증 이미지의 분석 결과를 결제 입력용으로 반환합니다. 결제 등록은 별도 요청에서 처리합니다.

## 검증 경로

- [BillServiceTest](../src/test/kotlin/org/com/belog/billlog/service/BillServiceTest.kt)에서 0원 항목, 합계·통화 검증, 참여자 간 상계를 확인합니다.
- [BillServiceRollbackTest](../src/test/kotlin/org/com/belog/billlog/service/BillServiceRollbackTest.kt)에서 정산 저장에 실패했을 때 결제 변경이 롤백되는지 확인합니다.
- [BillLogServiceTest](../src/test/kotlin/org/com/belog/billlog/service/BillLogServiceTest.kt)에서 상계로 방향이 바뀐 요청의 거래 방향·누적 금액, 완료 전후 정산 요청의 거래 분리, 상세 내역 조회 권한을 확인합니다.
- [SettlementRequestServiceTest](../src/test/kotlin/org/com/belog/billlog/service/SettlementRequestServiceTest.kt)와 [ReceiptAnalysisServiceTest](../src/test/kotlin/org/com/belog/billlog/service/ReceiptAnalysisServiceTest.kt)에서 완료·리마인드 권한과 영수증 분석 결과를 확인합니다.
