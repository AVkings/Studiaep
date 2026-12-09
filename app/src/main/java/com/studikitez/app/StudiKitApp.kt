package com.studikitez.app

import android.app.Application
import android.content.Context
import com.studikitez.app.data.ApiClient
import com.studikitez.app.data.AuthManager
import com.studikitez.app.data.FirestoreRepo
import com.studikitez.app.data.SessionStore
import com.studikitez.app.push.Notifications
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

object Graph {
  lateinit var context: Context
    private set
  val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
  val api: ApiClient by lazy { ApiClient() }
  val store: SessionStore by lazy { SessionStore(context) }
  val auth: AuthManager by lazy { AuthManager(api, store) }
  val repo: FirestoreRepo by lazy { FirestoreRepo(store) }

  fun init(app: Context) {
    context = app.applicationContext
  }
}

class StudiKitApp : Application() {
  override fun onCreate() {
    super.onCreate()
    Graph.init(this)
    Notifications.channels(this)
  }
}
