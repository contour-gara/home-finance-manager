package org.contourgara.domain

import dev.kord.common.entity.Snowflake

@JvmInline
value class MessageId(val value: Snowflake) {
    companion object {
        fun of(value: String): MessageId =
            value
                .toULongOrNull()
                ?.let { MessageId(value = Snowflake(value = it)) }
                ?: throw UnrecoverableException(message = "message ID is not a valid number.: messageId = $value")
    }
}
