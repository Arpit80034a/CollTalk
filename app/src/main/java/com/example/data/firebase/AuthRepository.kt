package com.example.data.firebase

import android.app.Activity
import android.content.Context
import androidx.credentials.CredentialManager
import androidx.credentials.GetCredentialRequest
import com.example.R
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.firebase.Firebase
import com.google.firebase.FirebaseException
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.FirebaseTooManyRequestsException
import com.google.firebase.auth.AuthCredential
import com.google.firebase.auth.EmailAuthProvider
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException
import com.google.firebase.auth.FirebaseAuthInvalidUserException
import com.google.firebase.auth.FirebaseAuthRecentLoginRequiredException
import com.google.firebase.auth.FirebaseAuthUserCollisionException
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.auth.PhoneAuthCredential
import com.google.firebase.auth.PhoneAuthOptions
import com.google.firebase.auth.PhoneAuthProvider
import com.google.firebase.auth.auth
import kotlinx.coroutines.tasks.await
import java.util.concurrent.TimeUnit

data class PhoneOtpSession(
    val verificationId: String,
    val resendToken: PhoneAuthProvider.ForceResendingToken?,
    val phoneE164: String,
    val sentAtMillis: Long = System.currentTimeMillis()
)

data class LinkedProvidersSummary(
    val uid: String = "",
    val hasGoogle: Boolean = false,
    val hasPhone: Boolean = false,
    val hasEmailPassword: Boolean = false,
    val email: String? = null,
    val emailVerified: Boolean = false,
    val phoneNumber: String? = null
)

/**
 * Production multi-provider Firebase Authentication service for CollTalk.
 *
 * Supports:
 * - Real Firebase Phone OTP (`PhoneAuthProvider.verifyPhoneNumber` — never simulated or hardcoded)
 * - Google Sign-In via Jetpack Credential Manager (`GetSignInWithGoogleOption`)
 * - Email & Password registration, sign-in, verification, and recovery
 * - Safe single-UID account linking across all three providers without automatic unverified merging
 * - Reauthentication for sensitive actions (change phone, change email, account deletion)
 */
object AuthRepository {
    private val auth: FirebaseAuth
        get() = Firebase.auth

    fun currentLinkedProviders(user: FirebaseUser? = auth.currentUser): LinkedProvidersSummary {
        if (user == null) return LinkedProvidersSummary()
        val providerIds = user.providerData.map { it.providerId }.toSet()
        return LinkedProvidersSummary(
            uid = user.uid,
            hasGoogle = GoogleAuthProvider.PROVIDER_ID in providerIds,
            hasPhone = PhoneAuthProvider.PROVIDER_ID in providerIds,
            hasEmailPassword = EmailAuthProvider.PROVIDER_ID in providerIds,
            email = user.email,
            emailVerified = user.isEmailVerified,
            phoneNumber = user.phoneNumber
        )
    }

    // =========================================================================
    // 1. PHONE NUMBER OTP AUTHENTICATION (REAL FIREBASE AUTH ONLY)
    // =========================================================================
    fun requestPhoneOtp(
        activity: Activity,
        e164Phone: String,
        resendToken: PhoneAuthProvider.ForceResendingToken? = null,
        onCodeSent: (PhoneOtpSession) -> Unit,
        onAutoVerified: (PhoneAuthCredential) -> Unit,
        onFailed: (String) -> Unit
    ) {
        if (!PhoneNumberUtils.isValidE164(e164Phone)) {
            onFailed("Enter a valid mobile number with country code (e.g. +919876543210).")
            return
        }

        val callbacks = object : PhoneAuthProvider.OnVerificationStateChangedCallbacks() {
            override fun onVerificationCompleted(credential: PhoneAuthCredential) {
                onAutoVerified(credential)
            }

            override fun onVerificationFailed(e: FirebaseException) {
                onFailed(mapAuthError(e))
            }

            override fun onCodeSent(
                verificationId: String,
                token: PhoneAuthProvider.ForceResendingToken
            ) {
                onCodeSent(
                    PhoneOtpSession(
                        verificationId = verificationId,
                        resendToken = token,
                        phoneE164 = e164Phone
                    )
                )
            }
        }

        val builder = PhoneAuthOptions.newBuilder(auth)
            .setPhoneNumber(e164Phone)
            .setTimeout(60L, TimeUnit.SECONDS)
            .setActivity(activity)
            .setCallbacks(callbacks)

        if (resendToken != null) {
            builder.setForceResendingToken(resendToken)
        }

        PhoneAuthProvider.verifyPhoneNumber(builder.build())
    }

