package org.contourgara.eventlistener

import arrow.core.Either
import dev.kord.common.Color
import dev.kord.common.entity.ButtonStyle
import dev.kord.common.entity.Snowflake
import dev.kord.common.entity.TextInputStyle
import dev.kord.common.entity.optional.orEmpty
import dev.kord.core.behavior.interaction.modal
import dev.kord.core.behavior.interaction.response.edit
import dev.kord.core.behavior.interaction.response.respond
import dev.kord.core.behavior.interaction.updatePublicMessage
import dev.kord.core.cache.data.EmbedData
import dev.kord.core.entity.interaction.InteractionCommand
import dev.kord.core.event.interaction.ButtonInteractionCreateEvent
import dev.kord.core.event.interaction.GuildChatInputCommandInteractionCreateEvent
import dev.kord.core.event.interaction.ModalSubmitInteractionCreateEvent
import dev.kord.core.event.interaction.SelectMenuInteractionCreateEvent
import dev.kord.rest.builder.component.ActionRowBuilder
import dev.kord.rest.builder.component.actionRow
import dev.kord.rest.builder.component.option
import dev.kord.rest.builder.message.EmbedBuilder
import dev.kord.rest.builder.message.MessageBuilder
import dev.kord.rest.builder.message.embed
import dev.kord.rest.builder.message.modify.InteractionResponseModifyBuilder
import kotlinx.datetime.LocalDate
import org.contourgara.DiscordBotConfig
import org.contourgara.application.CreateExpenseDto
import org.contourgara.application.CreateExpenseParam
import org.contourgara.application.CreateExpenseUseCase
import org.contourgara.application.DeleteExpenseUseCase
import org.contourgara.eventlistener.ExpenseFeature.CREATE_COMMAND_ARGUMENT_NAME_AMOUNT
import org.contourgara.eventlistener.ExpenseFeature.CREATE_COMMAND_ARGUMENT_NAME_DAY
import org.contourgara.eventlistener.ExpenseFeature.CREATE_COMMAND_ARGUMENT_NAME_MONTH
import org.contourgara.eventlistener.ExpenseFeature.CREATE_COMMAND_ARGUMENT_NAME_YEAR
import org.koin.core.component.KoinComponent
import org.koin.core.component.get
import org.slf4j.LoggerFactory

object ExpenseFeature : KoinComponent {
    const val CREATE_COMMAND_NAME = "create-expense"
    const val CREATE_COMMAND_DESCRIPTION = "支出を作成するっピ"
    const val CREATE_COMMAND_ARGUMENT_NAME_AMOUNT = "amount"
    const val CREATE_COMMAND_ARGUMENT_DESCRIPTION_AMOUNT = "金額を入力してっピ"
    const val CREATE_COMMAND_ARGUMENT_NAME_YEAR = "year"
    const val CREATE_COMMAND_ARGUMENT_DESCRIPTION_YEAR = "年を入力してっピ"
    const val CREATE_COMMAND_ARGUMENT_NAME_MONTH = "month"
    const val CREATE_COMMAND_ARGUMENT_DESCRIPTION_MONTH = "月を入力してっピ"
    const val CREATE_COMMAND_ARGUMENT_NAME_DAY = "day"
    const val CREATE_COMMAND_ARGUMENT_DESCRIPTION_DAY = "日を入力してっピ"
    const val DELETE_COMMAND_NAME = "delete-expense"
    const val DELETE_COMMAND_DESCRIPTION = "支出を削除するっピ"
    const val DELETE_COMMAND_ARGUMENT_NAME_MESSAGE_ID = "message-id"
    const val DELETE_COMMAND_ARGUMENT_DESCRIPTION_MESSAGE_ID = "メッセージ ID を入力してっピ"
    const val SELECT_PAYER_ID = "select-payer"
    const val SELECT_PAYER_PLACEHOLDER = "支払い者を選択してっピ"
    const val SELECT_CATEGORY_ID = "select-category"
    const val SELECT_CATEGORY_PLACEHOLDER = "支出カテゴリーを選択してっピ"
    const val MEMO_BUTTON_ID = "memo-button"
    const val MEMO_MODAL_ID = "memo-modal"
    const val MEMO_MODAL_MEMO_INPUT_ID = "memo-modal-memo-input"
    const val SUBMIT_BUTTON_ID = "submit-button"
    const val DELETE_BUTTON_ID = "delete-expense-button"
    const val DELETE_BUTTON_LABEL = "削除"
    const val EMBED_FIELD_KEY_AMOUNT = "支出金額"
    const val EMBED_FIELD_KEY_PAYER = "支払い者"
    const val EMBED_FIELD_KEY_CATEGORY = "支出カテゴリー"
    const val EMBED_FIELD_KEY_LOCAL_DATE = "日付"
    const val EMBED_FIELD_KEY_MEMO = "メモ"
    const val EMBED_FIELD_KEY_CREATE_EXPENSE_MESSAGE_ID = "支出作成メッセージ ID"
    const val BUTTON_LABEL_MEMO = "メモを入力"
    const val BUTTON_LABEL_SUBMIT_CREATE = "送信"

