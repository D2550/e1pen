package com.dsh.e1pen.ai

data class Lang(val code: String, val label: String)

object Langs {
    val all = listOf(
        Lang("zh", "中文"),
        Lang("en", "English"),
        Lang("ja", "日本語"),
        Lang("ko", "한국어")
    )

    fun label(code: String): String = all.firstOrNull { it.code == code }?.label ?: code
}

interface Translator : AutoCloseable {
    suspend fun translate(text: String, from: String, to: String): String
}
