data class AppVersion(val name: String, val code: Int)

object BuildConfiguration {
    fun resolveVersion(
        environment: Map<String, String>,
        properties: Map<String, String>,
    ): AppVersion {
        if (environment["GITHUB_ACTIONS"] == "true") {
            val major = requireUnsignedInteger(environment, "VERSION_MAJOR")
            val minor = requireUnsignedInteger(environment, "VERSION_MINOR")
            val runNumber = requirePositiveInteger(environment, "GITHUB_RUN_NUMBER")
            return AppVersion(name = "$major.$minor.$runNumber", code = runNumber.toInt())
        }

        val name = properties["localVersionName"]?.takeIf(String::isNotBlank) ?: "0.1"
        val code = properties["localVersionCode"]?.toIntOrNull()
            ?: if (properties.containsKey("localVersionCode")) {
                throw IllegalArgumentException("localVersionCode must be a positive integer")
            } else {
                1
            }
        require(code > 0) { "localVersionCode must be a positive integer" }
        return AppVersion(name = name, code = code)
    }

    fun requireProductionUrl(productionUrl: String, stagingUrl: String) {
        requireStagingUrl(stagingUrl)
        require(productionUrl.isNotBlank()) { "PRODUCTION_API_BASE_URL is required" }
        require(productionUrl.startsWith("https://")) { "PRODUCTION_API_BASE_URL must use HTTPS" }
        require(productionUrl.trimEnd('/') != stagingUrl.trimEnd('/')) {
            "PRODUCTION_API_BASE_URL must differ from STAGING_API_BASE_URL"
        }
    }

    fun requireStagingUrl(stagingUrl: String) {
        require(stagingUrl.startsWith("https://")) { "STAGING_API_BASE_URL must use HTTPS" }
    }

    private fun requireUnsignedInteger(environment: Map<String, String>, name: String): String {
        val value = environment[name]
        require(!value.isNullOrBlank() && value.all(Char::isDigit)) { "$name must be an unsigned integer" }
        return value
    }

    private fun requirePositiveInteger(environment: Map<String, String>, name: String): String {
        val value = requireUnsignedInteger(environment, name)
        require(value.toLongOrNull() in 1..Int.MAX_VALUE.toLong()) {
            "$name must be between 1 and ${Int.MAX_VALUE}"
        }
        return value
    }
}
