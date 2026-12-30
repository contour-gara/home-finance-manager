package org.contourgara.domain

interface MessageClient {
    suspend fun replySuccessCreateExpense(messageId: MessageId, expenseId: ExpenseId, expenseEventId: ExpenseEventId)
    suspend fun replySuccessDeleteExpense(messageId: MessageId, expenseId: ExpenseId, expenseEventId: ExpenseEventId)
    suspend fun replyFailureCreateExpense(messageId: MessageId, reason: String)
    suspend fun replyFailureDeleteExpense(messageId: MessageId, reason: String)
    suspend fun postCanceledCreateExpense(expenseId: ExpenseId, expense: Expense)
}
