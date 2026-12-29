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
        test("255 文字の場合、right に IdempotencyKey が返る") {
            // execute
            val actual = IdempotencyKey.of(value = "a".repeat(n = 255))

            // assert
            assertSoftly {
                actual.shouldBeRight()
                actual.value shouldBe IdempotencyKey(value = "a".repeat(n = 255))
            }
        }

        data class BlankIdempotencyKeyTestCase(val value: String) : WithDataTestName {
            override fun dataTestName(): String = "入力が '$value' の場合、ValidationError を返す"
        }

        withData(
            BlankIdempotencyKeyTestCase(value = ""),
            BlankIdempotencyKeyTestCase(value = " "),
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
                    detail = "idempotencyKey must not be blank.",
                )
            }
        }

        test("256 文字の場合、ValidationError を返す") {
            // execute
            val actual = IdempotencyKey.of(value = "a".repeat(n = 256))

            // assert
            assertSoftly {
                actual.shouldBeLeft()
                actual.value shouldHaveSize 1
                actual.value.first() shouldBe ValidationError(
                    pointer = "idempotencyKey",
                    invalidValue = "a".repeat(n = 256),
                    detail = "idempotencyKey must be 255 characters or less.",
                )
            }
        }
    }
})