    suspend fun signInWithPhoneCode(verificationId: String, smsCode: String): Result<FirebaseUser> {
        val cleanCode = smsCode.filter { it.isDigit() }
        if (cleanCode.length != 6) {
            return Result.failure(IllegalArgumentException("Enter the 6-digit verification code sent by SMS."))
        }
        val credential = PhoneAuthProvider.getCredential(verificationId, cleanCode)
        return signInWithPhoneCredential(credential)
    }

    suspend fun signInWithPhoneCredential(credential: PhoneAuthCredential): Result<FirebaseUser> {
        return try {
            val result = auth.signInWithCredential(credential).await()
            val user = result.user ?: throw IllegalStateException("Phone sign-in completed without a user session.")
            Result.success(user)
        } catch (e: Exception) {
            Result.failure(IllegalStateException(mapAuthError(e), e))
        }
    }

    suspend fun linkPhoneCode(verificationId: String, smsCode: String): Result<FirebaseUser> {
        val cleanCode = smsCode.filter { it.isDigit() }
        if (cleanCode.length != 6) {
            return Result.failure(IllegalArgumentException("Enter the 6-digit verification code."))
        }
        return linkPhoneCredential(PhoneAuthProvider.getCredential(verificationId, cleanCode))
    }

    suspend fun linkPhoneCredential(credential: PhoneAuthCredential): Result<FirebaseUser> {
        val user = auth.currentUser ?: return Result.failure(IllegalStateException("Sign in first to link a phone number."))
        return try {
            val result = user.linkWithCredential(credential).await()
            Result.success(result.user ?: user)
        } catch (e: Exception) {
            Result.failure(IllegalStateException(mapAuthError(e), e))
        }
    }

    suspend fun updatePhoneNumberWithCode(verificationId: String, smsCode: String): Result<Unit> {
        val cleanCode = smsCode.filter { it.isDigit() }
        if (cleanCode.length != 6) {
            return Result.failure(IllegalArgumentException("Enter the 6-digit verification code."))
        }
        return updatePhoneNumberWithCredential(PhoneAuthProvider.getCredential(verificationId, cleanCode))
    }

    suspend fun updatePhoneNumberWithCredential(credential: PhoneAuthCredential): Result<Unit> {
        val user = auth.currentUser ?: return Result.failure(IllegalStateException("Sign in first."))
        return try {
            user.updatePhoneNumber(credential).await()
            user.reload().await()
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(IllegalStateException(mapAuthError(e), e))
        }
    }

    suspend fun reauthenticateWithPhoneCode(verificationId: String, smsCode: String): Result<Unit> {
        val user = auth.currentUser ?: return Result.failure(IllegalStateException("Sign in first."))
        val cleanCode = smsCode.filter { it.isDigit() }
        if (cleanCode.length != 6) {
            return Result.failure(IllegalArgumentException("Enter the 6-digit verification code."))
        }
        return try {
            val credential = PhoneAuthProvider.getCredential(verificationId, cleanCode)
            user.reauthenticate(credential).await()
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(IllegalStateException(mapAuthError(e), e))
        }
    }

    // =========================================================================
    // 2. EMAIL & PASSWORD AUTHENTICATION, VERIFICATION & RECOVERY
    // =========================================================================
    suspend fun registerWithEmail(email: String, password: String): Result<FirebaseUser> {
        val cleanEmail = email.trim()
        if (!PhoneNumberUtils.isValidEmail(cleanEmail)) {
            return Result.failure(IllegalArgumentException("Enter a valid email address."))
        }
        PhoneNumberUtils.validatePasswordStrength(password)?.let { msg ->
            return Result.failure(IllegalArgumentException(msg))
        }
        return try {
            val result = auth.createUserWithEmailAndPassword(cleanEmail, password).await()
            val user = result.user ?: throw IllegalStateException("Registration completed without a user session.")
            runCatching { user.sendEmailVerification().await() }
            Result.success(user)
        } catch (e: Exception) {
            Result.failure(IllegalStateException(mapAuthError(e), e))
        }
    }

