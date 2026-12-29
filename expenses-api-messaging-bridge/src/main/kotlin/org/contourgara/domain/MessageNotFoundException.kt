package org.contourgara.domain

class MessageNotFoundException(override val message: String) : RuntimeException(message)
