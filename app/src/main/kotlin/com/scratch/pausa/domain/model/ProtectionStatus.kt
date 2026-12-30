package com.scratch.pausa.domain.model

enum class ProtectionStatusType {
    READY,
    ACTIVE,
    PERMISSION_REQUIRED,
    SERVICE_UNAVAILABLE,
    SESSION_COMPLETED,
    PARTIALLY_AVAILABLE
}

data class ProtectionStatus(
    val type: ProtectionStatusType,
    val label: String,
    val detail: String
)
