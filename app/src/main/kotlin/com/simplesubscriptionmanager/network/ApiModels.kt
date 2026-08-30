package com.simplesubscriptionmanager.network

/** The two public responses returned by the preset API. */
data class PresetVersionResponse(val version: Long)

data class PresetPayload(
    val serviceId: String,
    val serviceName: String,
    val planId: String,
    val planName: String,
    val category: String,
    val monthlyPrice: Long?,
    val annualPrice: Long?,
    val currency: String,
)

data class PresetsResponse(
    val version: Long,
    val presets: List<PresetPayload>,
)

interface PresetApi {
    suspend fun getPresetVersion(): PresetVersionResponse
    suspend fun getPresets(): PresetsResponse
}

enum class ApiFailureKind {
    AUTHENTICATION,
    HTTP,
    INVALID_RESPONSE,
    TRANSPORT,
}

class PresetApiException(
    val kind: ApiFailureKind,
    message: String,
    cause: Throwable? = null,
) : Exception(message, cause)
