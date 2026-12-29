package org.contourgara.domain

import arrow.core.EitherNel
import arrow.core.raise.ExperimentalRaiseAccumulateApi
import arrow.core.raise.accumulate
import arrow.core.raise.either

@JvmInline
@OptIn(ExperimentalRaiseAccumulateApi::class)
value class IdempotencyKey(val value: String) {
    companion object {
        private const val MAX_LENGTH = 255

        fun of(value: String): EitherNel<Error, IdempotencyKey> =
            either {
                accumulate {
                    ensureOrAccumulate(
                        condition = value.isNotBlank(),
                    ) {
                        ValidationError(
                            pointer = "idempotencyKey",
                            invalidValue = value,
                            detail = "idempotencyKey must not be blank.",
                        )
                    }
                    ensureOrAccumulate(
                        condition = value.length <= MAX_LENGTH,
                    ) {
                        ValidationError(
                            pointer = "idempotencyKey",
                            invalidValue = value,
                            detail = "idempotencyKey must be $MAX_LENGTH characters or less.",
                        )
                    }
                }
                IdempotencyKey(value = value)
            }
    }
}
