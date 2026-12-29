package org.contourgara.domain

import arrow.core.EitherNel
import arrow.core.raise.ExperimentalRaiseAccumulateApi
import arrow.core.raise.accumulate
import arrow.core.raise.either
import kotlin.uuid.Uuid

@JvmInline
@OptIn(ExperimentalRaiseAccumulateApi::class)
value class IdempotencyKey(val value: Uuid) {
    companion object {
        fun of(value: String): EitherNel<Error, IdempotencyKey> =
            either {
                accumulate {
                    ensureOrAccumulate(
                        condition = Uuid.parseOrNull(uuidString = value) != null,
                    ) {
                        ValidationError(
                            pointer = "idempotencyKey",
                            invalidValue = value,
                            detail = "value is not a valid UUID format.",
                        )
                    }
                }
                IdempotencyKey(value = Uuid.parse(uuidString = value))
            }
    }
}
