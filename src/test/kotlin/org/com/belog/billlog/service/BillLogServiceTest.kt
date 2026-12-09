package org.com.belog.billlog.service

import jakarta.persistence.EntityManager
import org.com.belog.billlog.code.BillLogErrorCode
import org.com.belog.billlog.domain.Bill
import org.com.belog.billlog.domain.BillCurrency
import org.com.belog.billlog.domain.BillShare
import org.com.belog.billlog.domain.BillSplitType
import org.com.belog.billlog.domain.CurrencyAmount
import org.com.belog.billlog.domain.SettlementRequest
import org.com.belog.billlog.domain.SettlementRequestStatus
import org.com.belog.billlog.repository.BillRepository
import org.com.belog.billlog.repository.BillShareRepository
import org.com.belog.billlog.repository.SettlementRequestRepository
import org.com.belog.billlog.service.result.SettlementRequestAction
import org.com.belog.billlog.service.result.SettlementTransactionDirection
import org.com.belog.global.config.JpaAuditingConfig
import org.com.belog.global.error.BusinessException
import org.com.belog.group.code.GroupErrorCode
import org.com.belog.group.domain.Group
import org.com.belog.group.domain.GroupMember
import org.com.belog.group.domain.InviteCode
import org.com.belog.group.repository.GroupMemberRepository
import org.com.belog.group.repository.GroupRepository
import org.com.belog.group.service.GroupMemberFinder
import org.com.belog.meeting.domain.Meeting
import org.com.belog.meeting.domain.MeetingDateRange
import org.com.belog.meeting.domain.MeetingParticipant
import org.com.belog.meeting.repository.MeetingParticipantRepository
import org.com.belog.meeting.repository.MeetingRepository
import org.com.belog.meeting.service.MeetingAccessChecker
import org.com.belog.user.config.AccountNumberEncryptionConfig
import org.com.belog.user.domain.Bank
import org.com.belog.user.domain.BankAccount
import org.com.belog.user.domain.SocialProvider
import org.com.belog.user.domain.User
import org.com.belog.user.infrastructure.AccountNumberAttributeConverter
import org.com.belog.user.repository.UserRepository
import org.com.belog.user.service.UserService
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockito.Mockito.any
import org.mockito.Mockito.`when`
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest
import org.springframework.context.annotation.Import
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.test.context.ActiveProfiles
import org.springframework.test.context.bean.override.mockito.MockitoBean
import java.math.BigDecimal
import java.sql.Timestamp
import java.time.Instant
import java.time.LocalDate
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

@DataJpaTest
@ActiveProfiles("test")
@Import(
    BillLogService::class,
    MeetingAccessChecker::class,
    JpaAuditingConfig::class,
    AccountNumberEncryptionConfig::class,
    AccountNumberAttributeConverter::class,
    GroupMemberFinder::class,
)
class BillLogServiceTest {
    @Autowired
    private lateinit var billLogService: BillLogService

    @Autowired
    private lateinit var billRepository: BillRepository

    @Autowired
    private lateinit var billShareRepository: BillShareRepository

    @Autowired
    private lateinit var settlementRequestRepository: SettlementRequestRepository

    @Autowired
    private lateinit var meetingRepository: MeetingRepository

    @Autowired
    private lateinit var meetingParticipantRepository: MeetingParticipantRepository

    @Autowired
    private lateinit var groupRepository: GroupRepository

    @Autowired
    private lateinit var groupMemberRepository: GroupMemberRepository

    @Autowired
    private lateinit var userRepository: UserRepository

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    @Autowired
    private lateinit var entityManager: EntityManager

    @MockitoBean
    private lateinit var userService: UserService

    @BeforeEach
    fun stubUserService() {
        `when`(userService.resolveDisplayNickname(anyValue())).thenAnswer { invocation ->
            requireNotNull((invocation.arguments[0] as User).nickname)
        }
    }

    @Suppress("UNCHECKED_CAST")
    private fun <T> anyValue(): T {
        any<T>()
        return null as T
    }

