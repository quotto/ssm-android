import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class ProductionBuildConfigurationTest {
    @Test
    fun `CI version is derived from release variables and run number`() {
        assertEquals(
            AppVersion(name = "1.4.27", code = 27),
            BuildConfiguration.resolveVersion(
                environment = mapOf(
                    "GITHUB_ACTIONS" to "true",
                    "VERSION_MAJOR" to "1",
                    "VERSION_MINOR" to "4",
                    "GITHUB_RUN_NUMBER" to "27",
                ),
                properties = emptyMap(),
            ),
        )
    }

    @Test
    fun `CI version rejects missing or unsafe values`() {
        assertThrows(IllegalArgumentException::class.java) {
            BuildConfiguration.resolveVersion(
                environment = mapOf("GITHUB_ACTIONS" to "true"),
                properties = emptyMap(),
            )
        }
        assertThrows(IllegalArgumentException::class.java) {
            BuildConfiguration.resolveVersion(
                environment = mapOf(
                    "GITHUB_ACTIONS" to "true",
                    "VERSION_MAJOR" to "1",
                    "VERSION_MINOR" to "4",
                    "GITHUB_RUN_NUMBER" to "0",
                ),
                properties = emptyMap(),
            )
        }
    }

    @Test
    fun `production URL must be HTTPS and different from staging`() {
        BuildConfiguration.requireProductionUrl(
            productionUrl = "https://ssm.example.net",
            stagingUrl = "https://ssm-stg.example.net",
        )

        assertThrows(IllegalArgumentException::class.java) {
            BuildConfiguration.requireProductionUrl("", "https://ssm-stg.example.net")
        }
        assertThrows(IllegalArgumentException::class.java) {
            BuildConfiguration.requireProductionUrl(
                "http://ssm.example.net",
                "https://ssm-stg.example.net",
            )
        }
        assertThrows(IllegalArgumentException::class.java) {
            BuildConfiguration.requireProductionUrl(
                "https://user:password@ssm.example.net",
                "https://ssm-stg.example.net",
            )
        }
        assertThrows(IllegalArgumentException::class.java) {
            BuildConfiguration.requireProductionUrl(
                "https://ssm-stg.example.net/",
                "https://ssm-stg.example.net",
            )
        }
    }

    @Test
    fun `firebase application id must match production package`() {
        BuildConfiguration.requireFirebaseApplicationId(
            actualApplicationId = "com.simplesubscriptionmanager",
            expectedApplicationId = "com.simplesubscriptionmanager",
        )

        assertThrows(IllegalArgumentException::class.java) {
            BuildConfiguration.requireFirebaseApplicationId(
                actualApplicationId = "com.simplesubscriptionmanager.staging",
                expectedApplicationId = "com.simplesubscriptionmanager",
            )
        }
    }
}
