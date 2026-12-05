package com.example.data.contacts

import android.content.Context
import android.net.Uri
import android.provider.ContactsContract
import com.example.data.firebase.PhoneNumberUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Privacy-minimized local contact phone reader.
 *
 * Strict compliance invariants:
 * - NEVER called automatically on app launch or background sync.
 * - Reads ONLY phone numbers (`ContactsContract.CommonDataKinds.Phone.NUMBER`) — never emails,
 *   postal addresses, notes, or calendar data.
 * - Normalizes locally to E.164 and deduplicates in memory; never persists raw address books.
 */
object DeviceContactsReader {

    suspend fun readNormalizedPhoneNumbers(
        context: Context,
        defaultCountryDialCode: String = "+91",
        maxNumbers: Int = 500
    ): List<String> = withContext(Dispatchers.IO) {
        val result = linkedSetOf<String>()
        val projection = arrayOf(ContactsContract.CommonDataKinds.Phone.NUMBER)
        val cursor = runCatching {
            context.contentResolver.query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                projection,
                null,
                null,
                null
            )
        }.getOrNull()

        cursor?.use { c ->
            val numberCol = c.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)
            if (numberCol >= 0) {
                while (c.moveToNext() && result.size < maxNumbers) {
                    val raw = c.getString(numberCol) ?: continue
                    val e164 = PhoneNumberUtils.normalizeRawContactNumber(raw, defaultCountryDialCode)
                    if (e164 != null) {
                        result.add(e164)
                    }
                }
            }
        }
        result.toList()
    }

    /**
     * Zero-permission fallback: resolves a single phone number selected by the user via
     * Android's system Contact Picker (`ActivityResultContracts.PickContact`).
     */
    suspend fun readSinglePickedContactPhone(
        context: Context,
        contactUri: Uri,
        defaultCountryDialCode: String = "+91"
    ): String? = withContext(Dispatchers.IO) {
        // First inspect if the picker returned a CommonDataKinds.Phone URI directly
        val directPhone = runCatching {
            context.contentResolver.query(
                contactUri,
                arrayOf(ContactsContract.CommonDataKinds.Phone.NUMBER),
                null,
                null,
                null
            )?.use { c ->
                val idx = c.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)
                if (idx >= 0 && c.moveToFirst()) c.getString(idx) else null
            }
        }.getOrNull()

        if (!directPhone.isNullOrBlank()) {
            return@withContext PhoneNumberUtils.normalizeRawContactNumber(directPhone, defaultCountryDialCode)
        }

        // Otherwise resolve contact _ID and query its primary phone number (requires READ_CONTACTS if not phone-typed URI)
        val contactId = runCatching {
            context.contentResolver.query(
                contactUri,
                arrayOf(ContactsContract.Contacts._ID),
                null,
                null,
                null
            )?.use { c ->
                val idx = c.getColumnIndex(ContactsContract.Contacts._ID)
                if (idx >= 0 && c.moveToFirst()) c.getString(idx) else null
            }
        }.getOrNull() ?: return@withContext null

        val rawPhone = runCatching {
            context.contentResolver.query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                arrayOf(ContactsContract.CommonDataKinds.Phone.NUMBER),
                "${ContactsContract.CommonDataKinds.Phone.CONTACT_ID} = ?",
                arrayOf(contactId),
                null
            )?.use { c ->
                val idx = c.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)
                if (idx >= 0 && c.moveToFirst()) c.getString(idx) else null
            }
        }.getOrNull() ?: return@withContext null

        PhoneNumberUtils.normalizeRawContactNumber(rawPhone, defaultCountryDialCode)
    }
}