    private val discordBotConfig: DiscordBotConfig get() = get()
    private val createExpenseUseCase: CreateExpenseUseCase get() = get()
    private val deleteExpenseUseCase: DeleteExpenseUseCase get() = get()
    private val log = LoggerFactory.getLogger(ExpenseFeature::class.java)

    suspend fun GuildChatInputCommandInteractionCreateEvent.sendSelectParamMessage() =
        when (interaction.channelId) {
            Snowflake(value = discordBotConfig.channelId) ->
                runCatching {
                    CreateExpenseRequest.from(interactionCommand = interaction.command)
                }
                    .onSuccess {
                        interaction
                            .deferPublicResponse()
                            .respond(builder = it.toInteractionResponseModifyBuilder())
                    }
                    .onFailure {
                        interaction
                            .deferPublicResponse()
                            .respond {
                                content = it.message
                            }
                    }

            else ->
                interaction
                    .deferPublicResponse()
                    .respond {
                        content = "${kord.getChannel(Snowflake(discordBotConfig.channelId))?.mention} で実行してっピ"
                    }
        }

    suspend fun GuildChatInputCommandInteractionCreateEvent.sendConfirmDeleteExpenseMessage() =
        when (interaction.channelId) {
            Snowflake(value = discordBotConfig.channelId) ->
                interaction
                    .command
                    .strings
                    .let {
                        DeleteExpenseRequest(
                            createMessageId = Snowflake(value = it[DELETE_COMMAND_ARGUMENT_NAME_MESSAGE_ID]!!),
                        )
                    }
                    .also {
                        interaction
                            .deferPublicResponse()
                            .respond(builder = it.toInteractionResponseModifyBuilder(channelId = discordBotConfig.channelId))
                    }

            else ->
                interaction
                    .deferPublicResponse()
                    .respond {
                        content = "${kord.getChannel(Snowflake(discordBotConfig.channelId))?.mention} で実行してっピ"
                    }
        }

    suspend fun SelectMenuInteractionCreateEvent.submitExpensePayer() =
        interaction
            .message
            .embeds
            .first()
            .data
            .let {
                CreateExpenseRequest
                    .fromEmbedData(embedData = it)
                    .copy(payer = interaction.values.first())
            }
            .let {
                interaction
                    .deferPublicMessageUpdate()
                    .edit(builder = it.toInteractionResponseModifyBuilder())
            }

    suspend fun SelectMenuInteractionCreateEvent.submitExpenseCategory() =
        interaction
            .message
            .embeds
            .first()
            .data
            .let {
                CreateExpenseRequest
                    .fromEmbedData(embedData = it)
                    .copy(category = interaction.values.first())
            }
            .let {
                interaction
                    .deferPublicMessageUpdate()
                    .edit(builder = it.toInteractionResponseModifyBuilder())
            }

    suspend fun ButtonInteractionCreateEvent.openExpenseMemoModal() =
        interaction
            .modal(
                title = "メモを入力するっピ",
                customId = MEMO_MODAL_ID,
            ) {
                label(label = "メモ") {
                    textInput(
                        style = TextInputStyle.Paragraph,
                        customId = MEMO_MODAL_MEMO_INPUT_ID,
                    ) {
                        placeholder = "メモを入力してっピ"
                        allowedLength = 1..999
                        required = true
                    }
                }
            }

