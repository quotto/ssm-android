package com.simplesubscriptionmanager.network

import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.tasks.await

class FirebaseAnonymousAuthProvider(
    private val firebaseAuth: FirebaseAuth = FirebaseAuth.getInstance(),
) : IdTokenProvider {
    override suspend fun getIdToken(): String = getIdToken(forceRefresh = false)

    override suspend fun refreshIdToken(): String = getIdToken(forceRefresh = true)

    private suspend fun getIdToken(forceRefresh: Boolean): String {
        val user = firebaseAuth.currentUser ?: firebaseAuth.signInAnonymously().await().user
            ?: throw PresetApiException(ApiFailureKind.AUTHENTICATION, "Authentication failed")
        if (!user.isAnonymous) {
            throw PresetApiException(ApiFailureKind.AUTHENTICATION, "Authentication failed")
        }
        val token = user.getIdToken(forceRefresh).await().token
            ?: throw PresetApiException(ApiFailureKind.AUTHENTICATION, "Authentication failed")
        if (token.isBlank() || token.any { it == '\r' || it == '\n' }) {
            throw PresetApiException(ApiFailureKind.AUTHENTICATION, "Authentication failed")
        }
        return token
    }
}
