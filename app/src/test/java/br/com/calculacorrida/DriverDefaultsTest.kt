package br.com.calculacorrida
import org.junit.Assert.*
import org.junit.Test

class DriverDefaultsTest {
    @Test fun freshInstallMatchesBothScreensWithoutSharingGoalKeys() {
        val p=DriverDefaults.missing(emptyMap<String,Any>())
        assertEquals(1.65f,p["min_per_km"]);assertEquals(45f,p["min_per_hour"]);assertEquals(1.50f,p["cost_per_km"])
        assertEquals(1.10f,p["bad_per_km"]);assertEquals(1.54f,p["good_per_km"])
        assertEquals(30f,p["bad_per_hour"]);assertEquals(44f,p["good_per_hour"])
        assertEquals(4.60f,p["min_rating"]);assertEquals(4.65f,p["good_rating"])
        assertEquals(0f,p["min_fare"]);assertEquals(0f,p["min_profit"])
        assertEquals(true,p["show_rating"]);assertEquals(true,p["show_time"])
        assertEquals(false,p["voice_enabled"]);assertEquals(false,p["show_profit"])
        assertEquals("Vixe não dá",p["label_bad"]);assertEquals("Será?",p["label_review"]);assertEquals("Bora carai",p["label_good"])
    }
    @Test fun migrationRetainsExistingUserChoicesAndLegacyClassification() {
        val existing=mapOf("min_per_km" to 2.4f,"min_per_hour" to 67f,"voice_enabled" to true,"label_good" to "Minha faixa","good_per_hour" to 88f)
        val patch=DriverDefaults.missing(existing)
        assertFalse(patch.containsKey("min_per_km"));assertFalse(patch.containsKey("voice_enabled"));assertFalse(patch.containsKey("label_good"));assertFalse(patch.containsKey("good_per_hour"))
        assertEquals(2.4f,patch["good_per_km"]);assertEquals(67f,patch["bad_per_hour"])
        val merged=existing+patch
        assertTrue(DriverDefaults.missing(merged).isEmpty())
        val changed=merged+("min_per_km" to 3f)+("min_per_hour" to 100f)
        assertEquals(2.4f,changed["good_per_km"]);assertEquals(67f,changed["bad_per_hour"])
    }
}
