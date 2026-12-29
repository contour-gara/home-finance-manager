package org.contourgara.domain

import dev.kord.common.entity.Snowflake
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

class IdempotencyKeyTest : FunSpec({
    test("同じメッセージ ID からは、常に同じ冪等キーを計算する") {
        // execute
        val actual = IdempotencyKey.from(messageId = MessageId(value = Snowflake(value = 1478034413110427842)))

        // assert
        actual.value.toString() shouldBe "2c1e8bfa-dedb-3064-a6df-82dbfadeeb33"
    }
})