    @Test
    fun `총 지출 금액과 참여자별 정산 완료 및 미완료 인원을 집계한다`() {
        val context = saveMeetingContext()
        val firstBill = saveBill(context, context.firstParticipant, "첫 번째 결제", 10_000L)
        val secondBill = saveBill(context, context.firstParticipant, "두 번째 결제", 20_000L)

        saveSettlementRequest(firstBill, context.secondParticipant, 3_000L, 0, completed = true)
        saveSettlementRequest(firstBill, context.thirdParticipant, 3_000L, 1, completed = true)
        saveSettlementRequest(secondBill, context.secondParticipant, 5_000L, 0, completed = true)
        saveSettlementRequest(secondBill, context.thirdParticipant, 5_000L, 1, completed = false)
        saveSettlementRequest(secondBill, context.fourthParticipant, 5_000L, 2, completed = true)

        val result =
            billLogService.getSummary(
                meetingId = requireNotNull(context.meeting.id),
                userId = requireNotNull(context.firstMember.user.id),
            )

        assertEquals(listOf(krw(30_000L)), result.totalSpentAmounts)
        assertEquals(2L, result.completedParticipantCount)
        assertEquals(1L, result.pendingParticipantCount)
    }

    @Test
    fun `총 지출 금액을 화폐 단위별로 합산한다`() {
        val context = saveMeetingContext()
        saveBill(context, context.firstParticipant, "원화 결제", BillCurrency.KRW, BigDecimal("10000"))
        saveBill(context, context.firstParticipant, "엔화 결제", BillCurrency.JPY, BigDecimal("1500"))
        saveBill(context, context.firstParticipant, "첫 달러 결제", BillCurrency.USD, BigDecimal("12.50"))
        saveBill(context, context.firstParticipant, "둘째 달러 결제", BillCurrency.USD, BigDecimal("7.25"))
        entityManager.clear()

        val result =
            billLogService.getSummary(
                meetingId = requireNotNull(context.meeting.id),
                userId = requireNotNull(context.firstMember.user.id),
            )

        assertEquals(
            listOf(
                CurrencyAmount(BillCurrency.KRW, BigDecimal("10000")),
                CurrencyAmount(BillCurrency.USD, BigDecimal("19.75")),
                CurrencyAmount(BillCurrency.JPY, BigDecimal("1500")),
            ),
            result.totalSpentAmounts,
        )
    }

    @Test
    fun `만남의 모든 정산 요청에 로그인 사용자 기준 액션을 반환한다`() {
        val context = saveMeetingContext()
        val receivableBill = saveBill(context, context.firstParticipant, "받을 결제", 10_000L)
        val payableBill = saveBill(context, context.secondParticipant, "보낼 결제", 20_000L)
        val unrelatedBill = saveBill(context, context.secondParticipant, "무관한 결제", 30_000L)
        val completedBill = saveBill(context, context.firstParticipant, "완료된 결제", 40_000L)
        val receivable = saveSettlementRequest(receivableBill, context.secondParticipant, 10_000L, 0)
        val payable = saveSettlementRequest(payableBill, context.firstParticipant, 20_000L, 0)
        val unrelated = saveSettlementRequest(unrelatedBill, context.thirdParticipant, 30_000L, 0)
        val completed = saveSettlementRequest(completedBill, context.fourthParticipant, 40_000L, 0, completed = true)

        val result =
            billLogService.getSettlementRequests(
                meetingId = requireNotNull(context.meeting.id),
                userId = requireNotNull(context.firstMember.user.id),
                cursor = null,
                size = 10,
            )
        val itemsById = result.items.associateBy { item -> item.settlementRequestId }

        assertEquals(setOf(receivable.id, payable.id, unrelated.id, completed.id), itemsById.keys)
        assertEquals(SettlementRequestAction.SEND_REMINDER, itemsById.getValue(requireNotNull(receivable.id)).action)
        assertEquals(SettlementRequestAction.MARK_COMPLETE, itemsById.getValue(requireNotNull(payable.id)).action)
        assertEquals(SettlementRequestAction.NONE, itemsById.getValue(requireNotNull(unrelated.id)).action)
        assertEquals(SettlementRequestAction.NONE, itemsById.getValue(requireNotNull(completed.id)).action)
        assertTrue(itemsById.getValue(requireNotNull(payable.id)).sender.isMe)
        assertTrue(itemsById.getValue(requireNotNull(receivable.id)).receiver.isMe)
        assertFalse(itemsById.getValue(requireNotNull(unrelated.id)).sender.isMe)
        assertFalse(itemsById.getValue(requireNotNull(unrelated.id)).receiver.isMe)
    }

