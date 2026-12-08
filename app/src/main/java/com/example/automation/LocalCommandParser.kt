package com.example.automation

import com.example.ai.PlannedJarvisAction

/**
 * Fast, deterministic local parser for English, Hindi, and Hinglish hands-free phone commands.
 * Executes common device & accessibility actions instantly without waiting on network latency,
 * while passing complex phrasing and conversational queries to Gemini AI.
 */
object LocalCommandParser {

    private val numberWords = mapOf(
        "one" to 1, "ek" to 1, "एक" to 1,
        "two" to 2, "do" to 2, "दो" to 2,
        "three" to 3, "teen" to 3, "तीन" to 3,
        "four" to 4, "char" to 4, "चार" to 4,
        "five" to 5, "paanch" to 5, "panch" to 5, "पांच" to 5,
        "six" to 6, "chhe" to 6, "che" to 6, "छह" to 6,
        "seven" to 7, "saat" to 7, "सात" to 7,
        "eight" to 8, "aath" to 8, "आठ" to 8,
        "nine" to 9, "nau" to 9, "नौ" to 9,
        "ten" to 10, "das" to 10, "दस" to 10
    )

    fun parseOrNull(rawInput: String): PlannedJarvisAction? {
        val text = rawInput.trim()
        val lower = text.lowercase()
        val isHindiOrHinglish = containsHindiCue(lower)

        // 1. Numbered Screen Overlays ("show numbers", "number dikhao", "hide numbers")
        if (lower.contains("show number") || lower.contains("number dikha") ||
            lower.contains("numbers dikha") || lower.contains("नंबर दिखा")
        ) {
            return PlannedJarvisAction(
                intent = "SHOW_NUMBERS",
                target = "",
                value = "",
                reply = if (isHindiOrHinglish) "Screen par numbers dikha raha hoon." else "Showing interactive screen numbers."
            )
        }
        if (lower.contains("hide number") || lower.contains("number hata") ||
            lower.contains("clear number") || lower.contains("नंबर हटा")
        ) {
            return PlannedJarvisAction(
                intent = "HIDE_NUMBERS",
                target = "",
                value = "",
                reply = if (isHindiOrHinglish) "Numbers hata diye hain." else "Hidden screen numbers."
            )
        }

        // 2. Tap by number ("tap 3", "click 5", "3 dabao", "number 2 tap karo")
        val tapNumberRegex = Regex(
            "(?:tap|click|press|select|open number|number|नंबर)?\\s*#?(\\d{1,2})\\s*(?:dabao|daba|tap|click|kholo|दबाओ)?"
        )
        val isExplicitTapCommand = lower.startsWith("tap ") || lower.startsWith("click ") ||
            lower.startsWith("press ") || lower.startsWith("number ") ||
            lower.contains("dabao") || lower.contains("दबाओ") ||
            Regex("^#?\\d{1,2}$").matches(lower)

        if (isExplicitTapCommand) {
            val digitMatch = tapNumberRegex.find(lower)?.groupValues?.getOrNull(1)
            val wordNum = numberWords.entries.firstOrNull { (w, _) ->
                Regex("\\b${Regex.escape(w)}\\b").containsMatchIn(lower)
            }?.value?.toString()
            val resolvedNumber = digitMatch ?: wordNum
            if (!resolvedNumber.isNullOrBlank()) {
                return PlannedJarvisAction(
                    intent = "TAP_NUMBER",
                    target = resolvedNumber,
                    value = "",
                    reply = if (isHindiOrHinglish) "Number $resolvedNumber tap kar raha hoon." else "Tapping item #$resolvedNumber."
                )
            }
            val labelTarget = lower
                .removePrefix("tap ")
                .removePrefix("click ")
                .removePrefix("press ")
                .replace("dabao", "")
                .replace("karo", "")
                .trim()
            if (labelTarget.isNotBlank()) {
                return PlannedJarvisAction(
                    intent = "TAP_TEXT",
                    target = labelTarget,
                    value = "",
                    reply = if (isHindiOrHinglish) "\"$labelTarget\" tap kar raha hoon." else "Tapping $labelTarget."
                )
            }
        }

        // 3. Scrolling & Global Navigation
        if (lower.contains("scroll down") || lower.contains("neeche scroll") ||
            lower.contains("niche scroll") || lower.contains("नीचे स्क्रॉल")
        ) {
            return PlannedJarvisAction("SCROLL_DOWN", "", "", if (isHindiOrHinglish) "Neeche scroll kar raha hoon." else "Scrolling down.")
        }
        if (lower.contains("scroll up") || lower.contains("upar scroll") ||
            lower.contains("oopar scroll") || lower.contains("ऊपर स्क्रॉल")
        ) {
            return PlannedJarvisAction("SCROLL_UP", "", "", if (isHindiOrHinglish) "Upar scroll kar raha hoon." else "Scrolling up.")
        }
        if (lower.contains("swipe left") || lower.contains("scroll left")) {
            return PlannedJarvisAction("SCROLL_LEFT", "", "", "Swiping left.")
        }
        if (lower.contains("swipe right") || lower.contains("scroll right")) {
            return PlannedJarvisAction("SCROLL_RIGHT", "", "", "Swiping right.")
        }
        if (lower == "back" || lower.contains("go back") || lower.contains("wapas jao") ||
            lower.contains("piche jao") || lower.contains("वापस जाओ")
        ) {
            return PlannedJarvisAction("GO_BACK", "", "", if (isHindiOrHinglish) "Wapas ja raha hoon." else "Going back.")
        }
        if (lower.contains("go home") || lower.contains("home screen") || lower == "home") {
            return PlannedJarvisAction("GO_HOME", "", "", if (isHindiOrHinglish) "Home screen khol raha hoon." else "Going to Home screen.")
        }
        if (lower.contains("recent apps") || lower.contains("recents")) {
            return PlannedJarvisAction("RECENTS", "", "", "Opening recent apps.")
        }
        if (lower.contains("open notifications") || lower.contains("notification panel")) {
            return PlannedJarvisAction("NOTIFICATIONS", "", "", "Opening notifications.")
        }
        if (lower.contains("take screenshot") || lower.contains("screenshot lo") || lower == "screenshot") {
            return PlannedJarvisAction("SCREENSHOT", "", "", if (isHindiOrHinglish) "Screenshot le raha hoon." else "Taking a screenshot.")
        }
        if (lower.contains("read screen") || lower.contains("screen padho") || lower.contains("स्क्रीन पढ़ो")) {
            return PlannedJarvisAction("READ_SCREEN", "", "", "")
        }

        // 4. Flashlight / Torch
        if (lower.contains("flashlight") || lower.contains("torch") || lower.contains("फ्लैशलाइट") || lower.contains("टॉर्च")) {
            val turnOff = lower.contains("off") || lower.contains("band") || lower.contains("बंद") || lower.contains("close")
            return PlannedJarvisAction(
                intent = if (turnOff) "FLASHLIGHT_OFF" else "FLASHLIGHT_ON",
                target = "",
                value = "",
                reply = ""
            )
        }

        // 5. Volume Control
        if (lower.contains("volume") || lower.contains("awaz") || lower.contains("awaaz") || lower.contains("आवाज़") || lower == "mute" || lower.contains("mute phone")) {
            val pct = Regex("(\\d{1,3})\\s*%?").find(lower)?.groupValues?.getOrNull(1)
            return when {
                lower.contains("mute") || lower.contains("silent") || lower.contains("band") ->
                    PlannedJarvisAction("VOLUME_MUTE", "", "0", "")
                pct != null ->
                    PlannedJarvisAction("VOLUME_SET", "", pct, "")
                lower.contains("up") || lower.contains("increase") || lower.contains("badha") || lower.contains("zyada") || lower.contains("full") || lower.contains("बढ़ा") ->
                    PlannedJarvisAction("VOLUME_UP", "", "", "")
                lower.contains("down") || lower.contains("decrease") || lower.contains("kam") || lower.contains("low") || lower.contains("कम") ->
                    PlannedJarvisAction("VOLUME_DOWN", "", "", "")
                else -> null
            }
        }

        // 6. Brightness Control
        if (lower.contains("brightness") || lower.contains("ब्राइटनेस") || lower.contains("roshni")) {
            val pct = Regex("(\\d{1,3})").find(lower)?.groupValues?.getOrNull(1)
            val resolved = when {
                pct != null -> pct
                lower.contains("full") || lower.contains("max") || lower.contains("100") -> "100"
                lower.contains("high") || lower.contains("badha") || lower.contains("increase") -> "85"
                lower.contains("half") || lower.contains("medium") -> "50"
                lower.contains("low") || lower.contains("kam") || lower.contains("min") || lower.contains("decrease") -> "20"
                else -> "60"
            }
            return PlannedJarvisAction("BRIGHTNESS_SET", "", resolved, "")
        }

        // 7. System Telemetry (Battery, Storage, RAM, Network)
        if (lower.contains("battery") || lower.contains("storage") || lower.contains("system stats") ||
            lower.contains("ram status") || lower.contains("phone status") || lower.contains("बैटरी") ||
            lower.contains("स्टोरेज")
        ) {
            return PlannedJarvisAction("SYSTEM_STATS", "", "", "")
        }

        // 8. Time & Date
        if (lower.contains("what time") || lower.contains("current time") || lower.contains("time kya") ||
            lower.contains("samay kya") || lower.contains("समय क्या") || lower.contains("today's date")
        ) {
            return PlannedJarvisAction("TIME_DATE", "", "", "")
        }

        // 9. YouTube & Web Search
        if (lower.contains("youtube") && (lower.contains("search") || lower.contains("play") || lower.contains("chalao") || lower.contains("सर्च"))) {
            val query = lower
                .replace("search on youtube", "")
                .replace("youtube par", "")
                .replace("youtube pe", "")
                .replace("on youtube", "")
                .replace("youtube", "")
                .replace("search karo", "")
                .replace("search", "")
                .replace("play", "")
                .replace("chalao", "")
                .trim()
            if (query.isNotBlank()) {
                return PlannedJarvisAction("SEARCH_YOUTUBE", query, "", "")
            }
        }
        if (lower.startsWith("google ") || lower.startsWith("search ") || lower.contains("google par")) {
            val query = lower
                .removePrefix("google ")
                .removePrefix("search ")
                .replace("google par", "")
                .replace("search karo", "")
                .replace("for ", "")
                .trim()
            if (query.isNotBlank()) {
                return PlannedJarvisAction("SEARCH_WEB", query, "", "")
            }
        }

        // 10. Open App ("open youtube", "youtube kholo", "whatsapp open karo", "कैमरा खोलो")
        val openPrefix = Regex("^(?:open|launch|start)\\s+(.+)$").find(lower)?.groupValues?.getOrNull(1)
        val hindiOpenSuffix = Regex("^(.+?)\\s+(?:kholo|khol do|open karo|chalao|chalu karo|खोलो)$").find(lower)?.groupValues?.getOrNull(1)
        val appTarget = (openPrefix ?: hindiOpenSuffix)?.trim()
        if (!appTarget.isNullOrBlank() && !appTarget.contains("number")) {
            return PlannedJarvisAction("OPEN_APP", appTarget, "", "")
        }

        // 11. Instant Conversational Greetings & Identity (works even before API key is entered)
        val cleanGreeting = lower.replace(Regex("[^a-zA-Z0-9\\u0900-\\u097F\\s]"), "").trim()
        if (cleanGreeting in setOf(
                "hello", "hi", "hey", "jarvis", "hey jarvis", "hello jarvis", "hi jarvis",
                "namaste", "namaskar", "ram ram", "suno", "सुनो", "नमस्ते", "हेलो", "हाय"
            )
        ) {
            return PlannedJarvisAction(
                intent = "LOCAL_GREETING",
                target = "",
                value = "",
                reply = if (isHindiOrHinglish) {
                    "Namaste! Main JARVIS hoon. Aap mujhse app kholne, flashlight ya volume control karne, screen numbers dikhane, ya koi bhi sawaal poochne ke liye bol sakte hain."
                } else {
                    "Hello! JARVIS is online and listening. Ask me anything or command me to open apps, show screen numbers, toggle flashlight, or check battery."
                }
            )
        }

        if (cleanGreeting in setOf(
                "how are you", "kaise ho", "kaisa hai", "kya haal hai", "kya chal raha hai",
                "who are you", "tum kaun ho", "aap kaun ho", "तुम कौन हो", "कैसे हो"
            )
        ) {
            return PlannedJarvisAction(
                intent = "LOCAL_GREETING",
                target = "",
                value = "",
                reply = if (isHindiOrHinglish) {
                    "Main bilkul theek hoon aur aapke phone ke sabhi systems online hain. Bataiye aaj kya karna hai?"
                } else {
                    "All systems are operational. I am JARVIS, your hands-free Android AI voice assistant. How can I help you?"
                }
            )
        }

        return null
    }

    fun containsHindiCue(lowerText: String): Boolean {
        if (lowerText.any { it in '\u0900'..'\u097F' }) return true
        val hinglishCues = listOf(
            "kholo", "karo", "dikhao", "hatao", "dabao", "badhao", "kam", "band",
            "kitni", "hai", "kya", "padho", "wapas", "neeche", "upar", "batao", "chalao"
        )
        return hinglishCues.any { cue ->
            Regex("\\b${Regex.escape(cue)}\\b").containsMatchIn(lowerText)
        }
    }
}
