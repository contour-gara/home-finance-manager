package org.contourgara.domain

import java.util.UUID
import kotlin.uuid.Uuid
import kotlin.uuid.toKotlinUuid

@JvmInline
value class IdempotencyKey(val value: Uuid) {
    companion object {
        fun from(messageId: MessageId): IdempotencyKey =
            IdempotencyKey(value = UUID.nameUUIDFromBytes(messageId.value.toString().toByteArray()).toKotlinUuid())
    }
}