    @Test
    fun `정산 현황에 수취인의 계좌 정보를 함께 반환한다`() {
        val context = saveMeetingContext()
        val bill = saveBill(context, context.secondParticipant, "보낼 결제", 10_000L)
        saveSettlementRequest(bill, context.firstParticipant, 10_000L, 0)
        entityManager.clear()

        val result = getSettlementRequestPage(context, cursor = null, size = 10)

        val receiverBankAccount = requireNotNull(result.items.single().receiverBankAccount)
        assertEquals(Bank.KB_KOOKMIN, receiverBankAccount.bank)
        assertEquals("123456789012", receiverBankAccount.accountNumber)
    }

    @Test
    fun `탈퇴한 수취인의 계좌 정보는 반환하지 않는다`() {
        val context = saveMeetingContext()
        val bill = saveBill(context, context.secondParticipant, "보낼 결제", 10_000L)
        saveSettlementRequest(bill, context.firstParticipant, 10_000L, 0)
        val receiverUser = context.secondParticipant.groupMember.user
        receiverUser.withdraw(Instant.parse("2026-09-30T00:00:00Z"))
        userRepository.saveAndFlush(receiverUser)
        entityManager.clear()

        val result = getSettlementRequestPage(context, cursor = null, size = 10)

        assertNull(result.items.single().receiverBankAccount)
    }

    @Test
    fun `진행 중인 정산을 먼저 정렬하고 상태 경계에서도 커서로 중복 없이 조회한다`() {
        val context = saveMeetingContext()
        val bills =
            (1..5).map { number ->
                saveBill(context, context.firstParticipant, "결제 $number", number * 1_000L)
            }
        val requests =
            listOf(
                saveSettlementRequest(bills[0], context.secondParticipant, 1_000L, 0, completed = true),
                saveSettlementRequest(bills[1], context.secondParticipant, 2_000L, 0),
                saveSettlementRequest(bills[2], context.secondParticipant, 3_000L, 0, completed = true),
                saveSettlementRequest(bills[3], context.secondParticipant, 4_000L, 0),
                saveSettlementRequest(bills[4], context.secondParticipant, 5_000L, 0),
            )
        val expectedIds =
            listOf(requests[4], requests[3], requests[1], requests[2], requests[0])
                .map { request -> requireNotNull(request.id) }

        val firstPage = getSettlementRequestPage(context, cursor = null, size = 2)
        val secondPage = getSettlementRequestPage(context, cursor = firstPage.nextCursor, size = 2)
        val thirdPage = getSettlementRequestPage(context, cursor = secondPage.nextCursor, size = 2)
        val actualIds = (firstPage.items + secondPage.items + thirdPage.items).map { item -> item.settlementRequestId }

        assertEquals(expectedIds, actualIds)
        assertEquals(
            listOf(
                SettlementRequestStatus.PENDING,
                SettlementRequestStatus.PENDING,
                SettlementRequestStatus.PENDING,
                SettlementRequestStatus.COMPLETED,
                SettlementRequestStatus.COMPLETED,
            ),
            firstPage.items.map { item -> item.status } +
                secondPage.items.map { item -> item.status } +
                thirdPage.items.map { item -> item.status },
        )
        assertTrue(firstPage.hasNext)
        assertTrue(secondPage.hasNext)
        assertFalse(thirdPage.hasNext)
        assertNull(thirdPage.nextCursor)
    }

