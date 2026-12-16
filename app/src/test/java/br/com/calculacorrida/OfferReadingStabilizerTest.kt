package br.com.calculacorrida

import org.junit.Assert.*
import org.junit.Test

class OfferReadingStabilizerTest {
    private val text = OfferReadingStabilizer.Source.TEXT
    private val image = OfferReadingStabilizer.Source.IMAGE
    private fun offer(fare: Double = 35.0, km: Double = 10.0, minutes: Double = 30.0) =
        OfferTextParser.ParsedOffer(fare, 1.0, km - 1, minutes, "4.90")

    @Test fun repeatedPollingOfOneSnapshotIsNotIndependentConfirmation() {
        val reader = OfferReadingStabilizer()
        assertNull(reader.observe("uber", 1, offer(), text, 100, 100))
        assertNull(reader.observe("uber", 1, offer(), text, 100, 700))
        assertNotNull(reader.observe("uber", 1, offer(), text, 800, 800))
        assertNull(reader.observe("uber", 1, offer(), text, 1100, 1100))
    }

    @Test fun changingDigitsMustSettleBeforeReplacingAnOfferInAllApps() {
        for (pkg in listOf("com.ubercab.driver", "com.app99.driver", "sinet.startup.inDriver", "br.com.ifood.driver.app")) {
            val reader = OfferReadingStabilizer()
            reader.observe(pkg, 1, offer(), text, 100, 100)
            assertNotNull(reader.observe(pkg, 1, offer(), text, 400, 400))
            assertNull(reader.observe(pkg, 1, offer(minutes = 3.0), text, 700, 700))
            assertNull(reader.observe(pkg, 1, offer(), text, 1000, 1000))
            assertNull(reader.observe(pkg, 1, offer(km = 100.0), text, 1300, 1300))
            assertNull(reader.observe(pkg, 1, offer(), text, 1600, 1600))
            assertNull(reader.observe(pkg, 1, offer(40.0), text, 1900, 1900))
            assertEquals(40.0, reader.observe(pkg, 1, offer(40.0), text, 2200, 2200)!!.fare, 0.0)
        }
    }

    @Test fun oldImageCannotOverwriteNewerTextAndTextWinsWhileFresh() {
        val reader = OfferReadingStabilizer()
        reader.observe("uber", 1, offer(), text, 1000, 1000)
        assertNotNull(reader.observe("uber", 1, offer(), text, 1400, 1400))
        assertNull(reader.observe("uber", 1, offer(80.0), image, 900, 1600))
        assertNull(reader.observe("uber", 1, offer(80.0), image, 1700, 1900))
        assertNull(reader.observe("uber", 1, offer(80.0), image, 2400, 2500))
        assertNull(reader.observe("uber", 1, offer(80.0), image, 3100, 3200))
        assertEquals(80.0, reader.observe("uber", 1, offer(80.0), image, 3800, 3900)!!.fare, 0.0)
    }

    @Test fun imageOnlyOffersStillPublishAndDoNotCombineRotationsOrWindows() {
        val reader = OfferReadingStabilizer()
        assertNull(reader.observe("99", 7, offer(), image, 100, 200))
        assertEquals(7, reader.pendingImageWindow("99", 300))
        assertNull(reader.observe("99", 7, offer(), image, 100, 500))
        assertNull(reader.observe("99", 8, offer(), image, 800, 900))
        assertNotNull(reader.observe("99", 8, offer(), image, 1500, 1600))
        assertNull(reader.pendingImageWindow("99", 1700))
    }

    @Test fun metadataAndPickupSplitDoNotDuplicateFinancialCalculations() {
        val reader = OfferReadingStabilizer()
        reader.observe("uber", 1, offer(), text, 100, 100)
        assertNotNull(reader.observe("uber", 1, offer(), text, 400, 400))
        val richer = offer().copy(pickupKm = 2.0, tripKm = 8.0, passengerRating = "4,90",
            pickupAddress = "Rua A", destinationAddress = "Rua B", pickupMinutes = 5.0)
        assertNull(reader.observe("uber", 1, richer, text, 700, 700))
        assertNull(reader.observe("uber", 1, richer, text, 1000, 1000))
    }

