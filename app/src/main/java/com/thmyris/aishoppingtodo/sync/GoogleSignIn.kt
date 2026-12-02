package com.thmyris.aishoppingtodo.sync

import android.app.Activity
import android.content.Context
import android.util.Log
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.NoCredentialException
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.GoogleAuthProvider
import kotlinx.coroutines.tasks.await

/** "Sign in with Google" through Android's Credential Manager, then into Firebase Auth. */
object GoogleSignIn {
    private const val TAG = "GoogleSignIn"

    /** Returns null when signed in or cancelled, otherwise a short message for the user. */
    suspend fun signIn(activity: Activity): String? {
        // Generated from google-services.json by the google-services Gradle plugin.
        @Suppress("DiscouragedApi")
        val res = activity.resources.getIdentifier("default_web_client_id", "string", activity.packageName)
        if (res == 0) return "Cloud sync isn't set up in this build."

        val request = GetCredentialRequest.Builder()
            .addCredentialOption(GetSignInWithGoogleOption.Builder(activity.getString(res)).build())
            .build()
        return try {
            val credential = CredentialManager.create(activity).getCredential(activity, request).credential
            if (credential !is CustomCredential ||
                credential.type != GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
            ) return "Sign-in failed: unexpected answer from Google."
            val idToken = GoogleIdTokenCredential.createFrom(credential.data).idToken
            FirebaseAuth.getInstance().signInWithCredential(GoogleAuthProvider.getCredential(idToken, null)).await()
            null
        } catch (_: GetCredentialCancellationException) {
            null
        } catch (_: NoCredentialException) {
            "No Google account on this device. Add one in Android Settings."
        } catch (e: GetCredentialException) {
            Log.w(TAG, "Credential Manager", e)
            "Sign-in failed: ${e.message ?: e.type}"
        } catch (e: Exception) {
            Log.w(TAG, "Firebase sign-in", e)
            "Sign-in failed: ${e.message ?: "unknown error"}"
        }
    }

    suspend fun signOut(context: Context) {
        FirebaseAuth.getInstance().signOut()
        try {
            CredentialManager.create(context).clearCredentialState(ClearCredentialStateRequest())
        } catch (e: Exception) {
            Log.w(TAG, "clearCredentialState", e)
        }
    }
}