    @Test
    fun `상계 결과 0원으로 자동 완료된 정산 요청은 정산 현황에서 제외한다`() {
        val context = saveMeetingContext()
        val offsetBill = saveBill(context, context.firstParticipant, "상계된 결제", 10_000L)
        val remainingBill = saveBill(context, context.firstParticipant, "남은 결제", 20_000L)
        val offsetRequest = saveSettlementRequest(offsetBill, context.secondParticipant, 5_000L, 0)
        offsetRequest.offset(
            debtor = context.firstParticipant,
            creditor = context.secondParticipant,
            debtAmount = BigDecimal.valueOf(5_000L),
            offsetAt = Instant.parse("2026-09-30T00:00:00Z"),
        )
        settlementRequestRepository.saveAndFlush(offsetRequest)
        val remainingRequest = saveSettlementRequest(remainingBill, context.thirdParticipant, 20_000L, 0)

        val result = getSettlementRequestPage(context, cursor = null, size = 10)

        assertEquals(listOf(remainingRequest.id), result.items.map { item -> item.settlementRequestId })
    }

    @Test
    fun `정산 현황 커서가 올바르지 않으면 입력 오류를 반환한다`() {
        val context = saveMeetingContext()

        val exception =
            assertFailsWith<BusinessException> {
                getSettlementRequestPage(context, cursor = "invalid-cursor", size = 10)
            }

        assertEquals(BillLogErrorCode.INVALID_SETTLEMENT_REQUEST_CURSOR, exception.errorCode)
    }

    @Test
    fun `결제 내역을 날짜별로 묶고 일별 총액과 일차를 계산한다`() {
        val context = saveMeetingContext()
        val first = saveBill(context, context.firstParticipant, "카페", 7_000L)
        val second = saveBill(context, context.secondParticipant, "저녁", 8_000L)
        val third = saveBill(context, context.firstParticipant, "점심", 11_000L)
        val beforeMeeting = saveBill(context, context.firstParticipant, "사전 결제", 5_000L)
        updateBillCreatedAt(first, Instant.parse("2026-09-25T01:00:00Z"))
        updateBillCreatedAt(second, Instant.parse("2026-09-25T02:00:00Z"))
        updateBillCreatedAt(third, Instant.parse("2026-09-24T01:00:00Z"))
        updateBillCreatedAt(beforeMeeting, Instant.parse("2026-09-22T01:00:00Z"))
        entityManager.clear()

        val result =
            billLogService.getBills(
                meetingId = requireNotNull(context.meeting.id),
                userId = requireNotNull(context.firstMember.user.id),
                cursorDate = null,
                size = 10,
            )

        assertEquals(
            listOf(LocalDate.of(2026, 9, 25), LocalDate.of(2026, 9, 24), LocalDate.of(2026, 9, 22)),
            result.days.map { day -> day.paymentDate },
        )
        assertEquals(listOf(3, 2, -1), result.days.map { day -> day.dayNumber })
        assertEquals(
            listOf(listOf(krw(15_000L)), listOf(krw(11_000L)), listOf(krw(5_000L))),
            result.days.map { day -> day.dailyTotalAmounts },
        )
        assertEquals(
            listOf("저녁", "카페"),
            result.days
                .first()
                .bills
                .map { bill -> bill.title },
        )
        assertEquals(
            listOf("두 번째", "첫 번째"),
            result.days
                .first()
                .bills
                .map { bill -> bill.payerNickname },
        )
    }

