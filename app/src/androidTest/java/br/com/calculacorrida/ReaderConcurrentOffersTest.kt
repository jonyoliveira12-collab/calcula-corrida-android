package br.com.calculacorrida

import android.accessibilityservice.AccessibilityServiceInfo
import android.app.UiAutomation
import android.graphics.Rect
import android.os.ParcelFileDescriptor
import android.view.accessibility.AccessibilityWindowInfo
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

/** Two CI-only driver apps draw different offers simultaneously in separate windows. */
@RunWith(AndroidJUnit4::class)
class ReaderConcurrentOffersTest {
    @Test fun uberAndNinetyNineKeepTheirOwnConcurrentTags() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val ui = instrumentation.getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES)
        ui.serviceInfo = ui.serviceInfo.apply { flags = flags or AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS }
        fun shell(command: String): String = ParcelFileDescriptor.AutoCloseInputStream(ui.executeShellCommand(command)).bufferedReader().use { it.readText().trim() }
        fun nodeText(node: android.view.accessibility.AccessibilityNodeInfo, depth: Int = 0): List<String> {
            if (depth > 12) return emptyList()
            val result = mutableListOf<String>()
            node.text?.toString()?.takeIf { it.isNotBlank() }?.let { result.add(it) }
            node.contentDescription?.toString()?.takeIf { it.isNotBlank() }?.let { result.add(it) }
            for (i in 0 until node.childCount) {
                val child = node.getChild(i) ?: continue
                try { result.addAll(nodeText(child, depth + 1)) } finally { child.recycle() }
            }
            return result
        }
        fun describeWindows(): String = ui.windows.joinToString(" / ") { window ->
            val root = window.root ?: return@joinToString "no-root"
            try {
                val pkg = root.packageName?.toString().orEmpty()
                val bounds = Rect().also { window.getBoundsInScreen(it) }
                val texts = if (pkg == context.packageName) nodeText(root).distinct().joinToString(" | ").take(1000) else ""
                "$pkg ${window.type} $bounds [$texts]"
            } finally { root.recycle() }
        }
        fun describeSyntheticNinetyNineOcr(): String {
            // Only this CI fixture is captured; it contains invented offers and no user data.
            return try {
                context.getSharedPreferences("settings", 0).edit().putBoolean("reader_paused", true).commit()
                Thread.sleep(750)
                val bounds = ui.windows.mapNotNull { window ->
                    val root = window.root ?: return@mapNotNull null
                    try {
                        if (root.packageName?.toString() != "com.app99.driver" ||
                            window.type != AccessibilityWindowInfo.TYPE_SYSTEM) return@mapNotNull null
                        Rect().also { window.getBoundsInScreen(it) }.takeIf { it.width() >= 160 && it.height() >= 100 }
                    } finally { root.recycle() }
                }.minByOrNull { it.left } ?: return "fixture window unavailable"
                val screenshot = ui.takeScreenshot() ?: return "fixture screenshot unavailable"
                val recognizer = com.google.mlkit.vision.text.TextRecognition.getClient(
                    com.google.mlkit.vision.text.latin.TextRecognizerOptions.DEFAULT_OPTIONS
                )
                try {
                    if (!bounds.intersect(0, 0, screenshot.width, screenshot.height)) return "fixture bounds unavailable"
                    val crop = android.graphics.Bitmap.createBitmap(screenshot, bounds.left, bounds.top, bounds.width(), bounds.height())
                    try {
                        com.google.android.gms.tasks.Tasks.await(
                            recognizer.process(com.google.mlkit.vision.common.InputImage.fromBitmap(crop, 0)),
                            10, java.util.concurrent.TimeUnit.SECONDS
                        ).text.replace("\n", " | ")
                    } finally { crop.recycle() }
                } finally { recognizer.close(); screenshot.recycle() }
            } catch (e: Exception) { "fixture OCR unavailable: ${e.javaClass.simpleName}" }
        }
        fun await(label: String, timeoutMs: Long = 45000, check: () -> Boolean) {
            val deadline = android.os.SystemClock.elapsedRealtime() + timeoutMs
            var matched=check()
            while (!matched && android.os.SystemClock.elapsedRealtime() < deadline) {
                Thread.sleep(100)
                matched=check()
            }
            val prefs = context.getSharedPreferences("settings", 0)
            val diagnostic = listOf("reader_status", "reader_window_status", "reader_capture_status", "reader_ocr_status", "reader_capture_99", "reader_ocr_99")
                .joinToString(" / ") { prefs.getString(it, "").orEmpty() }
            if (!matched) {
                ui.takeScreenshot()?.let { image ->
                    try {
                        val folder=java.io.File(context.filesDir,"screenshots").apply { mkdirs() }
                        java.io.File(folder,"concurrent-failure-${label.hashCode()}.png").outputStream().use {
                            image.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it)
                        }
                    } finally { image.recycle() }
                }
                // The emulator fixtures contain synthetic offers only.
                val records = JourneyStore.getRecords(context).take(5).joinToString(" | ") {
                    listOf(it.optString("app"), it.optDouble("fare"), it.optDouble("totalKm"), it.optDouble("minutes"), it.optDouble("perKm"), it.optDouble("perHour"), it.optString("passengerRating")).joinToString(";")
                }
                var serviceState=""
                instrumentation.runOnMainSync {
                    val clazz=OfferAccessibilityService::class.java
                    val active=clazz.getDeclaredField("active").apply{isAccessible=true}.get(null)
                    if(active!=null) {
                        val fields=listOf("lastCaptureByPackage","lastCaptureByWindow","missingOffers","detectedWindows","foregroundPackage","stopped","screenshotInProgress","driverFrames")
                        serviceState=fields.joinToString(" / "){name->"$name="+clazz.getDeclaredField(name).apply{isAccessible=true}.get(active)}
                        serviceState+=" / order="+clazz.getDeclaredMethod("visibleDriverPackages").apply{isAccessible=true}.invoke(active)
                        serviceState+=" / enabled="+clazz.getDeclaredMethod("readingEnabled").apply{isAccessible=true}.invoke(active)
                    }
                }
                val windows = describeWindows()
                val fixtureOcr = if (label.startsWith("Distinct") || label.startsWith("Tall")) describeSyntheticNinetyNineOcr() else ""
                val crashes=if(label.startsWith("Tall")) shell("logcat -d -b crash -v brief -t 100").takeLast(6000) else ""
                fail("$label: $diagnostic / records=$records / windows=$windows / synthetic99=$fixtureOcr / fixture crashes=$crashes / service=$serviceState")
            }
        }
        fun findTag(source: String, summary: List<String>, metrics: List<String>): Rect? {
            for (window in ui.windows) {
                val root = window.root ?: continue
                try {
                    if (root.packageName?.toString() != context.packageName) continue
                    // The card exposes an accessibility description for screen readers;
                    // Android may collapse its child text nodes into that description.
                    val texts = nodeText(root)
                    val titleFound = texts.any { line ->
                        line.startsWith("$source ") && summary.all { line.contains(it) }
                    }
                    val metricsFound = metrics.all { value ->
                        texts.any { line -> line == value ||
                            (line.startsWith("$source •") && line.contains(value)) }
                    }
                    if (titleFound && metricsFound) return Rect().also { window.getBoundsInScreen(it) }
                } finally { root.recycle() }
            }
            return null
        }
        fun driverWindow(pkg: String): Rect? = ui.windows.mapNotNull { window ->
            if (window.type != AccessibilityWindowInfo.TYPE_SYSTEM) return@mapNotNull null
            val root = window.root ?: return@mapNotNull null
            try {
                if (root.packageName?.toString() != pkg) return@mapNotNull null
                Rect().also { window.getBoundsInScreen(it) }.takeIf { it.width() >= 160 && it.height() >= 100 }
            } finally { root.recycle() }
        }.maxByOrNull { it.width().toLong() * it.height() }

        val oldTransport=OfferScreenshotTransport.windowOverride
        val lostCallbacks=java.util.concurrent.atomic.AtomicInteger()
        if(android.os.Build.VERSION.SDK_INT>=34)OfferScreenshotTransport.windowOverride={service,pkg,id,executor,callback->
            if(pkg=="com.app99.driver")lostCallbacks.incrementAndGet()
            else service.takeScreenshotOfWindow(id,executor,callback)
        }
        val oldServices = shell("settings get secure enabled_accessibility_services")
        val oldEnabled = shell("settings get secure accessibility_enabled")
        val prefs = context.getSharedPreferences("settings", 0)
        val originalBad=prefs.getString("label_bad",null)
        val originalGood=prefs.getString("label_good",null)
        val oldPositions=prefs.all.filterKeys{it.startsWith("offer_tag_x_") || it.startsWith("offer_tag_y_")}

        val originalJourney = context.getSharedPreferences("journey", 0).getString("offers", null)
        // This scenario intentionally expects Uber BAD and 99 GOOD. Fix the
        // thresholds for the fixture instead of depending on first-run defaults.
        val fixtureThresholds = mapOf("bad_per_km" to 1.50f, "good_per_km" to 1.80f,
            "bad_per_hour" to 50f, "good_per_hour" to 60f,
            "min_rating" to 4.80f, "good_rating" to 4.90f)
        val originalThresholds = fixtureThresholds.keys.associateWith { prefs.all[it] }
        try {
            shell("settings delete secure enabled_accessibility_services")
            shell("settings put secure accessibility_enabled 0")
            listOf("com.ubercab.driver", "com.app99.driver", "br.com.calculacorrida.fixture.backdrop").forEach { shell("am force-stop $it") }
            shell("wm user-rotation lock 1")
            listOf(context.packageName, "com.ubercab.driver", "com.app99.driver").forEach { shell("appops set $it SYSTEM_ALERT_WINDOW allow") }
            prefs.edit().apply { fixtureThresholds.forEach { (key, value) -> putFloat(key, value) } }.commit()
            prefs.edit().putBoolean("copilot_enabled", true).putBoolean("traffic_enabled", false)
                .putBoolean("reader_paused", false).putBoolean("reader_disclosure_accepted", true)
                .putBoolean("reader_model_ready", false).putBoolean("card_km", true)
                .putBoolean("card_hour", true).putBoolean("card_rating", true)
                .putInt("card_hold_seconds", 10).commit()
            shell("settings put secure enabled_accessibility_services ${context.packageName}/br.com.calculacorrida.OfferAccessibilityService")
            shell("settings put secure accessibility_enabled 1")
            await("OCR initialized", 30000) { prefs.getBoolean("reader_model_ready", false) }

            val startedAt = System.currentTimeMillis()
            shell("am start -W -n com.ubercab.driver/br.com.calculacorrida.fixture.OfferFixtureActivity --es layout dual")
            shell("am start -W -n com.app99.driver/br.com.calculacorrida.fixture.OfferFixtureActivity --es layout dual")
            await("Both driver windows are simultaneously visible") {
                driverWindow("com.ubercab.driver") != null && driverWindow("com.app99.driver") != null
            }
            val uberSummary = listOf("20 min", "8,00 km", "R$ 12,00")
            val ninetyNineSummary = listOf("30 min", "15,00 km", "R$ 30,00")
            fun uberTag() = findTag("UBER", uberSummary, listOf("1,50", "36,00", "4,80"))
            fun ninetyNineTag() = findTag("99", ninetyNineSummary, listOf("2,00", "60,00", "4,90"))
            await("Distinct Uber and 99 tags with the correct metrics",90000) { uberTag() != null && ninetyNineTag() != null }
            if(android.os.Build.VERSION.SDK_INT>=34)assertTrue("Missing window callbacks exercise real cropped display fallback",lostCallbacks.get()>0)

            // Changing a label must refresh an already-visible card too.
            prefs.edit().putString("label_bad","Vixe, sai fora").putString("label_good","Bora, carai!").commit()
            fun labelVisible(source:String,label:String):Boolean = ui.windows.any { window ->
                val root=window.root ?: return@any false
                try {root.packageName?.toString()==context.packageName && nodeText(root).any{it.startsWith("$source •") && it.contains(label)}}
                finally {root.recycle()}
            }
            await("Custom names refresh the two visible tags",12000) {
                labelVisible("UBER","Vixe, sai fora") && labelVisible("99","Bora, carai!")
            }

            val uber = uberTag()!!
            val ninetyNine = ninetyNineTag()!!
            val uberPane = driverWindow("com.ubercab.driver")!!
            val ninetyNinePane = driverWindow("com.app99.driver")!!
            assertTrue("Uber tag is inside the Uber window", uberPane.contains(uber.centerX(), uber.centerY()))
            assertTrue("99 tag is inside the 99 window", ninetyNinePane.contains(ninetyNine.centerX(), ninetyNine.centerY()))
            assertFalse("The tags do not overlap", Rect.intersects(uber, ninetyNine))
            // A driver may drag a tag outside the offer pane and keep it there.
            val screen=ui.takeScreenshot()!!
            // Short landscape phones have no vertical space below the panes.
            // Move across the pane boundary, which exists on every supported display.
            val targetX=screen.width-uber.width()/2-12
            val targetY=(screen.height-uber.height()/2-32).coerceAtLeast(uber.height()/2+35)
            screen.recycle()
            val startX=uber.centerX().toFloat()
            val startY=uber.centerY().toFloat()
            val started=android.os.SystemClock.uptimeMillis()
            fun touch(action:Int,x:Float,y:Float) {
                val event=android.view.MotionEvent.obtain(started,android.os.SystemClock.uptimeMillis(),action,x,y,0)
                event.source=android.view.InputDevice.SOURCE_TOUCHSCREEN
                try { assertTrue("Tag drag input delivered",ui.injectInputEvent(event,true)) } finally {event.recycle()}
            }
            touch(android.view.MotionEvent.ACTION_DOWN,startX,startY)
            repeat(8){step->
                Thread.sleep(25)
                touch(android.view.MotionEvent.ACTION_MOVE,startX+(targetX-startX)*(step+1)/8f,startY+(targetY-startY)*(step+1)/8f)
            }
            touch(android.view.MotionEvent.ACTION_UP,targetX.toFloat(),targetY.toFloat())
            await("Dragged tag stays outside the original offer window",12000){(uberTag()?.centerX() ?: 0)>uberPane.right}
            Thread.sleep(1200)
            assertTrue("Polling preserves the freely chosen tag position",uberTag()!!.centerX()>uberPane.right)

            val records = JourneyStore.getRecords(context).filter { it.optLong("timestamp") >= startedAt }
            assertTrue("Uber offer recorded", records.any { it.optString("app") == "Uber" && kotlin.math.abs(it.optDouble("fare")-12.0)<0.001 })
            assertTrue("99 offer recorded", records.any { it.optString("app") == "99" && kotlin.math.abs(it.optDouble("fare")-30.0)<0.001 })

            // The expiry setting used by older builds must no longer remove a
            // valid offer. Both fixture windows remain visible during this time.
            repeat(5) {
                Thread.sleep(2300)
                // Display fallback briefly conceals our own surfaces so OCR
                // cannot feed the analysis back into the original offer. Check
                // that both return within the bounded capture deadline rather
                // than sampling that intentional transparent frame.
                await("Both tags return after capture while their offers remain visible",7000) {
                    uberTag()!=null && ninetyNineTag()!=null
                }
            }

            // Remove only the offer pixels, leaving the Uber window open.
            shell("am broadcast -a br.com.calculacorrida.fixture.HIDE_OFFER -p com.ubercab.driver")
            await("Uber tag leaves after its offer disappears, 99 remains",90000) {
                driverWindow("com.ubercab.driver")!=null && uberTag()==null && ninetyNineTag()!=null
            }
            shell("am broadcast -a br.com.calculacorrida.fixture.SHOW_OFFER -p com.ubercab.driver")
            await("Uber tag returns for a new visible offer",30000) {uberTag()!=null && ninetyNineTag()!=null}

            shell("am force-stop com.app99.driver")
            await("Closing 99 removes only its tag", 10000) { ninetyNineTag() == null && uberTag() != null }

            // A second scenario resembles a tall 99 negotiation window. A
            // larger map window from the same app must not starve its OCR.
            shell("am force-stop com.ubercab.driver")
            await("Previous tags leave after the apps close", 12000) { uberTag()==null && ninetyNineTag()==null }
            // The preceding scenario deliberately saved a freely dragged tag.
            // Test automatic placement with its defaults, independently of that
            // user-chosen position, which is allowed to overlap another pane.
            prefs.edit().also { editor ->
                prefs.all.keys.filter { it.startsWith("offer_tag_x_") || it.startsWith("offer_tag_y_") }
                    .forEach { editor.remove(it) }
            }.commit()
            // Clear the fake app's old task: Android otherwise resumes the
            // backdrop without creating the new fixture or its offer window.
            val uberStart=shell("am start -W -S -f 0x10008000 -n com.ubercab.driver/br.com.calculacorrida.fixture.OfferFixtureActivity --es layout dual_realistic")
            val ninetyNineStart=shell("am start -W -S -f 0x10008000 -n com.app99.driver/br.com.calculacorrida.fixture.OfferFixtureActivity --es layout dual_realistic")
            instrumentation.sendStatus(0,android.os.Bundle().apply{putString("stream","Fixture start: Uber=$uberStart / 99=$ninetyNineStart\n")})
            assertFalse("Uber fixture must be recreated",uberStart.contains("Activity not started"))
            assertFalse("99 fixture must be recreated",ninetyNineStart.contains("Activity not started"))
            val realisticSummary=listOf("24 min","11,20 km","R$ 16,80")
            fun realistic99Tag()=findTag("99",realisticSummary,listOf("1,50","42,00","4,89"))
            fun middle99Pane():Rect? = ui.windows.mapNotNull { window ->
                if(window.type!=AccessibilityWindowInfo.TYPE_SYSTEM)return@mapNotNull null
                val root=window.root ?: return@mapNotNull null
                try {
                    if(root.packageName?.toString()!="com.app99.driver")return@mapNotNull null
                    Rect().also{window.getBoundsInScreen(it)}.takeIf{it.width()>=160 && it.height()>=100}
                } finally {root.recycle()}
            }.minByOrNull{it.left}
            await("Tall negotiated 99 offer and Uber each have an independent tag in the correct window",120000) {
                val tag=realistic99Tag()
                val pane=middle99Pane()
                uberTag()!=null && tag!=null && pane!=null && pane.contains(tag.centerX(),tag.centerY())
            }
            assertTrue("99 tag stays with its offer instead of the larger map window",middle99Pane()!!.contains(realistic99Tag()!!.centerX(),realistic99Tag()!!.centerY()))
            assertFalse("Both independent tags remain separate",Rect.intersects(uberTag()!!,realistic99Tag()!!))
            shell("am force-stop com.ubercab.driver")
            await("Closing Uber keeps the 99 tag",12000) {uberTag()==null && realistic99Tag()!=null}
            shell("am broadcast -a br.com.calculacorrida.fixture.REMOVE_OFFER_WINDOW -p com.app99.driver")
            await("Closing the 99 offer popup removes its tag while the map stays open",12000) {
                driverWindow("com.app99.driver")!=null && realistic99Tag()==null
            }

        } finally {
            OfferScreenshotTransport.windowOverride=oldTransport
            listOf("com.ubercab.driver", "com.app99.driver", "br.com.calculacorrida.fixture.backdrop").forEach { shell("am force-stop $it") }
            shell("wm user-rotation free")
            prefs.edit().apply {
                prefs.all.keys.filter{it.startsWith("offer_tag_x_") || it.startsWith("offer_tag_y_")}.forEach{remove(it)}
                oldPositions.forEach{(key,value)->if(value is Int)putInt(key,value)}
            }.commit()
            prefs.edit().putBoolean("copilot_enabled", false).putBoolean("traffic_enabled", false).remove("card_hold_seconds").apply {
                originalThresholds.forEach { (key, value) ->
                    if (value is Float) putFloat(key, value) else remove(key)
                }
                if(originalBad==null)remove("label_bad") else putString("label_bad",originalBad)
                if(originalGood==null)remove("label_good") else putString("label_good",originalGood)
            }.commit()
            context.getSharedPreferences("journey", 0).edit().apply {
                if (originalJourney == null) remove("offers") else putString("offers", originalJourney)
            }.commit()
            instrumentation.runOnMainSync { OfferAccessibilityService.stopReading() }
            if (oldServices == "null" || oldServices.isBlank()) shell("settings delete secure enabled_accessibility_services")
            else shell("settings put secure enabled_accessibility_services '$oldServices'")
            if (oldEnabled == "null" || oldEnabled.isBlank()) shell("settings delete secure accessibility_enabled")
            else shell("settings put secure accessibility_enabled $oldEnabled")
        }
    }
}