    @Test fun appsAreIndependentAndClearingForgetsAClosedOffer() {
        val reader = OfferReadingStabilizer()
        reader.observe("uber", 1, offer(), text, 100, 100)
        reader.observe("99", 2, offer(40.0), image, 100, 100)
        assertNotNull(reader.observe("uber", 1, offer(), text, 400, 400))
        assertNotNull(reader.observe("99", 2, offer(40.0), image, 800, 800))
        reader.clear("uber")
        assertNull(reader.observe("uber", 1, offer(), text, 1100, 1100))
        assertNotNull(reader.observe("uber", 1, offer(), text, 1400, 1400))
        assertNull(reader.observe("99", 2, offer(40.0), image, 1500, 1500))
        reader.clear()
        assertNull(reader.observe("99", 2, offer(40.0), image, 1800, 1800))
    }

    @Test fun staleFramesAndLongGapsCannotConfirmANewValue() {
        val reader = OfferReadingStabilizer()
        assertNull(reader.observe("uber", 1, offer(), text, 100, 3000))
        assertNull(reader.observe("uber", 1, offer(), text, 3100, 3000))
        assertNull(reader.observe("uber", 1, offer(), text, 3100, 3100))
        assertNull(reader.observe("uber", 1, offer(), text, 6100, 6100))
        assertNotNull(reader.observe("uber", 1, offer(), text, 6400, 6400))
    }
    @Test fun partialChangedFareNeedsIndependentEvidenceAndNeverPublishesAnAmount() {
        val reader = OfferReadingStabilizer()
        reader.observe("uber", 1, offer(), text, 100, 100)
        reader.observe("uber", 1, offer(), text, 400, 400)
        assertFalse(reader.confirmsChangedFare("uber", 1, 80.0, image, 200, 800))
        assertFalse(reader.confirmsChangedFare("uber", 1, 80.0, image, 800, 900))
        assertFalse(reader.confirmsChangedFare("uber", 1, 80.0, text, 800, 800))
        assertFalse(reader.confirmsChangedFare("uber", 1, 80.0, text, 800, 1100))
        // A complete original offer breaks a suspected fare change.
        assertNull(reader.observe("uber", 1, offer(), text, 1200, 1200))
        assertFalse(reader.confirmsChangedFare("uber", 1, 80.0, text, 1500, 1500))
        assertTrue(reader.confirmsChangedFare("uber", 1, 80.0, text, 1800, 1800))
        reader.clear("uber")
        assertNull(reader.observe("uber", 1, offer(80.0), text, 2100, 2100))
        assertNotNull(reader.observe("uber", 1, offer(80.0), text, 2400, 2400))
    }

    @Test fun laterPassengerRatingIsConfirmedWithoutChangingTheFinancialIdentity() {
        val reader = OfferReadingStabilizer()
        val initial = offer().copy(passengerRating = null)
        reader.observe("uber", 1, initial, text, 100, 100)
        reader.observe("uber", 1, initial, text, 400, 400)
        val rated = initial.copy(passengerRating = "4.40")
        assertNull(reader.observe("uber", 1, rated, text, 700, 700))
        val confirmed = reader.observe("uber", 1, rated, text, 1000, 1000)!!
        assertEquals(OfferReadingStabilizer.financialKey(initial), OfferReadingStabilizer.financialKey(confirmed))
        assertEquals(Rating.BAD, TripCalculator.calculate(confirmed.fare, confirmed.pickupKm,
            confirmed.tripKm, confirmed.minutes, passengerRating = confirmed.passengerRating!!.toDouble())!!.rating)
    }

    @Test fun measuredSlowOcrCanConfirmButExpiredImagesStillCannotPublish() {
        val reader = OfferReadingStabilizer()
        assertNull(reader.observe("99", 1, offer(), image, 100, 7000))
        assertNull(reader.observe("99", 1, offer(), image, 1000, 4800))
        assertEquals(1, reader.pendingImageWindow("99", 5000))
        assertNotNull(reader.observe("99", 1, offer(), image, 5100, 8900))
        assertNull(reader.observe("99", 1, offer(80.0), image, 100, 9000))
    }

}
