package com.pingmee.app.ui.utilities

/**
 * Converts loose list text without cutting off items. Consecutive digits around commas
 * in Western (1,200) or Indian (1,23,456) grouping are kept together.
 */
internal fun splitChecklistItems(text: String): List<String> =
    text.split(ChecklistSeparator).map(String::trim).filter(String::isNotEmpty)

private val ChecklistSeparator = Regex("""\r\n|[\r\n]|(?<!\p{Nd})[,，]|[,，](?!(?:\p{Nd}{2}[,，])*\p{Nd}{3}(?!\p{Nd}))""")
