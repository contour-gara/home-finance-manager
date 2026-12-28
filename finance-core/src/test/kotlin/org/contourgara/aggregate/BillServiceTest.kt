package org.contourgara.aggregate

import com.github.database.rider.core.api.configuration.Orthography
import com.github.database.rider.core.configuration.DBUnitConfig
import com.github.database.rider.core.configuration.DataSetConfig
import com.github.database.rider.core.dsl.RiderDSL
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
import javax.sql.DataSource

@ApplyExtension(SpringExtension::class)
@SpringBootTest
@Import(TestcontainersConfiguration::class)
class BillServiceTest(
    val commandGateway: CommandGateway,
    val balanceRepository: BalanceRepository,
    val dataSource: DataSource,
    @MockitoBean val ulidGenerator: UlidGenerator,
    @MockitoBean val discordClient: DiscordClient,
) : FunSpec({
    test("請求を登録すると残高が更新される") {
        // setup
        RiderDSL.withConnection(dataSource.connection)
        RiderDSL.DataSetConfigDSL
            .withDataSetConfig(DataSetConfig("bill-before-register.yaml"))
        RiderDSL.DBUnitConfigDSL
            .withDBUnitConfig(
                DBUnitConfig().caseInsensitiveStrategy(Orthography.LOWERCASE),
            )
            .createDataSet()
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
        RiderDSL.DataSetConfigDSL
            .withDataSetConfig(DataSetConfig("bill-after-register.yaml"))
        RiderDSL.DBUnitConfigDSL.expectDataSet()
    }
})
