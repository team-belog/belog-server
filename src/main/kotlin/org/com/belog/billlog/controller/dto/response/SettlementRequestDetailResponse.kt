package org.com.belog.billlog.controller.dto.response

import com.fasterxml.jackson.annotation.JsonProperty
import io.swagger.v3.oas.annotations.media.Schema
import org.com.belog.billlog.domain.BillCurrency
import org.com.belog.billlog.domain.SettlementRequestStatus
import org.com.belog.billlog.service.result.SettlementParticipantResult
import org.com.belog.billlog.service.result.SettlementRequestDetailResult
import org.com.belog.billlog.service.result.SettlementTransactionDirection
import org.com.belog.billlog.service.result.SettlementTransactionResult
import java.math.BigDecimal
import java.time.Instant

@Schema(description = "정산 요청 상세 내역 조회 결과")
data class SettlementRequestDetailResponse(
    @field:Schema(description = "정산 요청 ID", example = "101")
    val settlementRequestId: Long,
    @field:Schema(description = "정산 화폐 단위", example = "KRW", allowableValues = ["KRW", "USD", "JPY", "EUR"])
    val currency: BillCurrency,
    @field:Schema(description = "상계 후 최종 정산 금액", example = "2000")
    val amount: BigDecimal,
    @field:Schema(description = "정산 상태", example = "PENDING", allowableValues = ["PENDING", "COMPLETED"])
    val status: SettlementRequestStatus,
    @field:Schema(description = "정산 요청에 반영된 원본 거래 목록. 최신순")
    val transactions: List<SettlementTransactionResponse>,
) {
    companion object {
        fun from(result: SettlementRequestDetailResult): SettlementRequestDetailResponse =
            SettlementRequestDetailResponse(
                settlementRequestId = result.settlementRequestId,
                currency = result.currency,
                amount = result.amount,
                status = result.status,
                transactions = result.transactions.map(SettlementTransactionResponse::from),
            )
    }
}

@Schema(description = "정산 요청에 반영된 원본 거래")
data class SettlementTransactionResponse(
    @field:Schema(description = "결제 내역 ID", example = "55")
    val billId: Long,
    @field:Schema(description = "결제 내역 이름", example = "아랑이 카페")
    val billTitle: String,
    @field:Schema(description = "거래 시각. 결제 내역 등록 시각", example = "2026-12-02T10:30:00Z")
    val occurredAt: Instant,
    @field:Schema(description = "부담금을 보내야 하는 참여자(부담자)")
    val sender: SettlementTransactionParticipantResponse,
    @field:Schema(description = "부담금을 받아야 하는 참여자(결제자)")
    val receiver: SettlementTransactionParticipantResponse,
    @field:Schema(description = "부담 금액", example = "2000")
    val amount: BigDecimal,
    @field:Schema(
        description = "정산 요청 기준 거래 방향. 같은 방향이면 최종 금액에 더하고, 반대 방향이면 뺍니다.",
        example = "SAME_AS_REQUEST",
        allowableValues = ["SAME_AS_REQUEST", "OPPOSITE_TO_REQUEST"],
    )
    val direction: SettlementTransactionDirection,
    @field:Schema(
        description =
            "이 거래까지 반영한 누적 정산 금액. 현재 정산 요청 방향 기준이며, 상계 중 방향이 바뀐 경우 " +
                "이전 거래의 누적 금액은 음수일 수 있습니다. 가장 최근 거래의 누적 금액은 최종 정산 금액과 같습니다.",
        example = "8000",
    )
    val cumulativeAmount: BigDecimal,
) {
    companion object {
        fun from(result: SettlementTransactionResult): SettlementTransactionResponse =
            SettlementTransactionResponse(
                billId = result.billId,
                billTitle = result.billTitle,
                occurredAt = result.occurredAt,
                sender = SettlementTransactionParticipantResponse.from(result.sender),
                receiver = SettlementTransactionParticipantResponse.from(result.receiver),
                amount = result.amount,
                direction = result.direction,
                cumulativeAmount = result.cumulativeAmount,
            )
    }
}

@Schema(description = "원본 거래 참여자")
data class SettlementTransactionParticipantResponse(
    @field:Schema(description = "만남 참여자 ID", example = "32")
    val meetingParticipantId: Long,
    @field:Schema(description = "닉네임", example = "바비")
    val nickname: String,
    @field:Schema(description = "조회 가능한 프로필 이미지 URL. 기본 이미지 사용 시 null", nullable = true)
    val profileImageUrl: String?,
    @field:Schema(description = "로그인 사용자 본인 여부", example = "false")
    @get:JsonProperty("isMe")
    val isMe: Boolean,
) {
    companion object {
        fun from(result: SettlementParticipantResult): SettlementTransactionParticipantResponse =
            SettlementTransactionParticipantResponse(
                meetingParticipantId = result.meetingParticipantId,
                nickname = result.nickname,
                profileImageUrl = result.profileImageUrl,
                isMe = result.isMe,
            )
    }
}
