package br.com.calculacorrida

import org.junit.Assert.*
import org.junit.Test

class HourlyDurationTest {
    private val apps=listOf("com.ubercab.driver","com.app99.driver","sinet.startup.inDriver","br.com.ifood.driver.app")
    @Test fun hoursAndMinutesMustBothCountBeforeHourlyProjection() {
        for(pkg in apps)for(duration in listOf("1 h 20 min","1h20min","1 hora e 20 minutos","1 H 20 MIN","1hr20min","1 hr 20 min")){
            val offer=OfferTextParser.parse("R$ 85,00\n5 min (1 km)\n$duration (40 km)\nAceitar",pkg)!!
            assertEquals(pkg+duration,85.0,offer.minutes,.000001)
            assertEquals(5.0,offer.pickupMinutes!!,.000001)
            val result=TripCalculator.calculate(offer.fare,offer.pickupKm,offer.tripKm,offer.minutes)!!
            assertEquals(60.0,result.perHour,.000001)
        }
    }
    @Test fun wholeAndDecimalHoursAreNotLost() {
        for(pkg in apps)for((duration,total)in listOf("1 h" to 65.0,"2 horas" to 125.0,"1,5 h" to 95.0,"1000000 h" to 60000005.0)){
            val offer=OfferTextParser.parse("R$ 65,00\n5 min (1 km)\n$duration (40 km)\nAceitar",pkg)!!
            assertEquals(total,offer.minutes,.000001)
        }
    }
    @Test fun uberSummaryAndDetailedLegsAgreeAfterHourConversion() {
        val offer=OfferTextParser.parse("R$ 80,00\n1 h 20 min • 40 km • Est. de R$ 2,00/km\n5 min (1 km)\n1 h 15 min (39 km)\nAceitar","com.ubercab.driver")!!
        assertEquals(80.0,offer.minutes,.000001)
        assertEquals(60.0,TripCalculator.calculate(offer.fare,offer.pickupKm,offer.tripKm,offer.minutes)!!.perHour,.000001)
    }
    @Test fun ambiguousOrIncompleteLongRoutesDoNotProduceInflatedProjection() {
        for(pkg in apps){
            assertNull(OfferTextParser.parse("R$ 85,00\n5 min (1 km)\n1 h 80 min (40 km)\nAceitar",pkg))
            assertNull(OfferTextParser.parse("R$ 85,00\n5 min (1 km)\n1 h 20 (40 km)\nAceitar",pkg))
        }
        assertNull(OfferTextParser.parse("R$ 80,00\n20 min • 40 km • Est. de R$ 2,00/km\n5 min (1 km)\n1 h 15 min (39 km)\nAceitar","com.ubercab.driver"))
    }
}