    @Test
    fun `동일 날짜의 결제 내역을 분리하지 않고 날짜 단위로 페이지네이션한다`() {
        val context = saveMeetingContext()
        val first = saveBill(context, context.firstParticipant, "첫 결제", 7_000L)
        val second = saveBill(context, context.secondParticipant, "두 번째 결제", 8_000L)
        val third = saveBill(context, context.firstParticipant, "다음 날짜 결제", 11_000L)
        updateBillCreatedAt(first, Instant.parse("2026-09-25T01:00:00Z"))
        updateBillCreatedAt(second, Instant.parse("2026-09-25T02:00:00Z"))
        updateBillCreatedAt(third, Instant.parse("2026-09-24T01:00:00Z"))
        entityManager.clear()

        val firstPage = getBillPage(context, cursorDate = null, size = 1)
        val secondPage = getBillPage(context, cursorDate = firstPage.nextCursorDate, size = 1)

        assertEquals(LocalDate.of(2026, 9, 25), firstPage.days.single().paymentDate)
        assertEquals(
            2,
            firstPage.days
                .single()
                .bills
                .size,
        )
        assertEquals(LocalDate.of(2026, 9, 25), firstPage.nextCursorDate)
        assertTrue(firstPage.hasNext)
        assertEquals(LocalDate.of(2026, 9, 24), secondPage.days.single().paymentDate)
        assertEquals(
            1,
            secondPage.days
                .single()
                .bills
                .size,
        )
        assertNull(secondPage.nextCursorDate)
        assertFalse(secondPage.hasNext)
    }

    @Test
    fun `정산 요청 상세 내역은 현재 요청 방향 기준으로 원본 거래와 누적 금액을 최신순으로 반환한다`() {
        val context = saveMeetingContext()
        val me = context.firstParticipant
        val other = context.secondParticipant
        val firstBill = saveBill(context, me, "첫 번째 결제", 13_000L)
        val secondBill = saveBill(context, other, "두 번째 결제", 5_000L)
        val thirdBill = saveBill(context, other, "세 번째 결제", 10_000L)
        updateBillCreatedAt(firstBill, Instant.parse("2026-09-23T10:00:00Z"))
        updateBillCreatedAt(secondBill, Instant.parse("2026-09-23T11:00:00Z"))
        updateBillCreatedAt(thirdBill, Instant.parse("2026-09-24T10:00:00Z"))
        val request = saveSettlementRequest(firstBill, other, 13_000L, 0)
        offsetSettlementRequest(request, secondBill, me, 5_000L)
        offsetSettlementRequest(request, thirdBill, me, 10_000L)
        entityManager.clear()

        val result =
            billLogService.getSettlementRequestDetail(
                settlementRequestId = requireNotNull(request.id),
                userId = requireNotNull(context.firstMember.user.id),
            )

        assertEquals(BigDecimal.valueOf(2_000L), result.amount)
        assertEquals(listOf(thirdBill.id, secondBill.id, firstBill.id), result.transactions.map { it.billId })
        assertEquals(
            listOf(
                SettlementTransactionDirection.SAME_AS_REQUEST,
                SettlementTransactionDirection.SAME_AS_REQUEST,
                SettlementTransactionDirection.OPPOSITE_TO_REQUEST,
            ),
            result.transactions.map { it.direction },
        )
        assertEquals(
            listOf(BigDecimal.valueOf(2_000L), BigDecimal.valueOf(-8_000L), BigDecimal.valueOf(-13_000L)),
            result.transactions.map { it.cumulativeAmount },
        )
        assertTrue(
            result.transactions
                .first()
                .sender.isMe,
        )
        assertFalse(
            result.transactions
                .first()
                .receiver.isMe,
        )
    }

    @Test
    fun `완료된 정산 요청과 이후 새 정산 요청의 상세 내역은 각자 연결된 거래만 반환한다`() {
        val context = saveMeetingContext()
        val completedBill = saveBill(context, context.firstParticipant, "완료된 결제", 10_000L)
        val nextBill = saveBill(context, context.firstParticipant, "다음 결제", 3_000L)
        val completedRequest = saveSettlementRequest(completedBill, context.secondParticipant, 10_000L, 0, completed = true)
        val nextRequest = saveSettlementRequest(nextBill, context.secondParticipant, 3_000L, 0)
        val userId = requireNotNull(context.firstMember.user.id)

        val completedResult = billLogService.getSettlementRequestDetail(requireNotNull(completedRequest.id), userId)
        val nextResult = billLogService.getSettlementRequestDetail(requireNotNull(nextRequest.id), userId)

        assertEquals(SettlementRequestStatus.COMPLETED, completedResult.status)
        assertEquals(listOf(completedBill.id), completedResult.transactions.map { it.billId })
        assertEquals(listOf(BigDecimal.valueOf(10_000L)), completedResult.transactions.map { it.cumulativeAmount })
        assertEquals(listOf(nextBill.id), nextResult.transactions.map { it.billId })
        assertEquals(listOf(BigDecimal.valueOf(3_000L)), nextResult.transactions.map { it.cumulativeAmount })
    }

