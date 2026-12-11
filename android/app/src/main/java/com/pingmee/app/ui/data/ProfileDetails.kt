package com.pingmee.app.ui.data

import org.json.JSONObject
import java.util.Locale

data class ProfileDetails(
    val displayName: String = "",
    val phone: String = "",
    val country: String = "",
    val region: String = "",
    val contactEmail: String = "",
    val languageTag: String = ""
) {
    fun toJson() = JSONObject().put("name", displayName.trim()).put("phone", phone.trim())
        .put("country", country.trim().uppercase(Locale.ROOT)).put("region", region.trim())
        .put("contactEmail", contactEmail.trim()).put("languageTag", languageTag.trim())

    companion object {
        fun fromJson(json: JSONObject?) = ProfileDetails(
            json?.optString("name").orEmpty(),
            json?.optString("phone").orEmpty(),
            json?.optString("country").orEmpty(),
            json?.optString("region").orEmpty(),
            json?.optString("contactEmail").orEmpty(),
            json?.optString("languageTag").orEmpty()
        )
    }
}
