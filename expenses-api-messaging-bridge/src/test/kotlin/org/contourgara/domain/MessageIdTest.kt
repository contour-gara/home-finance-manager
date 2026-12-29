package org.contourgara.domain

import dev.kord.common.entity.Snowflake
import io.kotest.assertions.throwables.shouldThrowExactly
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

class MessageIdTest : FunSpec({
    test("数字の文字列から MessageId を作る") {
        // execute
        val actual = MessageId.of(value = "1478034413110427842")

        // assert
        actual shouldBe MessageId(value = Snowflake(value = 1478034413110427842))
    }

    listOf("", "test", "-1").forEach { value ->
        test("数字でない文字列 '$value' の場合、UnrecoverableException を投げる") {
            // execute & assert
            shouldThrowExactly<UnrecoverableException> {
                MessageId.of(value = value)
            }.message shouldBe "message ID is not a valid number.: messageId = $value"
        }
    }
})