    @Test
    fun `그룹 멤버가 아니면 정산 요청 상세 내역을 조회할 수 없다`() {
        val context = saveMeetingContext()
        val bill = saveBill(context, context.firstParticipant, "결제", 10_000L)
        val request = saveSettlementRequest(bill, context.secondParticipant, 10_000L, 0)
        val outsider = saveCompletedUser("outsider-subject", "외부인")

        val exception =
            assertFailsWith<BusinessException> {
                billLogService.getSettlementRequestDetail(requireNotNull(request.id), requireNotNull(outsider.id))
            }

        assertEquals(GroupErrorCode.NOT_GROUP_MEMBER, exception.errorCode)
    }

    private fun getSettlementRequestPage(
        context: MeetingContext,
        cursor: String?,
        size: Int,
    ) = billLogService.getSettlementRequests(
        meetingId = requireNotNull(context.meeting.id),
        userId = requireNotNull(context.firstMember.user.id),
        cursor = cursor,
        size = size,
    )

    private fun getBillPage(
        context: MeetingContext,
        cursorDate: LocalDate?,
        size: Int,
    ) = billLogService.getBills(
        meetingId = requireNotNull(context.meeting.id),
        userId = requireNotNull(context.firstMember.user.id),
        cursorDate = cursorDate,
        size = size,
    )

    private fun saveMeetingContext(): MeetingContext {
        val group = groupRepository.save(createGroup())
        val firstMember = saveGroupMember(group, "first-subject", "첫 번째")
        val secondMember = saveGroupMember(group, "second-subject", "두 번째")
        val thirdMember = saveGroupMember(group, "third-subject", "세 번째")
        val fourthMember = saveGroupMember(group, "fourth-subject", "네 번째")
        val meeting = meetingRepository.saveAndFlush(createMeeting(group, firstMember))

        return MeetingContext(
            group = group,
            meeting = meeting,
            firstMember = firstMember,
            firstParticipant = saveParticipant(meeting, firstMember),
            secondParticipant = saveParticipant(meeting, secondMember),
            thirdParticipant = saveParticipant(meeting, thirdMember),
            fourthParticipant = saveParticipant(meeting, fourthMember),
        )
    }

    private fun saveParticipant(
        meeting: Meeting,
        member: GroupMember,
    ): MeetingParticipant = meetingParticipantRepository.saveAndFlush(MeetingParticipant.create(meeting, member))

    private fun saveBill(
        context: MeetingContext,
        payer: MeetingParticipant,
        title: String,
        totalAmount: Long,
    ): Bill = saveBill(context, payer, title, BillCurrency.KRW, BigDecimal.valueOf(totalAmount))

    private fun saveBill(
        context: MeetingContext,
        payer: MeetingParticipant,
        title: String,
        currency: BillCurrency,
        totalAmount: BigDecimal,
    ): Bill =
        billRepository.saveAndFlush(
            Bill.create(
                meeting = context.meeting,
                creator = context.firstMember,
                payer = payer,
                title = title,
                currency = currency,
                totalAmount = totalAmount,
                splitType = BillSplitType.EQUAL_SPLIT,
            ),
        )

    private fun krw(amount: Long): CurrencyAmount = CurrencyAmount(BillCurrency.KRW, BigDecimal.valueOf(amount))

