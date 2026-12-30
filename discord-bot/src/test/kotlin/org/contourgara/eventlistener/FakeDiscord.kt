package org.contourgara.eventlistener

import dev.kord.common.entity.DiscordInteraction
import dev.kord.common.entity.DiscordMessage
import dev.kord.core.Kord
import dev.kord.core.cache.data.InteractionData
import dev.kord.core.entity.interaction.GuildButtonInteraction
import dev.kord.core.entity.interaction.GuildChatInputCommandInteraction
import dev.kord.core.event.interaction.ButtonInteractionCreateEvent
import dev.kord.core.event.interaction.GuildButtonInteractionCreateEvent
import dev.kord.core.event.interaction.GuildChatInputCommandInteractionCreateEvent
import dev.kord.rest.request.Request
import dev.kord.rest.request.RequestBuilder
import dev.kord.rest.request.RequestHandler
import dev.kord.rest.service.RestClient
import io.mockk.every
import io.mockk.mockk
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

data class Display(
    val content: String,
    val fields: Map<String, String>,
    val enabledComponents: Set<String>,
    val isError: Boolean = false,
)

class FakeDiscord(
    private val fields: Map<String, String> = emptyMap(),
    private val buttonId: String? = null,
    private val userId: Long = 60,
) {
    var display: Display = Display(content = "", fields = fields, enabledComponents = setOfNotNull(buttonId))
        private set

    private val kord: Kord = mockk(relaxed = true) {
        every { rest } returns RestClient(requestHandler = DisplayRequestHandler())
    }

    fun pushButton(): ButtonInteractionCreateEvent =
        GuildButtonInteractionCreateEvent(
            interaction = GuildButtonInteraction(
                data = interactionData(
                    type = 3,
                    data = """{"custom_id": "$buttonId", "component_type": 2}""",
                ),
                kord = kord,
                supplier = mockk(relaxed = true),
            ),
            kord = kord,
            shard = 0,
            customContext = null,
        )

    fun executeCommand(): GuildChatInputCommandInteractionCreateEvent =
        GuildChatInputCommandInteractionCreateEvent(
            interaction = GuildChatInputCommandInteraction(
                data = interactionData(
                    type = 2,
                    data = """{"id": "80", "name": "command", "type": 1}""",
                ),
                kord = kord,
                supplier = mockk(relaxed = true),
            ),
            kord = kord,
            shard = 0,
            customContext = null,
        )

    private fun interactionData(type: Int, data: String): InteractionData =
        InteractionData.from(interaction = JSON.decodeFromString<DiscordInteraction>(interactionJson(type = type, data = data)))

    private fun interactionJson(type: Int, data: String): String =
        """
        {
          "id": "10", "application_id": "20", "type": $type, "token": "token", "version": 1,
          "guild_id": "30", "channel_id": "$CHANNEL_ID", "channel": {"id": "$CHANNEL_ID", "type": 0},
          "locale": "ja", "guild_locale": "ja", "app_permissions": "0",
          "member": {
            "user": ${userJson()}, "roles": [], "joined_at": "2026-01-01T00:00:00+00:00",
            "deaf": false, "mute": false, "permissions": "0", "flags": 0, "avatar": null
          },
          "data": $data,
          "message": ${messageJson()}
        }
        """

    private fun messageJson(): String =
        """
        {
          "id": "$MESSAGE_ID", "channel_id": "$CHANNEL_ID", "author": ${userJson()}, "content": "",
          "timestamp": "2026-01-01T00:00:00+00:00", "edited_timestamp": null, "tts": false,
          "mention_everyone": false, "mentions": [], "mention_roles": [], "attachments": [], "pinned": false, "type": 0,
          "embeds": [{"fields": [${fields.entries.joinToString { (name, value) -> """{"name": "$name", "value": "$value"}""" }}]}]
        }
        """

    private fun userJson(): String = """{"id": "$userId", "username": "user", "discriminator": "0", "avatar": null}"""

    private inner class DisplayRequestHandler : RequestHandler {
        override val token: String = "token"

        override suspend fun <T> intercept(builder: RequestBuilder<T>) = Unit

        @Suppress("UNCHECKED_CAST")
        override suspend fun <B : Any, R> handle(request: Request<B, R>): R =
            request
                .body!!
                .let { JSON.encodeToJsonElement(serializer = it.strategy, value = it.body).jsonObject }
                .let {
                    if (request.path.endsWith(suffix = "/callback")) {
                        if (it["type"]!!.jsonPrimitive.int == DEFERRED_MESSAGE_TYPE) display = THINKING
                        it["data"]?.let { data -> show(message = data.jsonObject) }
                        Unit as R
                    } else {
                        show(message = it)
                        JSON.decodeFromString<DiscordMessage>(messageJson()) as R
                    }
                }

        private fun show(message: JsonObject) {
            display = Display(
                content = message["content"]?.jsonPrimitive?.content ?: display.content,
                fields = message["embeds"]?.jsonArray?.single()?.jsonObject["fields"]?.jsonArray?.associate {
                    it.jsonObject["name"]!!.jsonPrimitive.content to it.jsonObject["value"]!!.jsonPrimitive.content
                } ?: display.fields,
                enabledComponents = message["components"]
                    ?.jsonArray
                    ?.flatMap { it.jsonObject["components"]!!.jsonArray }
                    ?.map { it.jsonObject }
                    ?.filterNot { it["disabled"]?.jsonPrimitive?.content.toBoolean() }
                    ?.map { it["custom_id"]!!.jsonPrimitive.content }
                    ?.toSet()
                    ?: display.enabledComponents,
                isError = message["embeds"]?.jsonArray?.single()?.let { it.jsonObject["color"]?.jsonPrimitive?.int == ERROR_COLOR } ?: display.isError,
            )
        }
    }

    companion object {
        const val CHANNEL_ID = "40"
        const val MESSAGE_ID = "50"
        val THINKING = Display(content = "考え中", fields = emptyMap(), enabledComponents = emptySet())
        private const val DEFERRED_MESSAGE_TYPE = 5
        private const val ERROR_COLOR = 0xFF0000
        private val JSON = Json { ignoreUnknownKeys = true }
    }
}
