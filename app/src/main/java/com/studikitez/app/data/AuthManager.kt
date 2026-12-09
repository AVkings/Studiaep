package com.studikitez.app.data

import android.net.Uri
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.tasks.await
import java.util.UUID

class AuthManager(private val api: ApiClient, private val store: SessionStore) {

  suspend fun googleAuthUrl(): Uri {
    val state = UUID.randomUUID().toString().replace("-", "")
    store.setPendingState(state)
    return Uri.parse("${ApiClient.SITE}/app-auth").buildUpon()
      .appendQueryParameter("app", "studikitesz")
      .appendQueryParameter("redirect", "studikitesz://auth")
      .appendQueryParameter("state", state)
      .build()
  }

  suspend fun completeGoogle(uri: Uri): Session {
    val code = uri.getQueryParameter("code")?.takeIf { it.isNotBlank() }
      ?: fragment(uri, "code")
      ?: throw IllegalArgumentException("Sign-in was cancelled or the code is missing")
    val returned = uri.getQueryParameter("state")?.takeIf { it.isNotBlank() } ?: fragment(uri, "state")
    val expected = store.pendingState()
    if (expected.isNotBlank() && !returned.isNullOrBlank() && expected != returned) {
      throw IllegalStateException("Sign-in state mismatch. Please try again.")
    }
    val login = api.exchangeAppLogin(code)
    if (login.session.isBlank()) throw IllegalStateException("Could not create a secure session")
    val session = Session(
      uid = login.uid.ifBlank { "google_${login.email.hashCode()}" },
      provider = "google",
      name = login.name,
      email = login.email,
      mobile = login.mobile,
      photo = login.photo,
      skSession = login.session,
    )
    return activate(session)
  }

  suspend fun verifyOtp(mobile: String, otp: String): Session {
    val deviceId = store.deviceId()
    val sk = api.verifyOtp(mobile, otp, deviceId)
    if (sk.isBlank()) throw IllegalStateException("Verification failed. Please request a new code.")
    val session = Session(uid = "phone_$mobile", provider = "phone", name = "+91 $mobile", mobile = mobile, skSession = sk)
    return activate(session)
  }

  /** Exchanges the backend session for a Firebase custom token so Firestore
      realtime rules see the same uid on the website and the app. */
  suspend fun activate(session: Session): Session {
    var token: String? = null
    if (session.skSession.isNotBlank()) {
      token = runCatching { api.firebaseToken(session) }.getOrNull()
    }
    if (!token.isNullOrBlank()) {
      runCatching { FirebaseAuth.getInstance().signInWithCustomToken(token).await() }
    }
    val fbUid = FirebaseAuth.getInstance().currentUser?.uid
    val final = if (session.uid.isBlank() && !fbUid.isNullOrBlank()) session.copy(uid = fbUid) else session
    store.saveSession(final)
    return final
  }

  suspend fun ensureFirebase(session: Session) {
    if (FirebaseAuth.getInstance().currentUser != null) return
    if (session.skSession.isBlank()) return
    val token = runCatching { api.firebaseToken(session) }.getOrNull() ?: return
    runCatching { FirebaseAuth.getInstance().signInWithCustomToken(token).await() }
  }

  suspend fun signOut() = store.clearSession()

  private fun fragment(uri: Uri, key: String): String? {
    val f = uri.fragment ?: return null
    return f.split("&").map { it.split("=", limit = 2) }
      .firstOrNull { it.size == 2 && it[0] == key }?.get(1)
  }
}