    private fun saveSettlementRequest(
        bill: Bill,
        participant: MeetingParticipant,
        amount: Long,
        allocationOrder: Int,
        completed: Boolean = false,
    ): SettlementRequest {
        val request =
            SettlementRequest.create(
                meeting = bill.meeting,
                currency = bill.currency,
                debtor = participant,
                creditor = bill.payer,
                debtAmount = BigDecimal.valueOf(amount),
            )
        if (completed) {
            request.complete(Instant.parse("2026-09-30T00:00:00Z"))
        }
        val savedRequest = settlementRequestRepository.saveAndFlush(request)
        billShareRepository.saveAndFlush(
            BillShare.create(
                bill = bill,
                participant = participant,
                amount = BigDecimal.valueOf(amount),
                allocationOrder = allocationOrder,
                settlementRequest = savedRequest,
            ),
        )
        return savedRequest
    }

    private fun offsetSettlementRequest(
        request: SettlementRequest,
        bill: Bill,
        debtor: MeetingParticipant,
        amount: Long,
    ) {
        request.offset(
            debtor = debtor,
            creditor = bill.payer,
            debtAmount = BigDecimal.valueOf(amount),
            offsetAt = Instant.parse("2026-09-30T00:00:00Z"),
        )
        settlementRequestRepository.saveAndFlush(request)
        billShareRepository.saveAndFlush(
            BillShare.create(
                bill = bill,
                participant = debtor,
                amount = BigDecimal.valueOf(amount),
                allocationOrder = 0,
                settlementRequest = request,
            ),
        )
    }

    private fun updateBillCreatedAt(
        bill: Bill,
        createdAt: Instant,
    ) {
        billRepository.flush()
        jdbcTemplate.update(
            "UPDATE bill_log_bills SET created_at = ? WHERE id = ?",
            Timestamp.from(createdAt),
            requireNotNull(bill.id),
        )
    }

    private fun createGroup(): Group =
        Group.create(
            name = "주말 여행 모임",
            coverImageObjectKey = null,
            inviteCode = InviteCode.create("AB12CD"),
        )

    private fun createMeeting(
        group: Group,
        creator: GroupMember,
    ): Meeting =
        Meeting.createFixed(
            group = group,
            creator = creator,
            name = "광주 여행",
            location = null,
            dateRange = MeetingDateRange(MEETING_START_DATE, LocalDate.of(2026, 9, 26)),
            confirmedAt = Instant.parse("2026-09-20T00:00:00Z"),
            currentDate = LocalDate.of(2026, 9, 20),
        )

    private fun saveGroupMember(
        group: Group,
        providerUserId: String,
        nickname: String,
    ): GroupMember {
        val user = saveCompletedUser(providerUserId, nickname)
        return groupMemberRepository.saveAndFlush(GroupMember.createMember(group, user))
    }

    private fun saveCompletedUser(
        providerUserId: String,
        nickname: String,
    ): User {
        val user =
            userRepository.save(
                User.createSocialUser(
                    email = "$providerUserId@example.com",
                    provider = SocialProvider.GOOGLE,
                    providerUserId = providerUserId,
                ),
            )
        user.completeOnboarding(
            profileImageObjectKey = null,
            nickname = nickname,
            lastName = "홍",
            firstName = "길동",
            bankAccount =
                BankAccount.create(
                    bank = Bank.KB_KOOKMIN,
                    accountNumber = "123456789012",
                ),
            completedAt = Instant.parse("2026-09-20T00:00:00Z"),
        )
        return userRepository.saveAndFlush(user)
    }

    private data class MeetingContext(
        val group: Group,
        val meeting: Meeting,
        val firstMember: GroupMember,
        val firstParticipant: MeetingParticipant,
        val secondParticipant: MeetingParticipant,
        val thirdParticipant: MeetingParticipant,
        val fourthParticipant: MeetingParticipant,
    )

    companion object {
        private val MEETING_START_DATE: LocalDate = LocalDate.of(2026, 9, 23)
    }
}
