package org.contourgara.domain

data class ExpenseEvent(
    val expenseEventId: ExpenseEventId,
    val expenseId: ExpenseId,
    val eventCategory: EventCategory,
) {
    fun delete(deleteEventId: ExpenseEventId): ExpenseEvent =
        also {
            require(this.expenseEventId < deleteEventId) { "deleteEventId must be greater than expenseEventId: deleteEventId = ${deleteEventId.value}, expenseEventId = ${expenseEventId.value}" }
            require(eventCategory == EventCategory.CREATE) { "eventCategory must be CREATE: eventCategory = $eventCategory" }
        }
            .copy(
                expenseEventId = deleteEventId,
                eventCategory = EventCategory.DELETE,
            )
}
