package com.pingmee.app.ui.utilities

/**
 * Converts loose list text without cutting off items. Consecutive digits around a comma
 * followed by a three-digit group are kept together (for example "rice 1,200 g").
 */
internal fun splitChecklistItems(text: String): List<String> =
    text.split(ChecklistSeparator).map(String::trim).filter(String::isNotEmpty)

private val ChecklistSeparator = Regex("""\r\n|[\r\n]|(?<!\p{Nd})[,，]|[,，](?!\p{Nd}{3}(?!\p{Nd}))""")
