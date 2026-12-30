package org.contourgara.eventlistener

import dev.kord.common.entity.DiscordInteraction
import dev.kord.common.entity.DiscordMessage
import dev.kord.core.Kord
import dev.kord.core.cache.data.InteractionData
import dev.kord.core.entity.interaction.GuildButtonInteraction
import dev.kord.core.event.interaction.ButtonInteractionCreateEvent
import dev.kord.core.event.interaction.GuildButtonInteractionCreateEvent
import dev.kord.rest.request.Request
import dev.kord.rest.request.RequestBuilder
import dev.kord.rest.request.RequestHandler
import dev.kord.rest.service.RestClient
import io.mockk.every
import io.mockk.mockk
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

data class Display(
    val content: String,
    val fields: Map<String, String>,
    val enabledComponents: Set<String>,
)

class FakeDiscord(
    private val fields: Map<String, String>,
    private val buttonId: String,
) {
    var display: Display = Display(content = "", fields = fields, enabledComponents = setOf(buttonId))
        private set

    private val kord: Kord = mockk(relaxed = true) {
        every { rest } returns RestClient(requestHandler = DisplayRequestHandler())
    }

    fun pushButton(): ButtonInteractionCreateEvent =
        GuildButtonInteractionCreateEvent(
            interaction = GuildButtonInteraction(
                data = InteractionData.from(interaction = JSON.decodeFromString<DiscordInteraction>(buttonInteractionJson())),
                kord = kord,
                supplier = mockk(relaxed = true),
            ),
            kord = kord,
            shard = 0,
            customContext = null,
        )

    private fun buttonInteractionJson(): String =
        """
        {
          "id": "10", "application_id": "20", "type": 3, "token": "token", "version": 1,
          "guild_id": "30", "channel_id": "$CHANNEL_ID", "channel": {"id": "$CHANNEL_ID", "type": 0},
          "locale": "ja", "guild_locale": "ja", "app_permissions": "0",
          "member": {
            "user": $USER_JSON, "roles": [], "joined_at": "2026-01-01T00:00:00+00:00",
            "deaf": false, "mute": false, "permissions": "0", "flags": 0, "avatar": null
          },
          "data": {"custom_id": "$buttonId", "component_type": 2},
          "message": ${messageJson()}
        }
        """

    private fun messageJson(): String =
        """
        {
          "id": "$MESSAGE_ID", "channel_id": "$CHANNEL_ID", "author": $USER_JSON, "content": "",
          "timestamp": "2026-01-01T00:00:00+00:00", "edited_timestamp": null, "tts": false,
          "mention_everyone": false, "mentions": [], "mention_roles": [], "attachments": [], "pinned": false, "type": 0,
          "embeds": [{"fields": [${fields.entries.joinToString { (name, value) -> """{"name": "$name", "value": "$value"}""" }}]}]
        }
        """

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
            )
        }
    }

    companion object {
        const val CHANNEL_ID = "40"
        const val MESSAGE_ID = "50"
        private const val USER_JSON = """{"id": "60", "username": "user", "discriminator": "0", "avatar": null}"""
        private val JSON = Json { ignoreUnknownKeys = true }
    }
}
