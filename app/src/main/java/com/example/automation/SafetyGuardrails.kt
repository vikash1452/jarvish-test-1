package com.example.automation

data class SafetyAssessment(
    val isSensitive: Boolean,
    val riskCategory: String = "",
    val matchedKeyword: String = "",
    val reason: String = ""
)

/**
 * Safety-first guardrail engine matching h4harshill/jarvis-android:
 * blocks auto-tapping high-risk actions (payments, sends, calls, deletes, bookings, ads)
 * until explicit manual tap or verbal confirmation.
 */
object SafetyGuardrails {

    private data class RiskRule(
        val category: String,
        val explanation: String,
        val keywords: List<String>
    )

    private val riskRules = listOf(
        RiskRule(
            category = "FINANCIAL / PAYMENT",
            explanation = "Blocks accidental UPI transfers, checkouts, or purchases.",
            keywords = listOf(
                "pay", "payment", "upi", "transfer", "checkout", "buy now", "purchase",
                "place order", "order now", "confirm payment", "proceed to pay", "send money",
                "recharge", "भुगतान", "पेमेंट", "पैसे भेजें", "खरीदें"
            )
        ),
        RiskRule(
            category = "DESTRUCTIVE ACTION",
            explanation = "Prevents accidental deletion, removal, or app uninstallation.",
            keywords = listOf(
                "delete", "remove", "uninstall", "erase", "format", "reset", "clear all",
                "permanently", "trash", "हटाएं", "डिलीट", "मिटाएं"
            )
        ),
        RiskRule(
            category = "COMMUNICATION / SEND",
            explanation = "Prevents unintended calls, messages, or form submissions.",
            keywords = listOf(
                "send", "call", "dial", "submit", "post", "publish", "reply",
                "भेजें", "कॉल", "सेंड"
            )
        ),
        RiskRule(
            category = "BOOKING / COMMITMENT",
            explanation = "Prevents unintended ticket, cab, or hotel bookings.",
            keywords = listOf(
                "book", "book now", "confirm booking", "reserve", "subscribe", "confirm",
                "बुक करें", "कन्फर्म"
            )
        ),
        RiskRule(
            category = "ADVERTISEMENT / SPONSORED",
            explanation = "Prevents accidental taps on sponsored ads or external banners.",
            keywords = listOf(
                "sponsored", "advertisement", "ad ·", "promoted", "install ad"
            )
        )
    )

    private val confirmPhrases = setOf(
        "confirm", "yes", "haan", "han", "ha", "proceed", "ok", "okay", "do it",
        "karo", "kar do", "haan karo", "हाँ", "हां", "ठीक है", "कन्फर्म"
    )

    private val cancelPhrases = setOf(
        "cancel", "no", "nahi", "nahin", "stop", "abort", "mat karo", "ruko",
        "rehne do", "नहीं", "रद्द", "रुको", "कैंसल"
    )

    fun assess(label: String): SafetyAssessment {
        val normalized = label.trim().lowercase()
        if (normalized.isBlank()) return SafetyAssessment(isSensitive = false)

        for (rule in riskRules) {
            for (keyword in rule.keywords) {
                val matched = if (keyword.length <= 3 && keyword.all { it.isLetter() }) {
                    Regex("\\b${Regex.escape(keyword)}\\b").containsMatchIn(normalized)
                } else {
                    normalized.contains(keyword)
                }
                if (matched) {
                    return SafetyAssessment(
                        isSensitive = true,
                        riskCategory = rule.category,
                        matchedKeyword = keyword,
                        reason = rule.explanation
                    )
                }
            }
        }
        return SafetyAssessment(isSensitive = false)
    }

    fun isVerbalConfirmation(utterance: String): Boolean {
        val clean = utterance.trim().lowercase()
        return confirmPhrases.any { phrase ->
            clean == phrase || clean.startsWith("$phrase ") || clean.endsWith(" $phrase")
        }
    }

    fun isVerbalCancellation(utterance: String): Boolean {
        val clean = utterance.trim().lowercase()
        return cancelPhrases.any { phrase ->
            clean == phrase || clean.startsWith("$phrase ") || clean.endsWith(" $phrase")
        }
    }
}