    suspend fun ModalSubmitInteractionCreateEvent.submitExpenseMemoModal() =
        interaction
            .message!!
            .embeds
            .first()
            .data
            .let {
                CreateExpenseRequest
                    .fromEmbedData(embedData = it)
                    .copyMemo(
                        memo = interaction.textInputs[MEMO_MODAL_MEMO_INPUT_ID]!!.value!!,
                    )
            }
            .let {
                interaction
                    .deferPublicMessageUpdate()
                    .edit(builder = it.toInteractionResponseModifyBuilder())
            }

    suspend fun ButtonInteractionCreateEvent.submitCreateExpense() =
        interaction
            .message
            .embeds
            .first()
            .data
            .let { CreateExpenseRequest.fromEmbedData(embedData = it) }
            .let { request ->
                interaction
                    .updatePublicMessage(builder = request.toProcessingMessageBuilder())
                    .edit {
                        runCatching { createExpenseUseCase.execute(createExpenseParam = request.toParam(messageId = interaction.message.id)) }
                            .onSuccess {
                                when (it) {
                                    is Either.Left -> {
                                        content = it.value.message
                                        embed {
                                            apply(request.toEmbedBuilder())
                                            color = Color(red = 255, green = 0, blue = 0)
                                        }
                                    }

                                    is Either.Right -> apply(CreateExpenseResponse.fromDto(createExpenseDto = it.value).toInteractionResponseModifyBuilder())
                                }
                            }
                            .onFailure {
                                log.error("Failed to send request to Kafka.", it)
                                apply(request.toInteractionResponseModifyBuilder())
                                content = "支出の登録の依頼を送れなかったっピ もう一度ボタンを押してっピ"
                            }
                    }
            }

    suspend fun ButtonInteractionCreateEvent.submitDeleteExpense() =
        interaction
            .message
            .embeds
            .first()
            .data
            .let { DeleteExpenseRequest.fromEmbedData(embedData = it) }
            .let { request ->
                interaction
                    .updatePublicMessage(builder = request.toProcessingMessageBuilder())
                    .edit {
                        runCatching { deleteExpenseUseCase.execute(createMessageId = request.createMessageId, deleteMessageId = interaction.message.id) }
                            .onSuccess { apply(DeleteExpenseResponse(createMessageId = it).toInteractionResponseModifyBuilder(channelId = discordBotConfig.channelId)) }
                            .onFailure {
                                log.error("Failed to send request to Kafka.", it)
                                apply(request.toInteractionResponseModifyBuilder(channelId = discordBotConfig.channelId))
                                content = "支出の削除の依頼を送れなかったっピ もう一度ボタンを押してっピ"
                            }
                    }
            }
}

