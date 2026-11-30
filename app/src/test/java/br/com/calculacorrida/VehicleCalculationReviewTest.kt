package br.com.calculacorrida

import org.junit.Assert.*
import org.junit.Test

class VehicleCalculationReviewTest {
    @Test fun separatedRouteRowsAreLegsNotAHeaderTotalAcrossAllApps() {
        for(pkg in listOf("com.ubercab.driver","com.app99.driver","sinet.startup.inDriver","br.com.ifood.driver.app")) {
            for(separator in listOf("•","·","")) {
                val offer=OfferTextParser.parse("R$ 18,00\n3 min $separator 1,0 km\n15 min $separator 5,0 km\nAceitar",pkg)!!
                assertEquals(pkg,6.0,offer.pickupKm+offer.tripKm,.000001)
                assertEquals(18.0,offer.minutes,.000001)
                val result=TripCalculator.calculate(offer.fare,offer.pickupKm,offer.tripKm,offer.minutes)!!
                assertEquals(3.0,result.perKm,.000001);assertEquals(60.0,result.perHour,.000001)
            }
        }
    }
    @Test fun mixedSeparatorsAndMetresDoNotLoseTheSecondLeg() {
        for(pkg in listOf("com.ubercab.driver","com.app99.driver","sinet.startup.inDriver","br.com.ifood.driver.app")) {
            for(text in listOf("3 min • 500 m\n15 min 5,0 km","3 min 500 m\n15 min • 5,0 km","3 min • 0,5 km\n15 min 5,0 km")) {
                val offer=OfferTextParser.parse("R$ 18,00\n$text\nAceitar",pkg)!!
                assertEquals(5.5,offer.pickupKm+offer.tripKm,.000001);assertEquals(18.0,offer.minutes,.000001)
            }
        }
    }
    @Test fun threeRoutesAndConflictingHeadersAreNotCalculated() {
        assertNull(OfferTextParser.parse("R$ 18,00\n3 min (1 km)\n15 min (5 km)\n20 min (9 km)\nAceitar"))
        assertNull(OfferTextParser.parse("R$ 18,00\n18 min • 6 km\n30 min • 15 km\n3 min (1 km)\n15 min (5 km)\nAceitar"))
        assertNull(OfferTextParser.parse("R$ 18,00\n18 min • 6 km Est. de R$ 3,00/km\n30 min • 15 km Est. de R$ 1,20/km\nAceitar","com.ubercab.driver"))
    }
    @Test fun metreConversionAndPickupTimeStayInTheTotal() {
        for(pkg in listOf("com.ubercab.driver","com.app99.driver","sinet.startup.inDriver","br.com.ifood.driver.app")) {
            val offer=OfferTextParser.parse("R$ 9,50\n2 min (500 m)\n8 min (1,5 km)\nAceitar",pkg)!!
            val result=TripCalculator.calculate(offer.fare,offer.pickupKm,offer.tripKm,offer.minutes)!!
            assertEquals(2.0,result.totalKm,.000001);assertEquals(10.0,result.minutes,.000001)
            assertEquals(4.75,result.perKm,.000001);assertEquals(57.0,result.perHour,.000001)
        }
    }
    @Test fun currencyThousandsNeverBecomeASingleRealOrChangeRouteDecimals() {
        for((price,value) in listOf("1.000" to 1000.0,"1.234,56" to 1234.56,"19.09" to 19.09,"19,09" to 19.09)) {
            val offer=OfferTextParser.parse("R$ $price\n1 min (0.1 km)\n9 min (6.9 km)\nAceitar","com.ubercab.driver")!!
            assertEquals(value,offer.fare,.000001);assertEquals(7.0,offer.pickupKm+offer.tripKm,.000001)
        }
    }
    @Test fun numericOverflowAndInvalidThresholdsCannotProduceVerdicts() {
        assertNull(TripCalculator.calculate(10.0,Double.MAX_VALUE,Double.MAX_VALUE,5.0))
        assertNull(TripCalculator.calculate(Double.MAX_VALUE,0.0,1.0,1.0))
        assertNull(TripCalculator.calculate(10.0,0.0,1.0,5.0,minPassengerRating=Double.NaN))
        assertNull(TripCalculator.calculate(10.0,0.0,1.0,5.0,badPerKm=3.0,goodPerKm=2.0))
        assertNull(TripCalculator.calculate(10.0,0.0,1.0,5.0,minPassengerRating=4.9,goodPassengerRating=4.8))
    }
    @Test fun actualReportedUberDecimalIsSevenNotSeventyKm() {
        val offer=OfferTextParser.parse("Priority\nR$ 19,09\n10 min • 7.0 km • Est. de R$2,73/km\n4,87 (114)\n+R$ 4,00 incluído\n+R$ 1,79 incluída para retirada\n1 min (0.1 km)\n9 minutos (6.9 km)\nAceitar","com.ubercab.driver")!!
        val result=TripCalculator.calculate(offer.fare,offer.pickupKm,offer.tripKm,offer.minutes)!!
        assertEquals(7.0,result.totalKm,.000001)
        assertEquals(19.09/7,result.perKm,.000001);assertEquals(114.54,result.perHour,.000001)
    }
}
