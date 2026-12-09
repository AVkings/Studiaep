package com.studikitez.app.push

import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import com.studikitez.app.Graph
import kotlinx.coroutines.launch

class PushService : FirebaseMessagingService() {
  override fun onNewToken(token: String) {
    Graph.init(applicationContext)
    Graph.scope.launch {
      Graph.store.setFcmToken(token)
      val session = Graph.store.current()
      if (session.signedIn) {
        runCatching { Graph.api.registerDevice(token, session, Graph.store.deviceId()) }
        runCatching { com.google.firebase.messaging.FirebaseMessaging.getInstance().subscribeToTopic("all") }
      }
    }
  }

  override fun onMessageReceived(message: RemoteMessage) {
    val data = message.data
    val n = message.notification
    val type = data["type"].orEmpty().ifBlank { "general" }
    val title = n?.title ?: data["title"].orEmpty().ifBlank { "StudiKitEZ" }
    val body = n?.body ?: data["body"].orEmpty()
    val route = data["route"].orEmpty()
    val image = data["image"].orEmpty().ifBlank { n?.imageUrl?.toString().orEmpty() }
    val superNotification = data["super"] == "true" || type == "super" || type == "force"
    val callId = data["callId"].orEmpty().ifBlank { data["call_id"].orEmpty() }
    val video = data["video"] == "true" || data["callType"] == "video"
    val from = data["from"].orEmpty()
    Notifications.show(
      this, title, body, route, type, image,
      superNotification = superNotification,
      callId = callId,
      callVideo = video,
      callFrom = from,
    )
  }
}
