package com.pingmee.app.ui.data

/** Birthday/anniversary always recur. Other saved occasions keep their chosen rule. */
internal object EventDefaults {
    fun requiresYearly(kind: String): Boolean = kind == "Birthday" || kind == "Anniversary"
    fun repeatFor(kind: String): String = if (requiresYearly(kind)) "Yearly" else "Once"

    fun repeatAfterKindChange(kind: String, currentRepeat: String, editingSavedEvent: Boolean): String =
        if (requiresYearly(kind)) "Yearly" else if (editingSavedEvent) currentRepeat else repeatFor(kind)
}
