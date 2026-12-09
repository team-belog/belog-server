package org.com.belog.billlog.controller

import jakarta.validation.constraints.Max
import jakarta.validation.constraints.Min
import org.com.belog.billlog.code.BillLogSuccessCode
import org.com.belog.billlog.controller.dto.response.SettlementRequestDetailResponse
import org.com.belog.billlog.controller.dto.response.SettlementRequestListResponse
import org.com.belog.billlog.controller.swagger.SettlementRequestSwagger
import org.com.belog.billlog.service.BillLogService
import org.com.belog.billlog.service.SettlementRequestService
import org.com.belog.global.annotation.LoginUserId
import org.com.belog.global.response.CommonResponse
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.PutMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController

@RestController
class SettlementRequestController(
    private val billLogService: BillLogService,
    private val settlementRequestService: SettlementRequestService,
) : SettlementRequestSwagger {
    @GetMapping("/api/v1/meetings/{meetingId}/bill-log/settlement-requests")
    override fun getSettlementRequests(
        @LoginUserId userId: Long,
        @PathVariable meetingId: Long,
        @RequestParam(required = false) cursor: String?,
        @RequestParam(defaultValue = "20") @Min(1) @Max(50) size: Int,
    ): ResponseEntity<CommonResponse<SettlementRequestListResponse>> {
        val result =
            billLogService.getSettlementRequests(
                meetingId = meetingId,
                userId = userId,
                cursor = cursor,
                size = size,
            )

        return ResponseEntity
            .status(BillLogSuccessCode.SETTLEMENT_REQUEST_LIST_RETRIEVED.status)
            .body(
                CommonResponse.success(
                    BillLogSuccessCode.SETTLEMENT_REQUEST_LIST_RETRIEVED,
                    SettlementRequestListResponse.from(result),
                ),
            )
    }

    @GetMapping("/api/v1/settlement-requests/{settlementRequestId}/details")
    override fun getSettlementRequestDetail(
        @LoginUserId userId: Long,
        @PathVariable settlementRequestId: Long,
    ): ResponseEntity<CommonResponse<SettlementRequestDetailResponse>> {
        val result =
            billLogService.getSettlementRequestDetail(
                settlementRequestId = settlementRequestId,
                userId = userId,
            )

        return ResponseEntity
            .status(BillLogSuccessCode.SETTLEMENT_REQUEST_DETAIL_RETRIEVED.status)
            .body(
                CommonResponse.success(
                    BillLogSuccessCode.SETTLEMENT_REQUEST_DETAIL_RETRIEVED,
                    SettlementRequestDetailResponse.from(result),
                ),
            )
    }

    @PutMapping("/api/v1/settlement-requests/{settlementRequestId}/completion")
    override fun complete(
        @LoginUserId userId: Long,
        @PathVariable settlementRequestId: Long,
    ): ResponseEntity<Void> {
        settlementRequestService.complete(
            settlementRequestId = settlementRequestId,
            requesterUserId = userId,
        )

        return ResponseEntity.noContent().build()
    }

    @PostMapping("/api/v1/settlement-requests/{settlementRequestId}/reminders")
    override fun remind(
        @LoginUserId userId: Long,
        @PathVariable settlementRequestId: Long,
    ): ResponseEntity<Void> {
        settlementRequestService.remind(
            settlementRequestId = settlementRequestId,
            requesterUserId = userId,
        )

        return ResponseEntity
            .status(BillLogSuccessCode.SETTLEMENT_REMINDER_SENT.status)
            .build()
    }
}
