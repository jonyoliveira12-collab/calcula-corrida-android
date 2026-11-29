# Cockpit — JHONDRIVER 0.9.3

Base: published 0.9.2 source on `fix/px-design-and-99`, not the obsolete default branch.

The home screen uses the existing JourneyStore records and driver-configured limits.
Semicircle gauges visualize R$/km and R$/hour; missing/non-finite data displays an em dash.
Progress stops at the configured threshold without truncating the displayed actual amount.
The offer price, distance, total minutes and gross rates remain available with the same values.
Passenger arrival and rating are available under Details. Platform filters are horizontal.
Subscriptions remain in Settings, rather than occupying the dashboard. Support is also in Settings.
Existing navigation, disclosure, reader permissions, bank-mode reminder, themes, offer updates,
PX audio lifecycle, reader calculations and floating tags are preserved.

The manual cockpit check builds the APK, instrumentation APK and unsigned release bundle,
runs unit tests and APK permission audit, then verifies Android 8, 13 and 16 with compact phone,
phone and landscape tablet sizes in light and dark themes. Only synthetic offers are used.
Screenshots and reports are stored as CI artifacts. Signing and update verification use the
original private signing identity; no key or signing password belongs in this repository.