    suspend fun signInWithEmail(email: String, password: String): Result<FirebaseUser> {
        val cleanEmail = email.trim()
        if (!PhoneNumberUtils.isValidEmail(cleanEmail)) {
            return Result.failure(IllegalArgumentException("Enter a valid email address."))
        }
        if (password.isBlank()) {
            return Result.failure(IllegalArgumentException("Enter your password."))
        }
        return try {
            val result = auth.signInWithEmailAndPassword(cleanEmail, password).await()
            val user = result.user ?: throw IllegalStateException("Sign-in completed without a user session.")
            Result.success(user)
        } catch (e: Exception) {
            Result.failure(IllegalStateException(mapAuthError(e), e))
        }
    }

    suspend fun sendEmailVerification(): Result<Unit> {
        val user = auth.currentUser ?: return Result.failure(IllegalStateException("Sign in first."))
        return try {
            user.sendEmailVerification().await()
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(IllegalStateException(mapAuthError(e), e))
        }
    }

    suspend fun reloadCurrentUser(): Result<FirebaseUser?> {
        val user = auth.currentUser ?: return Result.success(null)
        return try {
            user.reload().await()
            Result.success(auth.currentUser)
        } catch (e: Exception) {
            Result.failure(IllegalStateException(mapAuthError(e), e))
        }
    }

    suspend fun sendPasswordReset(email: String): Result<Unit> {
        val cleanEmail = email.trim()
        if (!PhoneNumberUtils.isValidEmail(cleanEmail)) {
            return Result.failure(IllegalArgumentException("Enter a valid email address to reset your password."))
        }
        return try {
            auth.sendPasswordResetEmail(cleanEmail).await()
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(IllegalStateException(mapAuthError(e), e))
        }
    }

    suspend fun linkEmailPassword(email: String, password: String): Result<FirebaseUser> {
        val user = auth.currentUser ?: return Result.failure(IllegalStateException("Sign in first to link an email."))
        val cleanEmail = email.trim()
        if (!PhoneNumberUtils.isValidEmail(cleanEmail)) {
            return Result.failure(IllegalArgumentException("Enter a valid email address."))
        }
        PhoneNumberUtils.validatePasswordStrength(password)?.let { msg ->
            return Result.failure(IllegalArgumentException(msg))
        }
        return try {
            val credential = EmailAuthProvider.getCredential(cleanEmail, password)
            val result = user.linkWithCredential(credential).await()
            runCatching { (result.user ?: user).sendEmailVerification().await() }
            Result.success(result.user ?: user)
        } catch (e: Exception) {
            Result.failure(IllegalStateException(mapAuthError(e), e))
        }
    }

    suspend fun reauthenticateWithEmail(email: String, password: String): Result<Unit> {
        val user = auth.currentUser ?: return Result.failure(IllegalStateException("Sign in first."))
        return try {
            val credential = EmailAuthProvider.getCredential(email.trim(), password)
            user.reauthenticate(credential).await()
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(IllegalStateException(mapAuthError(e), e))
        }
    }

    suspend fun verifyBeforeUpdateEmail(newEmail: String): Result<Unit> {
        val user = auth.currentUser ?: return Result.failure(IllegalStateException("Sign in first."))
        val cleanEmail = newEmail.trim()
        if (!PhoneNumberUtils.isValidEmail(cleanEmail)) {
            return Result.failure(IllegalArgumentException("Enter a valid new email address."))
        }
        return try {
            user.verifyBeforeUpdateEmail(cleanEmail).await()
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(IllegalStateException(mapAuthError(e), e))
        }
    }

    // =========================================================================
    // 3. GOOGLE SIGN-IN, LINKING & REAUTHENTICATION (CREDENTIAL MANAGER)
    // =========================================================================
    suspend fun obtainGoogleAuthCredential(
        context: Context,
        credentialManager: CredentialManager
    ): Result<AuthCredential> {
        val webClientId = context.getString(R.string.default_web_client_id)
        if (webClientId.isBlank() || webClientId.contains("REPLACE_WITH")) {
            return Result.failure(
                IllegalStateException("Google Sign-In OAuth client ID is not configured in google-services.json.")
            )
        }
        return try {
            val googleOption = GetSignInWithGoogleOption.Builder(webClientId).build()
            val request = GetCredentialRequest.Builder().addCredentialOption(googleOption).build()
            val result = credentialManager.getCredential(context, request)
            val idToken = GoogleIdTokenCredential.createFrom(result.credential.data).idToken
            Result.success(GoogleAuthProvider.getCredential(idToken, null))
        } catch (e: Exception) {
            Result.failure(IllegalStateException(mapAuthError(e), e))
        }
    }

