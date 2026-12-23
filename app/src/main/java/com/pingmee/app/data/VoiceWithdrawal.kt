package com.pingmee.app.data

import java.util.UUID

internal data class VoiceWithdrawal(
    val id: UUID,
    val owner: String?,
    val atMillis: Long,
    val notice: Int,
    val build: Int,
) {
    fun encode() = listOf("VOICE_AI_WITHDRAWN", id, owner.orEmpty(), atMillis, notice, build).joinToString("|")

    companion object {
        fun withoutOwner(records: Set<String>, owner: String): Set<String> {
            require(owner.isNotBlank() && owner != GUEST_OWNER)
            return records.filterNotTo(mutableSetOf()) { it.split('|').getOrNull(2) == owner }
        }

        fun transition(previous: Boolean, granted: Boolean, owner: String?, at: Long, notice: Int, build: Int) =
            if (previous && !granted) VoiceWithdrawal(UUID.randomUUID(), owner, at, notice, build) else null

        fun next(records: Set<String>, owner: String): VoiceWithdrawal? = records.asSequence()
            .map { it.split('|') }
            .filter { it.size == 6 && it[0] == "VOICE_AI_WITHDRAWN" && it[2].isNotEmpty() && it[2] == owner }
            .mapNotNull {
                runCatching {
                    VoiceWithdrawal(UUID.fromString(it[1]), owner, it[3].toLong(), it[4].toInt(), it[5].toInt())
                }.getOrNull()
            }
            .minByOrNull { it.atMillis }
    }
}
