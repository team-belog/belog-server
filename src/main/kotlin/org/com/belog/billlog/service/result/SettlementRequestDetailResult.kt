package org.com.belog.billlog.service.result

import org.com.belog.billlog.domain.BillCurrency
import org.com.belog.billlog.domain.SettlementRequestStatus
import java.math.BigDecimal
import java.time.Instant

enum class SettlementTransactionDirection {
    SAME_AS_REQUEST,
    OPPOSITE_TO_REQUEST,
}

data class SettlementRequestDetailResult(
    val settlementRequestId: Long,
    val currency: BillCurrency,
    val amount: BigDecimal,
    val status: SettlementRequestStatus,
    val transactions: List<SettlementTransactionResult>,
)

data class SettlementTransactionResult(
    val billId: Long,
    val billTitle: String,
    val occurredAt: Instant,
    val sender: SettlementParticipantResult,
    val receiver: SettlementParticipantResult,
    val amount: BigDecimal,
    val direction: SettlementTransactionDirection,
    val cumulativeAmount: BigDecimal,
)
