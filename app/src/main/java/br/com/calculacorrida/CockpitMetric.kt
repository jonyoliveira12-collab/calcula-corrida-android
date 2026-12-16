package br.com.calculacorrida

import java.util.Locale

/** Presentation only: values come from the stored offer and the driver's existing limits. */
object CockpitMetric {
    fun value(value: Double?): String = value?.takeIf { it.isFinite() && it >= 0 }
        ?.let { String.format(Locale.forLanguageTag("pt-BR"), "%.2f", it) } ?: "—"
    fun progress(value: Double?, target: Double): Float =
        if (value == null || !value.isFinite() || value < 0 || !target.isFinite() || target <= 0) 0f
        else (value / target).coerceIn(0.0, 1.0).toFloat()
}

