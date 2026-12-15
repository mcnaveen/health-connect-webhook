package com.hcwebhook.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The names in the intent API (the "types" extra and the Tasker plugin bundle) are the data
 * type names in lower case. Other apps and saved automations use them. If this test fails,
 * you renamed or removed a type: keep the old name working, or this breaks their automations.
 * Adding a new type is fine: add its name here.
 */
class IntentApiNamesTest {
    private val published = listOf(
        "steps",
        "sleep",
        "heart_rate",
        "heart_rate_variability",
        "distance",
        "active_calories",
        "total_calories",
        "weight",
        "height",
        "blood_pressure",
        "blood_glucose",
        "oxygen_saturation",
        "body_temperature",
        "skin_temperature",
        "respiratory_rate",
        "resting_heart_rate",
        "exercise",
        "hydration",
        "nutrition",
        "basal_metabolic_rate",
        "body_fat",
        "lean_body_mass",
        "body_water_mass",
        "vo2_max",
        "bone_mass",
        "menstruation_flow",
        "menstruation_period",
        "intermenstrual_bleeding",
        "ovulation_test",
        "cervical_mucus",
        "sexual_activity",
        "basal_body_temperature",
        "mindfulness",
    )

    @Test
    fun everyPublishedNameStillParses() {
        published.forEach { name ->
            assertTrue("Intent API name no longer works: $name", SyncTrigger.parseType(name) != null)
        }
    }

    @Test
    fun apiNamesRoundTrip() {
        HealthDataType.entries.forEach { type ->
            assertEquals(type, SyncTrigger.parseType(SyncTrigger.apiName(type)))
        }
    }

    @Test
    fun noTypeIsMissingFromThePublishedList() {
        val missing = HealthDataType.entries.map(SyncTrigger::apiName) - published.toSet()
        assertTrue("Add new type names to the published list and to docs/api-reference.md: $missing", missing.isEmpty())
    }
}