data class CreateExpenseRequest(
    val amount: Int,
    val payer: String?,
    val category: String?,
    val year: Int?,
    val month: Int?,
    val day: Int?,
    val memo: String?,
) {
    companion object {
        private val DATE_FIELD_REGEX = Regex(pattern = """^(?:(\d+) 年 )?(?:(\d+) 月 )?(\d+) 日$""")

        fun from(interactionCommand: InteractionCommand): CreateExpenseRequest =
            listOf(CREATE_COMMAND_ARGUMENT_NAME_YEAR, CREATE_COMMAND_ARGUMENT_NAME_MONTH, CREATE_COMMAND_ARGUMENT_NAME_DAY)
                .map { interactionCommand.integers[it]?.toInt() }
                .also { (year, month, day) ->
                    require((year == null || month != null) && (month == null || day != null)) { "日付は日のみ、月日、年月日のいずれかで入力する必要がある。" }
                }
                .let { (year, month, day) ->
                    CreateExpenseRequest(
                        amount = interactionCommand.integers[CREATE_COMMAND_ARGUMENT_NAME_AMOUNT]!!.toInt(),
                        payer = null,
                        category = null,
                        year = year,
                        month = month,
                        day = day,
                        memo = null,
                    )
                }

        fun fromEmbedData(embedData: EmbedData): CreateExpenseRequest =
            embedData
                .fields
                .orEmpty()
                .associate { it.name to it.value }
                .let { fields ->
                    parseDate(dateField = fields[ExpenseFeature.EMBED_FIELD_KEY_LOCAL_DATE])
                        .let { (year, month, day) ->
                            CreateExpenseRequest(
                                amount = fields[ExpenseFeature.EMBED_FIELD_KEY_AMOUNT]!!.parseAmount().toInt(),
                                payer = fields[ExpenseFeature.EMBED_FIELD_KEY_PAYER],
                                category = fields[ExpenseFeature.EMBED_FIELD_KEY_CATEGORY],
                                year = year,
                                month = month,
                                day = day,
                                memo = fields[ExpenseFeature.EMBED_FIELD_KEY_MEMO],
                            )
                        }
                }

        private fun parseDate(dateField: String?): Triple<Int?, Int?, Int?> =
            dateField
                ?.let { requireNotNull(DATE_FIELD_REGEX.matchEntire(input = it)) { "日付の形式が不正: $it" }.destructured }
                ?.let { (year, month, day) -> Triple(first = year.toIntOrNull(), second = month.toIntOrNull(), third = day.toIntOrNull()) }
                ?: Triple(first = null, second = null, third = null)
    }

    fun copyMemo(memo: String): CreateExpenseRequest = copy(memo = memo)

    fun toInteractionResponseModifyBuilder(): InteractionResponseModifyBuilder.() -> Unit = {
        content = "支出の情報を入力してっピ"
        embed(builder = toEmbedBuilder())
        actionRow(builder = toPayerActionRowBuilder())
        actionRow(builder = toCategoryActionRowBuilder())
        actionRow(builder = toMemoActionRowBuilder())
        actionRow(builder = toSubmitActionRowBuilder(disabled = payer == null || category == null || memo == null))
    }

    fun toProcessingMessageBuilder(): MessageBuilder.() -> Unit = {
        content = "支出の登録を処理中っピ"
        embed(builder = toEmbedBuilder())
        actionRow(builder = toPayerActionRowBuilder())
        actionRow(builder = toCategoryActionRowBuilder())
        actionRow(builder = toMemoActionRowBuilder())
        actionRow(builder = toSubmitActionRowBuilder(disabled = true))
    }

    fun toEmbedBuilder(): EmbedBuilder.() -> Unit = {
        title = "入力情報だっピ"
        color = Color(red = 255, green = 255, blue = 50)
        field(name = ExpenseFeature.EMBED_FIELD_KEY_AMOUNT, inline = true, value = { amount.formatAmount() })
        payer?.let { field(name = ExpenseFeature.EMBED_FIELD_KEY_PAYER, inline = true, value = { it }) }
        category?.let { field(name = ExpenseFeature.EMBED_FIELD_KEY_CATEGORY, inline = true, value = { it }) }
        day?.let { field(name = ExpenseFeature.EMBED_FIELD_KEY_LOCAL_DATE, inline = true, value = { formatDate(year = year, month = month, day = it) }) }
        memo?.let { field(name = ExpenseFeature.EMBED_FIELD_KEY_MEMO, inline = true, value = { it }) }
    }

    private fun toPayerActionRowBuilder(): ActionRowBuilder.() -> Unit = {
        stringSelect(customId = ExpenseFeature.SELECT_PAYER_ID) {
            placeholder = ExpenseFeature.SELECT_PAYER_PLACEHOLDER
            option(label = Payer.GARA.label, value = Payer.GARA.name)
            option(label = Payer.YUKI.label, value = Payer.YUKI.name)
            option(label = Payer.DIRECT_DEBIT.label, value = Payer.DIRECT_DEBIT.name)
            disabled = payer != null
        }
    }

    private fun toCategoryActionRowBuilder(): ActionRowBuilder.() -> Unit = {
        stringSelect(customId = ExpenseFeature.SELECT_CATEGORY_ID) {
            placeholder = ExpenseFeature.SELECT_CATEGORY_PLACEHOLDER
            option(label = Category.RENT.label, value = Category.RENT.name)
            option(label = Category.UTILITIES.label, value = Category.UTILITIES.name)
            option(label = Category.FOOD.label, value = Category.FOOD.name)
            option(label = Category.DAILY_NEEDS.label, value = Category.DAILY_NEEDS.name)
            option(label = Category.HEALTHCARE.label, value = Category.HEALTHCARE.name)
            option(label = Category.ENTERTAINMENT.label, value = Category.ENTERTAINMENT.name)
            option(label = Category.TRANSPORTATION.label, value = Category.TRANSPORTATION.name)
            option(label = Category.TRAVEL.label, value = Category.TRAVEL.name)
            option(label = Category.OTHER.label, value = Category.OTHER.name)
            disabled = category != null
        }
    }

    private fun toMemoActionRowBuilder(): ActionRowBuilder.() -> Unit = {
        interactionButton(
            customId = ExpenseFeature.MEMO_BUTTON_ID,
            style = ButtonStyle.Secondary,
        ) {
            label = ExpenseFeature.BUTTON_LABEL_MEMO
            disabled = memo != null
        }
    }

    private fun toSubmitActionRowBuilder(disabled: Boolean): ActionRowBuilder.() -> Unit = {
        interactionButton(
            customId = ExpenseFeature.SUBMIT_BUTTON_ID,
            style = ButtonStyle.Primary,
        ) {
            label = ExpenseFeature.BUTTON_LABEL_SUBMIT_CREATE
            this.disabled = disabled
        }
    }

    fun toParam(messageId: Snowflake): CreateExpenseParam =
        CreateExpenseParam(
            messageId = messageId,
            amount = amount,
            payer = payer!!,
            category = category!!,
            year = year,
            month = month,
            day = day,
            memo = memo!!,
        )
}

