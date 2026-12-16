package br.com.calculacorrida

import org.junit.Assert.*
import org.junit.Test

class CockpitMetricTest {
    @Test fun unknownOrInvalidValuesAreNeverShownAsZeroOrAnInfiniteGain() {
        for(value in listOf(null,Double.NaN,Double.POSITIVE_INFINITY,-1.0)) {
            assertEquals("—",CockpitMetric.value(value))
            assertEquals(0f,CockpitMetric.progress(value,2.0),0f)
        }
        assertEquals("0,00",CockpitMetric.value(0.0))
        assertEquals("2,24",CockpitMetric.value(2.24))
        assertEquals("105,09",CockpitMetric.value(105.09))
    }
    @Test fun gaugeFollowsTheConfiguredLimitAndNeverChangesTheActualAmount() {
        assertEquals(.5f,CockpitMetric.progress(1.0,2.0),.001f)
        assertEquals(1f,CockpitMetric.progress(3.0,2.0),0f)
        assertEquals("3,00",CockpitMetric.value(3.0))
        for(target in listOf(0.0,-1.0,Double.NaN,Double.POSITIVE_INFINITY))assertEquals(0f,CockpitMetric.progress(3.0,target),0f)
    }
}
