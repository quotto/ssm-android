import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class BuildConfigurationTest {
    @Test
    fun `local build keeps static defaults`() {
        val version = BuildConfiguration.resolveVersion(emptyMap(), emptyMap())

        assertEquals("0.1", version.name)
        assertEquals(1, version.code)
    }

    @Test
    fun `local build accepts explicit static version`() {
        val version = BuildConfiguration.resolveVersion(
            environment = emptyMap(),
            properties = mapOf("localVersionName" to "2.3.4", "localVersionCode" to "42"),
        )

        assertEquals("2.3.4", version.name)
        assertEquals(42, version.code)
    }

    @Test
    fun `CI build composes semantic version from repository variables and run number`() {
        val version = BuildConfiguration.resolveVersion(
            environment = mapOf(
                "GITHUB_ACTIONS" to "true",
                "VERSION_MAJOR" to "1",
                "VERSION_MINOR" to "7",
                "GITHUB_RUN_NUMBER" to "123",
            ),
            properties = emptyMap(),
        )

        assertEquals("1.7.123", version.name)
        assertEquals(123, version.code)
    }

    @Test
    fun `CI build rejects missing or invalid version inputs`() {
        assertThrows(IllegalArgumentException::class.java) {
            BuildConfiguration.resolveVersion(
                environment = mapOf("GITHUB_ACTIONS" to "true", "VERSION_MAJOR" to "0"),
                properties = emptyMap(),
            )
        }
        assertThrows(IllegalArgumentException::class.java) {
            BuildConfiguration.resolveVersion(
                environment = mapOf(
                    "GITHUB_ACTIONS" to "true",
                    "VERSION_MAJOR" to "0",
                    "VERSION_MINOR" to "one",
                    "GITHUB_RUN_NUMBER" to "2",
                ),
                properties = emptyMap(),
            )
        }
    }

    @Test
    fun `production URL must be HTTPS and differ from staging`() {
        BuildConfiguration.requireProductionUrl(
            productionUrl = "https://ssm.example.com",
            stagingUrl = "https://ssm-stg.example.com",
        )

        assertThrows(IllegalArgumentException::class.java) {
            BuildConfiguration.requireProductionUrl("", "https://ssm-stg.example.com")
        }
        assertThrows(IllegalArgumentException::class.java) {
            BuildConfiguration.requireProductionUrl(
                "https://ssm-stg.example.com",
                "https://ssm-stg.example.com",
            )
        }
        assertThrows(IllegalArgumentException::class.java) {
            BuildConfiguration.requireProductionUrl(
                "http://ssm.example.com",
                "https://ssm-stg.example.com",
            )
        }
        assertThrows(IllegalArgumentException::class.java) {
            BuildConfiguration.requireStagingUrl("http://ssm-stg.example.com")
        }
    }
}