    suspend fun linkGoogleAccount(
        context: Context,
        credentialManager: CredentialManager
    ): Result<FirebaseUser> {
        val user = auth.currentUser ?: return Result.failure(IllegalStateException("Sign in first to link Google."))
        val credResult = obtainGoogleAuthCredential(context, credentialManager)
        val credential = credResult.getOrElse { return Result.failure(it) }
        return try {
            val result = user.linkWithCredential(credential).await()
            Result.success(result.user ?: user)
        } catch (e: Exception) {
            Result.failure(IllegalStateException(mapAuthError(e), e))
        }
    }

    suspend fun reauthenticateWithGoogle(
        context: Context,
        credentialManager: CredentialManager
    ): Result<Unit> {
        val user = auth.currentUser ?: return Result.failure(IllegalStateException("Sign in first."))
        val credResult = obtainGoogleAuthCredential(context, credentialManager)
        val credential = credResult.getOrElse { return Result.failure(it) }
        return try {
            user.reauthenticate(credential).await()
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(IllegalStateException(mapAuthError(e), e))
        }
    }

    // =========================================================================
    // 4. SAFE PROVIDER CONFLICT & ERROR MAPPING
    // =========================================================================
    fun mapAuthError(throwable: Throwable): String {
        val msg = throwable.message.orEmpty()
        return when (throwable) {
            is FirebaseAuthUserCollisionException -> when (throwable.errorCode) {
                "ERROR_CREDENTIAL_ALREADY_IN_USE" ->
                    "This phone number, email, or Google account is already linked to another CollTalk account. Accounts are never merged automatically—sign in to the existing account to verify ownership."
                "ERROR_ACCOUNT_EXISTS_WITH_DIFFERENT_CREDENTIAL" ->
                    "An account already exists with this email using a different sign-in method. Sign in with your original method first, then link providers in Account & Security."
                "ERROR_EMAIL_ALREADY_IN_USE" ->
                    "This email address is already registered. Sign in instead or reset your password."
                else ->
                    "This credential is already linked to another account. Sign in with your original provider to verify ownership."
            }

            is FirebaseAuthInvalidCredentialsException -> when (throwable.errorCode) {
                "ERROR_INVALID_VERIFICATION_CODE" -> "Invalid OTP code. Check the 6-digit SMS code and try again."
                "ERROR_SESSION_EXPIRED" -> "This OTP code has expired. Tap Resend Code to request a fresh OTP."
                "ERROR_INVALID_PHONE_NUMBER" -> "Invalid phone number format. Select your country code and enter a valid mobile number."
                "ERROR_WRONG_PASSWORD" -> "Incorrect password. Try again or use Forgot Password."
                "ERROR_INVALID_EMAIL" -> "Please enter a valid email address."
                else -> "Invalid credentials. Check your details and try again."
            }

            is FirebaseAuthInvalidUserException ->
                "No CollTalk account was found for these credentials, or the account has been disabled."

            is FirebaseAuthRecentLoginRequiredException ->
                "For your security, please reauthenticate before making this sensitive account change."

            is FirebaseTooManyRequestsException ->
                "Too many verification attempts or SMS quota reached. Please wait a few minutes before retrying."

            is FirebaseNetworkException ->
                "Network connection lost. Check your internet access and try again."

            else -> when {
                msg.contains("REGION", ignoreCase = true) || msg.contains("SMS_REGION", ignoreCase = true) ->
                    "SMS verification is restricted for this region in Firebase Console SMS policy. Use Google or Email Sign-In, or enable this region in Firebase Auth settings."
                msg.contains("PLAY_INTEGRITY", ignoreCase = true) ||
                    msg.contains("SAFETY_NET", ignoreCase = true) ||
                    msg.contains("app identifier", ignoreCase = true) ||
                    msg.contains("reCAPTCHA", ignoreCase = true) ->
                    "Android app verification failed. Ensure this build's SHA-1 and SHA-256 certificates are registered in Firebase Console and Play Integrity is enabled."
                msg.contains("BILLING_NOT_ENABLED", ignoreCase = true) ->
                    "Phone OTP SMS requires Phone Auth and SMS quotas configured in Firebase Console."
                msg.contains("cancelled", ignoreCase = true) || msg.contains("canceled", ignoreCase = true) ->
                    "Sign-in was cancelled."
                else -> msg.ifBlank { "Authentication failed. Please try again." }
            }
        }
    }
}
