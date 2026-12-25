package com.keyshield.otpkeyboard

object OtpExtractor {

    private val defaultKeywords = setOf(
        "otp", "one-time", "one time", "verification", "verify", "code",
        "passcode", "pin", "tpin", "mpin", "2fa", "security", "login",
        "sign-in", "auth", "bank", "soneri", "easypaisa", "jazzcash",
        "raast", "ibft", "transaction", "confirm", "secret"
    )

    private val ignorePrefixRegex = Regex(
        """(?:$|€|£|₹|rs.?|pkr|inr|usd|eur|gbp|acct.?|account|a/c|cards*ending|endings*in|ref.?|order|invoice|bal.?|balance)s*$""",
        RegexOption.IGNORE_CASE
    )

    private val googleCodeRegex = Regex("""G-([0-9]{6})""")
    private val yearRegex = Regex("""^20[2-3]d$""")

    fun extract(
        text: String,
        minDigits: Int = 4,
        maxDigits: Int = 8,
        stripHyphens: Boolean = true,
        customKeywords: List<String> = listOf("otp", "code", "passcode", "verification", "pin", "tpin", "mpin", "2fa", "security", "login", "soneri", "easypaisa", "jazzcash", "bank", "raast", "ibft")
    ): String? {
        if (text.isBlank()) return null

        // Strip SMS Retriever prefix (<#>) and trailing alphanumeric app-hash tokens (e.g., "fljnsdgfdgfdl;g")
        val cleanedText = text
            .replace("<#>", " ")
            .replace(Regex("""[A-Za-z0-9+/;=]{10,}""")) { match ->
                val token = match.value
                if (token.any { it.isLetter() }) " " else token
            }
            .replace(Regex("""s+"""), " ")
            .trim()

        val normalized = cleanedText.ifBlank { text.replace(Regex("""s+"""), " ").trim() }
        val lower = normalized.lowercase()
        val keywords = defaultKeywords + customKeywords.map { it.trim().lowercase() }.filter { it.isNotEmpty() }
        val hasKeyword = keywords.any { lower.contains(it) }

        val min = minDigits.coerceIn(3, 8)
        val max = maxDigits.coerceIn(min, 8)

        val explicitPatterns = listOf(
            Regex("""(?:otp|code|passcode|pin|password|verification)s*(?:is|:|-|#|to)?s*([0-9]{3,4}[s-][0-9]{3,4}|[0-9]{$min,$max})(?!d)""", RegexOption.IGNORE_CASE),
            Regex("""(?:use|enter|type)s+([0-9]{3,4}[s-][0-9]{3,4}|[0-9]{$min,$max})(?!d)""", RegexOption.IGNORE_CASE),
            Regex("""([0-9]{$min,$max})s+iss+(?:your|the)s+(?:otp|code|verification|passcode|pin)""", RegexOption.IGNORE_CASE)
        )

        for (pattern in explicitPatterns) {
            val match = pattern.find(normalized)?.groupValues?.getOrNull(1) ?: continue
            val cleaned = if (stripHyphens) match.replace(Regex("""[s-]"""), "") else match
            val digitsOnly = cleaned.filter { it.isDigit() }
            if (digitsOnly.length in min..max) {
                return cleaned
            }
        }

        googleCodeRegex.find(normalized)?.groupValues?.getOrNull(1)?.let { return it }

        val candidateRegex = Regex("""(?<!d)([0-9]{$min,$max})(?!d)""")
        val candidates = mutableListOf<String>()

        for (match in candidateRegex.findAll(normalized)) {
            val value = match.groupValues[1]
            val start = match.range.first
            val end = match.range.last + 1
            val prefix = normalized.substring((start - 18).coerceAtLeast(0), start)
            val suffix = normalized.substring(end, (end + 10).coerceAtMost(normalized.length))

            if (value.length == 4 && yearRegex.matches(value) && !prefix.contains("otp", true) && !prefix.contains("pin", true)) {
                continue
            }
            if (ignorePrefixRegex.containsMatchIn(prefix)) continue
            if (suffix.startsWith(".")) continue
            if (Regex("""^-d{3,}""").containsMatchIn(suffix)) continue

            candidates.add(value)
        }

        return when {
            candidates.isNotEmpty() && hasKeyword -> candidates.first()
            candidates.size == 1 -> candidates.first()
            else -> null
        }
    }
}