data class CreateExpenseResponse(
    val amount: Int,
    val payer: String,
    val category: String,
    val localDate: LocalDate,
    val memo: String,
) {
    companion object {
        fun fromDto(createExpenseDto: CreateExpenseDto): CreateExpenseResponse =
            CreateExpenseResponse(
                amount = createExpenseDto.amount,
                payer = createExpenseDto.payer,
                category = createExpenseDto.category,
                localDate = createExpenseDto.localDate,
                memo = createExpenseDto.memo,
            )
    }

    fun toInteractionResponseModifyBuilder(): InteractionResponseModifyBuilder.() -> Unit = {
        content = "支出の登録を受け付けたっピ 結果は後で知らせるっピ"
        embed(builder = toEmbedBuilder())
        actionRow {
            stringSelect(customId = ExpenseFeature.SELECT_PAYER_ID) {
                placeholder = ExpenseFeature.SELECT_PAYER_PLACEHOLDER
                option(label = Payer.GARA.label, value = Payer.GARA.name)
                option(label = Payer.YUKI.label, value = Payer.YUKI.name)
                option(label = Payer.DIRECT_DEBIT.label, value = Payer.DIRECT_DEBIT.name)
                disabled = true
            }
        }
        actionRow {
            stringSelect(customId = ExpenseFeature.SELECT_CATEGORY_ID) {
                placeholder = ExpenseFeature.SELECT_CATEGORY_PLACEHOLDER
                option(label = Category.RENT.label, value = Category.RENT.name)
                option(label = Category.UTILITIES.label, value = Category.UTILITIES.name)
                option(label = Category.FOOD.label, value = Category.FOOD.name)
                option(label = Category.DAILY_NEEDS.label, value = Category.DAILY_NEEDS.name)
                option(label = Category.HEALTHCARE.label, value = Category.HEALTHCARE.name)
                option(label = Category.ENTERTAINMENT.label, value = Category.ENTERTAINMENT.name)
                option(label = Category.TRANSPORTATION.label, value = Category.TRANSPORTATION.name)
                option(label = Category.TRAVEL.label, value = Category.TRAVEL.name)
                option(label = Category.OTHER.label, value = Category.OTHER.name)
                disabled = true
            }
        }
        actionRow {
            interactionButton(
                customId = ExpenseFeature.MEMO_BUTTON_ID,
                style = ButtonStyle.Secondary,
            ) {
                label = ExpenseFeature.BUTTON_LABEL_MEMO
                disabled = true
            }
        }
        actionRow {
            interactionButton(
                customId = ExpenseFeature.SUBMIT_BUTTON_ID,
                style = ButtonStyle.Primary,
            ) {
                label = ExpenseFeature.BUTTON_LABEL_SUBMIT_CREATE
                disabled = true
            }
        }
    }

    fun toEmbedBuilder(): EmbedBuilder.() -> Unit = {
        title = "入力情報だっピ"
        color = Color(red = 0, green = 255, blue = 0)
        field(name = ExpenseFeature.EMBED_FIELD_KEY_AMOUNT, inline = true, value = { amount.formatAmount() })
        field(name = ExpenseFeature.EMBED_FIELD_KEY_PAYER, inline = true, value = { payer })
        field(name = ExpenseFeature.EMBED_FIELD_KEY_CATEGORY, inline = true, value = { category })
        field(name = ExpenseFeature.EMBED_FIELD_KEY_LOCAL_DATE, inline = true, value = { localDate.formatDate() })
        field(name = ExpenseFeature.EMBED_FIELD_KEY_MEMO, inline = true, value = { memo })
    }
}

