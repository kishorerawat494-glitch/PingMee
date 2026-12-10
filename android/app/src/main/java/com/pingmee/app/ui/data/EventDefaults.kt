package com.pingmee.app.ui.data

/** Defaults apply only to a new draft, never to an already saved occasion. */
internal object EventDefaults {
    fun repeatFor(kind: String): String = if (kind == "Birthday") "Yearly" else "Once"

    fun repeatAfterKindChange(kind: String, currentRepeat: String, editingSavedEvent: Boolean): String =
        if (editingSavedEvent) currentRepeat else repeatFor(kind)
}
