package org.contourgara.domain

interface MessageClient {
    fun replySuccessCreateExpense(messageId: MessageId, expenseId: ExpenseId, expenseEventId: ExpenseEventId)
    fun replySuccessDeleteExpense(messageId: MessageId, expenseId: ExpenseId, expenseEventId: ExpenseEventId)
    fun replyFailureCreateExpense(messageId: MessageId, reason: String)
    fun replyFailureDeleteExpense(messageId: MessageId, reason: String)
    fun postCanceledCreateExpense(expenseId: ExpenseId, expense: Expense)
}
