package com.example.data.firebase

import com.example.data.model.ConversationIdFactory

data class CountryDialCode(
    val iso: String,
    val name: String,
    val dialCode: String,
    val minDigits: Int = 7,
    val maxDigits: Int = 12
)

object PhoneNumberUtils {
    val supportedCountries: List<CountryDialCode> = listOf(
        CountryDialCode("IN", "India", "+91", 10, 10),
        CountryDialCode("US", "United States", "+1", 10, 10),
        CountryDialCode("CA", "Canada", "+1", 10, 10),
        CountryDialCode("GB", "United Kingdom", "+44", 9, 10),
        CountryDialCode("AE", "United Arab Emirates", "+971", 9, 9),
        CountryDialCode("SG", "Singapore", "+65", 8, 8),
        CountryDialCode("AU", "Australia", "+61", 9, 9),
        CountryDialCode("DE", "Germany", "+49", 9, 11),
        CountryDialCode("FR", "France", "+33", 9, 9),
        CountryDialCode("JP", "Japan", "+81", 9, 10),
        CountryDialCode("BR", "Brazil", "+55", 10, 11),
        CountryDialCode("NG", "Nigeria", "+234", 10, 10),
        CountryDialCode("ID", "Indonesia", "+62", 9, 12),
        CountryDialCode("ZA", "South Africa", "+27", 9, 9)
    )

    private val e164Regex = Regex("^\\+[1-9]\\d{7,14}$")
    private val emailRegex = Regex("^[A-Za-z0-9+_.-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$")

    fun isValidE164(phone: String): Boolean = e164Regex.matches(phone.trim())

    /**
     * Normalizes a country dial code + national mobile number into strict E.164 format.
     * Returns null if invalid.
     */
    fun normalizeToE164(countryDialCode: String, nationalInput: String): String? {
        val trimmedInput = nationalInput.trim()
        if (trimmedInput.isEmpty()) return null

        // If user already entered a full +<country><number>, validate directly
        if (trimmedInput.startsWith("+")) {
            val cleaned = "+" + trimmedInput.drop(1).filter { it.isDigit() }
            return cleaned.takeIf { isValidE164(it) }
        }

        val cleanCode = "+" + countryDialCode.filter { it.isDigit() }
        if (cleanCode.length < 2) return null

        var digits = trimmedInput.filter { it.isDigit() }
        // Strip leading trunk prefix '0' (common in IN/UK/DE/AU local numbers)
        while (digits.startsWith("0") && digits.length > 7) {
            digits = digits.drop(1)
        }
        if (digits.length < 6) return null

        val candidate = "$cleanCode$digits"
        return candidate.takeIf { isValidE164(it) }
    }

    /**
     * Normalizes a raw phone string read from Android ContactsContract into E.164.
     * Handles international `00` prefixes, explicit `+` prefixes, and local numbers.
     */
    fun normalizeRawContactNumber(raw: String, defaultCountryDialCode: String = "+91"): String? {
        val compact = raw.trim().replace(Regex("[\\s\\-().]"), "")
        if (compact.isEmpty()) return null
        if (compact.startsWith("+")) {
            val cleaned = "+" + compact.drop(1).filter { it.isDigit() }
            return cleaned.takeIf { isValidE164(it) }
        }
        if (compact.startsWith("00") && compact.length > 9) {
            val cleaned = "+" + compact.drop(2).filter { it.isDigit() }
            return cleaned.takeIf { isValidE164(it) }
        }
        return normalizeToE164(defaultCountryDialCode, compact)
    }

    /**
     * Deduplicates, normalizes, and partitions local device phone numbers into safe batches
     * capped at [maxBatchSize] (default 100, matching backend `matchContacts` enforcement).
     */
    fun prepareContactBatches(
        rawNumbers: List<String>,
        defaultCountryDialCode: String = "+91",
        maxBatchSize: Int = 100
    ): List<List<String>> {
        val safeCap = maxBatchSize.coerceIn(1, 100)
        val normalized = rawNumbers
            .mapNotNull { normalizeRawContactNumber(it, defaultCountryDialCode) }
            .distinct()
        return if (normalized.isEmpty()) emptyList() else normalized.chunked(safeCap)
    }

    fun isValidEmail(email: String): Boolean = emailRegex.matches(email.trim())

    /**
     * Validates password strength for CollTalk Email/Password accounts.
     * Returns null when valid, or a clear user-facing requirement message.
     */
    fun validatePasswordStrength(password: String): String? {
        if (password.length < 8) return "Password must be at least 8 characters."
        if (!password.any { it.isLetter() }) return "Password must include at least one letter."
        if (!password.any { it.isDigit() }) return "Password must include at least one number."
        return null
    }

    /**
     * Extracts a normalized CollTalk username handle from a QR payload, deep link, or @handle:
     * - https://colltalk.app/@arpit.sharma
     * - colltalk://user/arpit.sharma
     * - @arpit.sharma
     * - arpit.sharma
     */
    fun parseCollTalkProfileHandle(raw: String): String? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null
        val extracted = when {
            trimmed.startsWith("https://colltalk.app/@", ignoreCase = true) ->
                trimmed.substringAfter("/@").substringBefore("?").substringBefore("/")
            trimmed.startsWith("http://colltalk.app/@", ignoreCase = true) ->
                trimmed.substringAfter("/@").substringBefore("?").substringBefore("/")
            trimmed.startsWith("colltalk://user/", ignoreCase = true) ->
                trimmed.substringAfter("colltalk://user/").substringBefore("?").substringBefore("/")
            else -> trimmed
        }
        val normalized = ConversationIdFactory.normalizeUsername(extracted)
        return normalized.takeIf { it.length in 3..40 }
    }

    fun buildCollTalkProfileUrl(username: String): String {
        val normalized = ConversationIdFactory.normalizeUsername(username)
        return "https://colltalk.app/@$normalized"
    }
}