enum class Payer(
    val label: String,
) {
    GARA(label = "gara"),
    YUKI(label = "yuki"),
    DIRECT_DEBIT(label = "引き落とし"),
}

enum class Category(
    val label: String,
) {
    RENT(label = "家賃"),
    UTILITIES(label = "公共料金"),
    FOOD(label = "食費"),
    DAILY_NEEDS(label = "日用品"),
    HEALTHCARE(label = "医療費"),
    ENTERTAINMENT(label = "娯楽費"),
    TRANSPORTATION(label = "交通費"),
    TRAVEL(label = "旅費"),
    OTHER(label = "その他"),
}

data class DeleteExpenseRequest(
    val createMessageId: Snowflake,
) {
    companion object {
        fun fromEmbedData(embedData: EmbedData): DeleteExpenseRequest =
            embedData
                .fields
                .orEmpty()
                .associate { it.name to it.value }
                .let {
                    DeleteExpenseRequest(
                        createMessageId = Snowflake(value = it[ExpenseFeature.EMBED_FIELD_KEY_CREATE_EXPENSE_MESSAGE_ID]!!),
                    )
                }
    }

    fun toInteractionResponseModifyBuilder(channelId: String): InteractionResponseModifyBuilder.() -> Unit = {
        content = "削除する支出は https://discord.com/channels/889318150615744523/$channelId/$createMessageId で間違いないっピか？"
        embed(builder = toEmbedBuilder())
        actionRow(builder = toSubmitActionRowBuilder(disabled = false))
    }

    fun toProcessingMessageBuilder(): MessageBuilder.() -> Unit = {
        content = "支出の削除を処理中っピ"
        embed(builder = toEmbedBuilder())
        actionRow(builder = toSubmitActionRowBuilder(disabled = true))
    }

    private fun toEmbedBuilder(): EmbedBuilder.() -> Unit = {
        title = "入力情報だっピ"
        color = Color(red = 255, green = 255, blue = 50)
        field(name = ExpenseFeature.EMBED_FIELD_KEY_CREATE_EXPENSE_MESSAGE_ID, inline = true, value = { createMessageId.value.toString() })
    }

    private fun toSubmitActionRowBuilder(disabled: Boolean): ActionRowBuilder.() -> Unit = {
        interactionButton(
            customId = ExpenseFeature.DELETE_BUTTON_ID,
            style = ButtonStyle.Danger,
        ) {
            label = ExpenseFeature.DELETE_BUTTON_LABEL
            this.disabled = disabled
        }
    }
}

data class DeleteExpenseResponse(
    val createMessageId: Snowflake,
) {
    fun toInteractionResponseModifyBuilder(channelId: String): InteractionResponseModifyBuilder.() -> Unit = {
        content = "https://discord.com/channels/889318150615744523/$channelId/$createMessageId の支出の削除を受け付けたっピ 結果は後で知らせるっピ"
        embed {
            title = "入力情報だっピ"
            color = Color(red = 0, green = 255, blue = 0)
            field(name = ExpenseFeature.EMBED_FIELD_KEY_CREATE_EXPENSE_MESSAGE_ID, inline = true, value = { createMessageId.value.toString() })
        }
        actionRow {
            interactionButton(
                customId = ExpenseFeature.DELETE_BUTTON_ID,
                style = ButtonStyle.Danger,
            ) {
                label = ExpenseFeature.DELETE_BUTTON_LABEL
                disabled = true
            }
        }
    }
}
