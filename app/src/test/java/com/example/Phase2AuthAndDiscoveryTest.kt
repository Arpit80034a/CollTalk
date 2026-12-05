package com.example

import com.example.data.firebase.AuthRepository
import com.example.data.firebase.PhoneNumberUtils
import com.example.data.model.CollTalkTaxonomy
import com.example.ui.components.CollTalkQrEncoder
import com.example.ui.screens.CONTACTS_PERMISSION_DISCLOSURE
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * JVM unit tests verifying CollTalk Phase 2 Authentication, E.164 normalization,
 * privacy-preserving contact batching, QR profile encoding/deep-link parsing,
 * age/role compliance (AUTH-13), and pre-permission Contacts disclosure text.
 */
class Phase2AuthAndDiscoveryTest {

    @Test
    fun phoneNormalization_handlesE164AndTrunkZeroAndRejectsInvalid() {
        assertEquals("+919876543210", PhoneNumberUtils.normalizeToE164("+91", "9876543210"))
        assertEquals("+919876543210", PhoneNumberUtils.normalizeToE164("+91", "098765 43210"))
        assertEquals("+14155552671", PhoneNumberUtils.normalizeToE164("+1", "(415) 555-2671"))
        assertEquals("+447700900123", PhoneNumberUtils.normalizeToE164("+91", "+44 7700 900123"))
        assertEquals("+447700900123", PhoneNumberUtils.normalizeRawContactNumber("0044 7700 900123", "+91"))

        assertNull(PhoneNumberUtils.normalizeToE164("+91", "12345"))
        assertNull(PhoneNumberUtils.normalizeToE164("+91", "not-a-phone"))
        assertNull(PhoneNumberUtils.normalizeToE164("+91", ""))
        assertFalse(PhoneNumberUtils.isValidE164("9876543210"))
        assertFalse(PhoneNumberUtils.isValidE164("+0123456789"))
        assertTrue(PhoneNumberUtils.isValidE164("+919876543210"))
    }

    @Test
    fun contactBatching_deduplicatesNormalizesAndCapsAt100() {
        val raw = mutableListOf<String>()
        for (i in 0 until 135) {
            val num = String.format("987654%04d", i)
            raw.add(num)
            if (i < 10) {
                // Duplicate in alternate formatting should collapse to single E.164 entry
                raw.add("+91 $num")
            }
        }
        raw.add("invalid")
        raw.add("123")

        val batches = PhoneNumberUtils.prepareContactBatches(raw, defaultCountryDialCode = "+91", maxBatchSize = 150)
        assertEquals(2, batches.size)
        assertEquals(100, batches[0].size)
        assertEquals(35, batches[1].size)
        assertTrue(batches.flatten().all { PhoneNumberUtils.isValidE164(it) })
        assertEquals(135, batches.flatten().distinct().size)
    }

    @Test
    fun emailAndPasswordValidation_enforcesMinimumSecurityRules() {
        assertTrue(PhoneNumberUtils.isValidEmail("student@university.edu"))
        assertTrue(PhoneNumberUtils.isValidEmail("arpit.sharma+colltalk@gmail.com"))
        assertFalse(PhoneNumberUtils.isValidEmail("not-an-email"))
        assertFalse(PhoneNumberUtils.isValidEmail("missing@tld"))

        assertNull(PhoneNumberUtils.validatePasswordStrength("CollTalk2026"))
        assertNotNull(PhoneNumberUtils.validatePasswordStrength("short1a"))
        assertNotNull(PhoneNumberUtils.validatePasswordStrength("12345678"))
        assertNotNull(PhoneNumberUtils.validatePasswordStrength("OnlyLettersHere"))
    }

    @Test
    fun profileDeepLinkAndQrHandleParsing_supportsAllCanonicalFormats() {
        assertEquals("arpit.sharma", PhoneNumberUtils.parseCollTalkProfileHandle("https://colltalk.app/@Arpit.Sharma"))
        assertEquals("arpit.sharma", PhoneNumberUtils.parseCollTalkProfileHandle("https://colltalk.app/@arpit.sharma?ref=qr"))
        assertEquals("arpit.sharma", PhoneNumberUtils.parseCollTalkProfileHandle("colltalk://user/arpit.sharma"))
        assertEquals("arpit.sharma", PhoneNumberUtils.parseCollTalkProfileHandle("@arpit.sharma"))
        assertEquals("https://colltalk.app/@arpit.sharma", PhoneNumberUtils.buildCollTalkProfileUrl("@Arpit.Sharma"))
        assertNull(PhoneNumberUtils.parseCollTalkProfileHandle("ab"))
        assertNull(PhoneNumberUtils.parseCollTalkProfileHandle(""))
    }

    @Test
    fun qrEncoder_producesDeterministic29x29MatrixWithFinderPatterns() {
        val url = PhoneNumberUtils.buildCollTalkProfileUrl("arpit.sharma")
        val matrix1 = CollTalkQrEncoder.encode(url)
        val matrix2 = CollTalkQrEncoder.encode(url)

        assertEquals(29, matrix1.size)
        assertTrue(matrix1.all { it.size == 29 })
        for (r in 0 until 29) {
            for (c in 0 until 29) {
                assertEquals(matrix1[r][c], matrix2[r][c])
            }
        }
        // Top-left 7x7 finder outer border & center 3x3 dark modules
        assertTrue(matrix1[0][0])
        assertTrue(matrix1[0][6])
        assertTrue(matrix1[6][0])
        assertTrue(matrix1[3][3])
        assertFalse(matrix1[1][1])
        // Top-right and bottom-left finder corners
        assertTrue(matrix1[0][28])
        assertTrue(matrix1[28][0])
    }

    @Test
    fun contactsDisclosureAndMinorSafetyCompliance_matchMandatoryRequirements() {
        assertEquals(
            "Find people you already know who use CollTalk. You can skip this step.",
            CONTACTS_PERMISSION_DISCLOSURE
        )
        assertFalse(
            "School Student must remain excluded from production v1.0 roles (AUTH-13)",
            CollTalkTaxonomy.roles.any { it.equals("School Student", ignoreCase = true) }
        )
    }

    @Test
    fun authErrorMapper_translatesSmsPolicyPlayIntegrityAndBillingErrorsClearly() {
        val regionMsg = AuthRepository.mapAuthError(IllegalStateException("SMS_REGION_NOT_ALLOWED"))
        assertTrue(regionMsg.contains("region", ignoreCase = true))

        val integrityMsg = AuthRepository.mapAuthError(IllegalStateException("PLAY_INTEGRITY_VERIFICATION_FAILED"))
        assertTrue(integrityMsg.contains("SHA-1", ignoreCase = true) || integrityMsg.contains("Play Integrity", ignoreCase = true))

        val billingMsg = AuthRepository.mapAuthError(IllegalStateException("BILLING_NOT_ENABLED"))
        assertTrue(billingMsg.contains("Firebase Console", ignoreCase = true))
    }
}
