package br.com.calculacorrida

import java.util.Locale

/** Confirms independent observations before publishing any financial change. No Android state. */
class OfferReadingStabilizer {
    enum class Source { TEXT, IMAGE }
    private data class Candidate(val key: String, val source: Source, val window: Int, val first: Long, var last: Long)
    private data class State(var published: String? = null, var candidate: Candidate? = null,
                             var latest: Long = Long.MIN_VALUE, var textAt: Long? = null, var partial: Candidate? = null)
    private val states = mutableMapOf<String, State>()

    fun observe(pkg: String, window: Int, offer: OfferTextParser.ParsedOffer,
                source: Source, observedAt: Long, now: Long): OfferTextParser.ParsedOffer? {
        if (observedAt > now || now - observedAt > frameBudget(source)) return null
        val passengerRating = offer.passengerRating?.replace(',', '.')?.toDoubleOrNull()
        val key = financialKey(offer) + "|" + (passengerRating?.let { String.format(Locale.US, "%.2f", it) } ?: "")
        val state = states.getOrPut(pkg) { State() }
        // A delayed OCR callback cannot overwrite a newer complete text snapshot.
        if (observedAt <= state.latest) return null
        if (source == Source.IMAGE && state.textAt?.let { now - it <= 1500L } == true) return null
        state.latest = observedAt
        state.partial = null
        if (source == Source.TEXT) state.textAt = observedAt
        if (state.published == key) {
            state.candidate = null
            return null
        }
        val candidate = state.candidate
        if (candidate == null || candidate.key != key || candidate.source != source ||
            candidate.window != window || observedAt - candidate.last > confirmationBudget(source)) {
            state.candidate = Candidate(key, source, window, observedAt, observedAt)
            return null
        }
        candidate.last = observedAt
        if (observedAt - candidate.first < 180L) return null
        state.published = key
        state.candidate = null
        return offer
    }

    /** A changed fare without a complete route may dismiss, but never calculate, a card. */
    fun confirmsChangedFare(pkg: String, window: Int, fare: Double, source: Source,
                            observedAt: Long, now: Long): Boolean {
        val state = states[pkg] ?: return false
        val publishedFare = state.published?.substringBefore('|') ?: return false
        if (observedAt > now || now - observedAt > frameBudget(source) || observedAt <= state.latest) return false
        if (source == Source.IMAGE && state.textAt?.let { now - it <= 1500L } == true) return false
        val key = String.format(Locale.US, "%.2f", fare)
        if (key == publishedFare) { state.partial = null; return false }
        val candidate = state.partial
        if (candidate == null || candidate.key != key || candidate.source != source ||
            candidate.window != window || observedAt - candidate.last > confirmationBudget(source)) {
            state.partial = Candidate(key, source, window, observedAt, observedAt)
            return false
        }
        if (observedAt <= candidate.last) return false
        candidate.last = observedAt
        return observedAt - candidate.first >= 180L
    }

    fun pendingImageWindow(pkg: String, now: Long): Int? = states[pkg]?.candidate
        ?.takeIf { it.source == Source.IMAGE && now - it.last <= confirmationBudget(Source.IMAGE) }?.window

    // Image recognition includes capture/fallback and model execution. A
    // measured complete OCR took 2.8 s before its callback, not a stale frame.
    private fun frameBudget(source: Source) = if (source == Source.IMAGE) 6000L else 2500L
    private fun confirmationBudget(source: Source) = if (source == Source.IMAGE) 7000L else 2500L

    fun clear(pkg: String) { states.remove(pkg) }
    fun clear() { states.clear() }

    companion object {
        // Ratings, address OCR and the pickup/ride split must not trigger a new
        // calculation/history entry when fare, TOTAL distance and TOTAL time agree.
        fun financialKey(offer: OfferTextParser.ParsedOffer): String = String.format(
            Locale.US, "%.2f|%.3f|%.3f", offer.fare, offer.pickupKm + offer.tripKm, offer.minutes)
    }
}
