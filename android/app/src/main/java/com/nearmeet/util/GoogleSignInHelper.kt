package com.nearmeet.util

import android.content.Context
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.NoCredentialException
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential

/**
 * "Continue with Google" via Android's Credential Manager.
 *
 * Needs the Firebase project's Web client ID, which the google-services Gradle plugin turns into the
 * `default_web_client_id` string resource. It is only present once the app's SHA-1 is registered
 * in Firebase and a fresh google-services.json is downloaded, so it's looked up by name: the app
 * still builds without it and shows a clear message instead.
 */
object GoogleSignInHelper {

    class NotConfiguredException : IllegalStateException("Google sign-in is not configured")
    class NoGoogleAccountException : IllegalStateException("No Google account on this device")

    fun webClientId(context: Context): String? {
        val resId = context.resources.getIdentifier("default_web_client_id", "string", context.packageName)
        return if (resId != 0) context.getString(resId).takeIf { it.isNotBlank() } else null
    }

    /**
     * Shows Google's account chooser and returns a Google ID token, or null if the user backed out.
     * [activityContext] must be an Activity context (Compose's LocalContext is one).
     */
    suspend fun requestIdToken(activityContext: Context): String? {
        val clientId = webClientId(activityContext) ?: throw NotConfiguredException()
        val request = GetCredentialRequest.Builder()
            .addCredentialOption(GetSignInWithGoogleOption.Builder(clientId).build())
            .build()
        val result = try {
            CredentialManager.create(activityContext).getCredential(activityContext, request)
        } catch (e: GetCredentialCancellationException) {
            return null
        } catch (e: NoCredentialException) {
            throw NoGoogleAccountException()
        }
        val credential = result.credential
        if (credential is CustomCredential && credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
            return GoogleIdTokenCredential.createFrom(credential.data).idToken
        }
        error("Unexpected credential type: ${credential.type}")
    }

    /** Forget the chosen Google account so the next sign-in shows the chooser again. */
    suspend fun clearState(context: Context) {
        runCatching { CredentialManager.create(context).clearCredentialState(ClearCredentialStateRequest()) }
    }
}
