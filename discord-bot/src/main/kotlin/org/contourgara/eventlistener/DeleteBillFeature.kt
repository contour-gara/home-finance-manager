package org.contourgara.eventlistener

import arrow.core.Either
import arrow.core.NonEmptyList
import dev.kord.common.Color
import dev.kord.common.entity.ButtonStyle
import dev.kord.common.entity.Snowflake
import dev.kord.core.Kord
import dev.kord.core.behavior.interaction.response.edit
import dev.kord.core.behavior.interaction.response.respond
import dev.kord.core.behavior.interaction.updatePublicMessage
import dev.kord.core.entity.channel.MessageChannel
import dev.kord.core.event.interaction.ButtonInteractionCreateEvent
import dev.kord.core.event.interaction.GuildChatInputCommandInteractionCreateEvent
import dev.kord.rest.builder.component.actionRow
import dev.kord.rest.builder.message.EmbedBuilder
import dev.kord.rest.builder.message.MessageBuilder
import dev.kord.rest.builder.message.embed
import org.contourgara.DiscordBotConfig
import org.contourgara.application.DeleteBillUseCase
import org.koin.core.component.KoinComponent
import org.koin.core.component.get
import org.slf4j.LoggerFactory
import kotlin.getValue

object DeleteBillFeature : KoinComponent {
    const val DELETE_BILL_COMMAND_NAME = "delete-bill"
    const val DELETE_BILL_COMMAND_DESCRIPTION = "請求を削除するっピ"
    const val DELETE_BILL_COMMAND_ARGUMENT = "message-id"
    const val DELETE_BILL_COMMAND_ARGUMENT_DESCRIPTION = "登録したメッセージ ID"
    const val DELETE_BILL_BUTTON_ID = "delete-bill-button"
    private val deleteBillUseCase: DeleteBillUseCase get() = get()
    private val discordBotConfig: DiscordBotConfig get() = get()
    private val log = LoggerFactory.getLogger(DeleteBillFeature::class.java)

    suspend fun GuildChatInputCommandInteractionCreateEvent.sendConfirmDeleteMessage() =
        interaction.deferPublicResponse().respond {
            when (interaction.channelId) {
                Snowflake(discordBotConfig.channelId) -> {
                    interaction.command.strings[DELETE_BILL_COMMAND_ARGUMENT]!!
                        .let {
                            kord.getChannelOf<MessageChannel>(Snowflake(discordBotConfig.channelId))?.getMessage(Snowflake(it))!!
                        }.let {
                            DeleteBillRequest.from(
                                embedData = it.embeds.first().data,
                                registerBillMessageId = it.id,
                            )
                        }.let {
                            when (it) {
                                is Either.Left -> {
                                    content = "請求情報の取得に失敗したっピ"
                                    embed(it.value.toEmbedBuilder())
                                }

                                is Either.Right -> {
                                    content = "削除する請求は ${kord.getMessageUrl(it.value.registerBillMessageId)} で間違いないっピか？"
                                    embed(it.value.toEmbedBuilder())
                                    actionRow {
                                        interactionButton(
                                            customId = DELETE_BILL_BUTTON_ID,
                                            style = ButtonStyle.Danger,
                                        ) {
                                            label = "削除"
                                        }
                                    }
                                }
                            }
                        }
                }

                else -> content = "${kord.getChannel(Snowflake(discordBotConfig.channelId))?.mention} で実行してっピ"
            }
        }

    suspend fun ButtonInteractionCreateEvent.pushDeleteBillButton() =
        interaction.message.embeds.first().data
            .let { DeleteBillRequest.fromEnbedData(it) }
            .let { request ->
                when (request) {
                    is Either.Left -> interaction.deferPublicMessageUpdate().edit(request.value.toInvalidMessageBuilder())

                    is Either.Right ->
                        interaction
                            .updatePublicMessage(request.value.toProcessingMessageBuilder())
                            .edit {
                                runCatching { deleteBillUseCase.execute(request.value.toParam()) }
                                    .map { DeleteBillResponse.from(it) }
                                    .onSuccess {
                                        when (it) {
                                            is Either.Left -> apply(it.value.toInvalidMessageBuilder())
                                            is Either.Right -> apply(it.value.toMessageBuilder(channelId = discordBotConfig.channelId))
                                        }
                                    }
                                    .onFailure {
                                        log.error("Failed to send request to Kafka.", it)
                                        apply(request.value.toFailedMessageBuilder())
                                    }
                            }
                }
            }

    private fun NonEmptyList<RegisterBillValidation.RegisterBillValidationError>.toInvalidMessageBuilder(): MessageBuilder.() -> Unit = {
        content = "請求情報の取得に失敗したっピ"
        embed(this@toInvalidMessageBuilder.toEmbedBuilder())
        actionRow {
            interactionButton(
                customId = DELETE_BILL_BUTTON_ID,
                style = ButtonStyle.Secondary,
            ) {
                label = "削除"
                disabled = true
            }
        }
    }

    private fun NonEmptyList<RegisterBillValidation.RegisterBillValidationError>.toEmbedBuilder(): EmbedBuilder.() -> Unit = {
        title = "Bad Request だっピ"
        color = Color(255, 0, 0)
        this@toEmbedBuilder.forEach {
            field(name = it.dataPath, inline = true, value = { it.message })
        }
    }

    private suspend fun Kord.getMessageUrl(messageId: Snowflake): String =
        getChannelOf<MessageChannel>(Snowflake(discordBotConfig.channelId))?.getMessage(messageId)!!
            .let { "https://discord.com/channels/${it.getGuild().id}/${it.channelId}/${it.id}" }
}
