package com.simplesubscriptionmanager.network

/** The two public responses returned by the preset API. */
data class PresetVersionResponse(val version: Long)

/** 価格はJSONから読み取った後の内部最小通貨単位（JPYは円、USDはセント）で保持する。 */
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
