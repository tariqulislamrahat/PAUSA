package com.scratch.pausa.domain.model

data class SessionRecord(
    val id: String,
    val startWallMs: Long,
    val endWallMs: Long,
    val durationMinutes: Int,
    val protectedAppIds: List<String>,
    val status: String,
    val completedNaturally: Boolean
)
