package org.contourgara.domain

import io.kotest.assertions.arrow.core.shouldBeLeft
import io.kotest.assertions.arrow.core.shouldBeRight
import io.kotest.assertions.arrow.core.shouldHaveSize
import io.kotest.assertions.assertSoftly
import io.kotest.core.spec.style.FunSpec
import io.kotest.datatest.withData
import io.kotest.engine.names.WithDataTestName
import io.kotest.matchers.shouldBe

class IdempotencyKeyTest : FunSpec({
    context("IdempotencyKey のファクトリーメソッドの動作確認") {
        test("UUID にパースできる場合、大文字と小文字を区別せず、right に同じ IdempotencyKey が返る") {
            // execute
            val actual = IdempotencyKey.of(value = "AAAAAAAA-AAAA-4AAA-8AAA-AAAAAAAAAAAA")

            // assert
            assertSoftly {
                actual.shouldBeRight()
                actual shouldBe IdempotencyKey.of(value = "aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa")
            }
        }

        data class InvalidUuidTestCase(val value: String) : WithDataTestName {
            override fun dataTestName(): String = "入力が '$value' の場合、ValidationError を返す"
        }

        withData(
            InvalidUuidTestCase(value = ""),
            InvalidUuidTestCase(value = " "),
            InvalidUuidTestCase(value = "test"),
        ) { (value) ->
            // execute
            val actual = IdempotencyKey.of(value = value)

            // assert
            assertSoftly {
                actual.shouldBeLeft()
                actual.value shouldHaveSize 1
                actual.value.first() shouldBe ValidationError(
                    pointer = "idempotencyKey",
                    invalidValue = value,
                    detail = "value is not a valid UUID format.",
                )
            }
        }
    }
})
