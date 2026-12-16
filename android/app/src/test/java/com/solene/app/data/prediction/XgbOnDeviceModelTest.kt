package com.solene.app.data.prediction

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.double
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class XgbOnDeviceModelTest {

    /** Same fixture the JS runtime is checked against in test/prediction-xgboost.spec.js. */
    private val reference = Json.parseToJsonElement(
        File("../../test/fixtures/xgboost-reference.json").readText()
    ).jsonObject

    @Test
    fun matchesThePythonReference() {
        val model = TestModels.load("cycle_length")
        val cases = reference.getValue("cycleLength").jsonObject.getValue("cases").jsonArray
        for (case in cases) {
            val entry = case.jsonObject
            val features = entry.getValue("features").jsonObject
                .mapValues { it.value.jsonPrimitive.doubleOrNull }
            val expected = entry.getValue("expected").jsonPrimitive.double
            assertEquals(
                "cycleLength / ${entry["label"]}",
                expected,
                model.rawMargin(features),
                1e-6,
            )
        }
    }

    @Test
    fun readsTheHeldOutErrorFromTheMetadata() {
        assertNotNull(TestModels.load("cycle_length").rmse)
    }

    @Test
    fun predictRoutesMissingFeaturesDownMissingBranchesWithoutDefaultFill() {
        val model = TestModels.load("cycle_length")
        val partial = mapOf("LengthofCycle" to 38.0, "MeanCycleLength" to 38.0)
        assertEquals(model.rawMargin(partial), model.predict(partial), 1e-6)
    }

    @Test
    fun extremeFeatureValuesStayFinite() {
        val model = TestModels.load("cycle_length")
        val cases = listOf(
            emptyMap<String, Double?>(),
            mapOf("LengthofCycle" to Double.NaN, "MeanCycleLength" to Double.POSITIVE_INFINITY),
            mapOf("LengthofCycle" to -1.0, "MeanCycleLength" to 1.0e9, "LengthofMenses" to 0.0),
            mapOf("LengthofCycle" to Double.NEGATIVE_INFINITY),
        )
        for (features in cases) {
            assertTrue(model.rawMargin(features).isFinite())
            assertTrue(model.predict(features).isFinite())
        }
    }
}
