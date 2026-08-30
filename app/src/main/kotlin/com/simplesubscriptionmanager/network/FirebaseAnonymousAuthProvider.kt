package com.simplesubscriptionmanager.network

import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.tasks.await

class FirebaseAnonymousAuthProvider(
    private val firebaseAuth: FirebaseAuth = FirebaseAuth.getInstance(),
) : IdTokenProvider {
    override suspend fun getIdToken(): String {
        val user = firebaseAuth.currentUser ?: firebaseAuth.signInAnonymously().await().user
            ?: throw PresetApiException(ApiFailureKind.AUTHENTICATION, "Authentication failed")
        if (!user.isAnonymous) {
            throw PresetApiException(ApiFailureKind.AUTHENTICATION, "Authentication failed")
        }
        val token = user.getIdToken(false).await().token
            ?: throw PresetApiException(ApiFailureKind.AUTHENTICATION, "Authentication failed")
        if (token.isBlank() || token.any { it == '\r' || it == '\n' }) {
            throw PresetApiException(ApiFailureKind.AUTHENTICATION, "Authentication failed")
        }
        return token
    }
}
