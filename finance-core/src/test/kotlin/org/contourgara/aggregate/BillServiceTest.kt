package org.contourgara.aggregate

import io.kotest.core.extensions.ApplyExtension
import io.kotest.core.spec.style.FunSpec
import io.kotest.extensions.spring.SpringExtension
import io.kotest.matchers.shouldBe
import org.awaitility.kotlin.atMost
import org.awaitility.kotlin.await
import org.awaitility.kotlin.untilAsserted
import org.axonframework.commandhandling.gateway.CommandGateway
import org.contourgara.TestcontainersConfiguration
import org.contourgara.domain.BalanceRepository
import org.contourgara.domain.Bill
import org.contourgara.domain.DiscordClient
import org.contourgara.domain.UlidGenerator
import org.contourgara.domain.User
import org.mockito.Mockito
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.context.annotation.Import
import org.springframework.test.context.bean.override.mockito.MockitoBean
import ulid.ULID
import java.time.Duration

/**
 * コマンド送信から TrackingEventProcessor 経由で BillService が残高を更新するまでを通しで検証する。
 * TrackingEventProcessor がトークンを取得できない場合 (例: TiDB 非対応の SQL) はこのテストが失敗する。
 */
@ApplyExtension(SpringExtension::class)
@SpringBootTest
@Import(TestcontainersConfiguration::class)
class BillServiceTest(
    val commandGateway: CommandGateway,
    val balanceRepository: BalanceRepository,
    @MockitoBean val ulidGenerator: UlidGenerator,
    @MockitoBean val discordClient: DiscordClient,
) : FunSpec({
    test("請求を登録すると残高が更新される") {
        // setup
        Mockito.`when`(ulidGenerator.nextUlid()).thenReturn(ULID.parseULID("01KA0000000000000000000000"))
        val bill = Bill.of(
            billId = ULID.parseULID("01KA0000000000000000000001"),
            amount = 1234,
            lender = User.GARA,
            borrower = User.YUKI,
            memo = "asdf",
        )

        // execute
        commandGateway.sendAndWait<Any>(RegisterBillCommand(bill))

        // assert
        await atMost Duration.ofSeconds(30) untilAsserted {
            balanceRepository.findLatest(User.GARA, User.YUKI).amount shouldBe 1234
        }
    }
})
