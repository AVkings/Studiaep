package com.studikitez.app.data

import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.SetOptions
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import java.util.concurrent.ConcurrentHashMap

private fun DocumentSnapshot.str(key: String): String = (get(key) as? String) ?: get(key)?.toString().orEmpty()
private fun DocumentSnapshot.long(key: String): Long = when (val v = get(key)) {
  is Number -> v.toLong()
  is String -> v.toLongOrNull() ?: 0L
  else -> 0L
}
private fun DocumentSnapshot.bool(key: String): Boolean = (get(key) as? Boolean) ?: false

class FirestoreRepo(private val store: SessionStore) {
  private val db: FirebaseFirestore by lazy { FirebaseFirestore.getInstance() }
  private val names = ConcurrentHashMap<String, String>()

  // ---------------- profile ----------------

  fun observeProfile(uid: String): Flow<UserProfile?> = callbackFlow {
    val reg = db.collection("users").document(uid).addSnapshotListener { snap, _ ->
      trySend(parseProfile(snap))
    }
    awaitClose { reg.remove() }
  }

  suspend fun profile(uid: String): UserProfile? {
    val snap = runCatching { db.collection("users").document(uid).get().await() }.getOrNull()
    return parseProfile(snap)
  }

  private fun parseProfile(snap: DocumentSnapshot?): UserProfile? {
    if (snap == null || !snap.exists()) return null
    val onboarding = snap.get("onboarding") as? Map<*, *>
    val subscription = snap.get("subscription") as? Map<*, *>
    val gamification = snap.get("gamification") as? Map<*, *>
    val streak = gamification?.get("streak") as? Map<*, *>
    val batches = (onboarding?.get("batches") as? List<*>)?.map { it.toString() } ?: emptyList()
    var expires = (subscription?.get("expiry") as? Number)?.toLong() ?: snap.long("subscriptionExpiresAt")
    if (expires in 1..9_999_999_999L) expires *= 1000
    return UserProfile(
      uid = snap.id,
      name = snap.str("displayName").ifBlank { snap.str("name") },
      email = snap.str("email"),
      mobile = snap.str("mobile"),
      role = snap.str("role").ifBlank { "user" },
      banned = snap.bool("banned"),
      suspended = snap.bool("suspended"),
      strikes = snap.long("strikes").toInt(),
      banReason = snap.str("banReason"),
      suspensionReason = snap.str("suspensionReason"),
      appealStatus = snap.str("appealStatus"),
      premiumActive = (subscription?.get("active") as? Boolean) == true || snap.bool("premiumActive"),
      premiumPlan = (subscription?.get("plan") as? String) ?: snap.str("premiumPlan"),
      premiumUntil = expires,
      profileEffect = snap.str("profileEffect").ifBlank { "none" },
      nameColor = snap.str("nameColor"),
      onboardingDone = onboarding?.get("done") == true,
      batches = batches,
      mainBatch = (onboarding?.get("mainBatch") as? String) ?: snap.str("mainBatch"),
      goal = (onboarding?.get("goal") as? String) ?: "board",
      dailyMinutes = ((onboarding?.get("dailyMinutes") as? Number)?.toInt()) ?: 30,
      contactMobile = snap.str("contactMobile").ifBlank { (onboarding?.get("contactMobile") as? String).orEmpty() },
      xp = ((gamification?.get("xp") as? Number)?.toInt()) ?: 0,
      streak = ((streak?.get("current") as? Number)?.toInt()) ?: 0,
      bestStreak = ((streak?.get("best") as? Number)?.toInt()) ?: 0,
      photo = snap.str("photoURL"),
      locked = snap.bool("locked") || snap.bool("forceLocked"),
      lockReason = snap.str("lockReason").ifBlank { snap.str("forceLockReason") },
    )
  }

  private fun needsOnboarding(profile: UserProfile?, uid: String): Boolean {
    if (profile == null) return true
    val contact = profile.contactMobile.ifBlank { profile.mobile }.filter { it.isDigit() }.takeLast(10)
    return !profile.onboardingDone ||
      profile.displayName.trim().length < 2 ||
      profile.batches.isEmpty() ||
      !Regex("^[6-9]\\d{9}$").matches(contact)
  }

  fun onboardingNeeded(profile: UserProfile?, uid: String): Boolean = needsOnboarding(profile, uid)

  suspend fun saveOnboarding(uid: String, name: String, mobile: String, batches: List<String>, goal: String, minutes: Int) {
    val cleanName = name.trim().replace(Regex("\\s+"), " ").take(40)
    val cleanMobile = mobile.filter { it.isDigit() }.takeLast(10)
    val list = batches.map { it.trim() }.filter { it.isNotBlank() }.distinct().take(12)
    if (cleanName.length < 2) throw IllegalArgumentException("Please enter your name")
    if (!Regex("^[6-9]\\d{9}$").matches(cleanMobile)) throw IllegalArgumentException("Enter a valid 10-digit Indian number")
    if (list.isEmpty()) throw IllegalArgumentException("Choose at least one batch")
    db.collection("users").document(uid).set(
      mapOf(
        "displayName" to cleanName,
        "name" to cleanName,
        "contactMobile" to cleanMobile,
        "onboarding" to mapOf(
          "done" to true,
          "batches" to list,
          "mainBatch" to list.first(),
          "goal" to goal.take(40),
          "dailyMinutes" to minutes.coerceIn(10, 240),
          "reminders" to true,
          "contactMobile" to cleanMobile,
          "updatedAt" to System.currentTimeMillis(),
        ),
        "updatedAt" to System.currentTimeMillis(),
      ),
      SetOptions.merge(),
    ).await()
    names[uid] = cleanName
    runCatching {
      val req = com.google.firebase.auth.UserProfileChangeRequest.Builder().setDisplayName(cleanName).build()
      com.google.firebase.auth.FirebaseAuth.getInstance().currentUser?.updateProfile(req)?.await()
    }
  }

  suspend fun updateStyle(uid: String, effect: String, color: String) {
    db.collection("users").document(uid)
      .set(mapOf("profileEffect" to effect, "nameColor" to color), SetOptions.merge()).await()
  }

  // ---------------- threads / messages ----------------

  private suspend fun userName(uid: String): String {
    names[uid]?.let { return it }
    if (uid.startsWith("phone_")) return "+91 " + uid.removePrefix("phone_")
    val name = runCatching {
      val snap = db.collection("users").document(uid).get().await()
      snap.str("displayName").ifBlank { snap.str("name") }
        .ifBlank { snap.str("email").substringBefore("@") }
    }.getOrDefault("")
    val final = name.ifBlank { uid }.take(40)
    names[uid] = final
    return final
  }

  private fun threadKind(id: String, doc: DocumentSnapshot): String {
    val kind = doc.str("kind")
    if (kind.isNotBlank()) return kind
    if (id == "community" || doc.bool("community")) return "community"
    if (id.startsWith("support__")) return "support"
    return "dm"
  }

  private fun otherUid(id: String, uid: String): String {
    if (id.startsWith("support__")) return uid
    if (id == "community" || !id.contains("__")) return ""
    return id.split("__").firstOrNull { it.isNotBlank() && it != uid }.orEmpty()
  }

  fun observeThreads(uid: String): Flow<List<ThreadSummary>> = callbackFlow {
    var latest: List<ThreadSummary> = emptyList()
    fun emitNow() { trySend(latest.sortedByDescending { it.lastAt }) }
    val reg = db.collection("threads").addSnapshotListener { snap, _ ->
      if (snap == null) return@addSnapshotListener
      latest = snap.documents.mapNotNull { doc ->
        val id = doc.id
        val kind = threadKind(id, doc)
        val mine = id == "community" || id == "support__$uid" ||
          (kind == "dm" && id.contains("__") && id.split("__").contains(uid))
        if (!mine) return@mapNotNull null
        val other = otherUid(id, uid)
        val title = when (kind) {
          "community" -> "Community lounge"
          "support" -> "Studio support"
          else -> if (other.isNotBlank()) names[other] ?: doc.str("title").ifBlank { other } else doc.str("title").ifBlank { "Chat" }
        }
        ThreadSummary(
          id = id,
          title = title,
          lastText = doc.str("lastText"),
          lastAt = doc.long("lastAt"),
          kind = kind,
          otherUid = other,
        )
      }
      emitNow()
      val unknown = latest.map { it.otherUid }.filter { it.isNotBlank() && !names.containsKey(it) }.distinct()
      if (unknown.isNotEmpty()) launch {
        var changed = false
        for (u in unknown) {
          val before = names[u]
          userName(u)
          if (before != names[u]) changed = true
        }
        if (changed) {
          latest = latest.map { t ->
            if (t.otherUid.isNotBlank() && names.containsKey(t.otherUid)) t.copy(title = names[t.otherUid]!!) else t
          }
          emitNow()
        }
      }
    }
    awaitClose { reg.remove() }
  }

  fun observeMessages(threadId: String, uid: String): Flow<List<ChatMessage>> = callbackFlow {
    val reactions = HashMap<String, ListenerRegistration>()
    val cache = HashMap<String, Pair<Map<String, Int>, String>>()
    var messages: List<ChatMessage> = emptyList()

    fun emitNow() {
      trySend(messages.map { m ->
        val c = cache[m.id]
        if (c == null) m else m.copy(reactions = c.first, mine = c.second)
      })
    }

    fun watchReactions(messageId: String) {
      if (reactions.containsKey(messageId)) return
      val reg = db.collection("threads").document(threadId).collection("messages").document(messageId)
        .collection("reactions").addSnapshotListener { snap, _ ->
          val counts = HashMap<String, Int>()
          var mine = ""
          snap?.documents?.forEach { d ->
            val emoji = d.str("emoji")
            if (emoji.isBlank()) return@forEach
            counts[emoji] = (counts[emoji] ?: 0) + 1
            if (d.id == uid) mine = emoji
          }
          cache[messageId] = counts to mine
          emitNow()
        }
      reactions[messageId] = reg
    }

    val reg = db.collection("threads").document(threadId).collection("messages")
      .orderBy("at", Query.Direction.ASCENDING).limitToLast(120)
      .addSnapshotListener { snap, _ ->
        if (snap == null) return@addSnapshotListener
        messages = snap.documents.map { d ->
          ChatMessage(
            id = d.id,
            from = d.str("from"),
            name = d.str("name").ifBlank { if (d.str("authorRole") == "admin") "Studio team" else "Learner" },
            role = d.str("authorRole").ifBlank { "user" },
            text = d.str("text"),
            at = d.long("at"),
          )
        }
        val ids = messages.map { it.id }.toSet()
        reactions.keys.filter { it !in ids }.forEach { reactions.remove(it)?.remove() }
        messages.forEach { watchReactions(it.id) }
        emitNow()
      }
    awaitClose {
      reg.remove()
      reactions.values.forEach { runCatching { it.remove() } }
      reactions.clear()
    }
  }

  suspend fun sendMessage(threadId: String, session: Session, displayName: String, text: String, otherUid: String = "", kind: String = "") {
    val clean = text.trim().take(2000)
    if (clean.isBlank()) return
    val now = System.currentTimeMillis()
    val mid = "${now}_${random(6)}"
    val name = displayName.ifBlank { session.name }.take(40)
    val role = "user"
    db.collection("threads").document(threadId).collection("messages").document(mid)
      .set(mapOf("from" to session.uid, "name" to name, "authorRole" to role, "text" to clean, "at" to now)).await()
    val resolvedKind = kind.ifBlank {
      when {
        threadId == "community" -> "community"
        threadId.startsWith("support__") -> "support"
        else -> "dm"
      }
    }
    db.collection("threads").document(threadId).set(
      mapOf(
        "id" to threadId, "lastText" to clean.take(80), "lastAt" to now,
        "lastBy" to session.uid, "lastRole" to role, "kind" to resolvedKind,
        "community" to (resolvedKind == "community"), "name" to name,
      ),
      SetOptions.merge(),
    ).await()
    if (resolvedKind == "dm" && otherUid.isNotBlank()) {
      runCatching {
        db.collection("users").document(otherUid).collection("inbox").document(mid).set(
          mapOf(
            "from" to session.uid, "fromName" to name, "authorRole" to role,
            "text" to clean.take(200), "at" to now, "read" to false, "kind" to "general", "thread" to threadId,
          ),
          SetOptions.merge(),
        ).await()
      }
    }
  }

  fun dmId(a: String, b: String): String = listOf(a, b).sorted().joinToString("__")

  suspend fun ensureDm(a: String, b: String) {
    val id = dmId(a, b)
    db.collection("threads").document(id).set(
      mapOf("id" to id, "kind" to "dm", "community" to false, "lastAt" to System.currentTimeMillis()),
      SetOptions.merge(),
    ).await()
  }

  suspend fun markRead(threadId: String, uid: String) {
    runCatching {
      db.collection("threads").document(threadId).collection("reads").document(uid)
        .set(mapOf("at" to System.currentTimeMillis()), SetOptions.merge()).await()
    }
  }

  suspend fun typing(threadId: String, uid: String, name: String, active: Boolean) {
    runCatching {
      val ref = db.collection("threads").document(threadId).collection("typing").document(uid)
      if (active) ref.set(mapOf("name" to name.take(40), "at" to System.currentTimeMillis())).await()
      else ref.delete().await()
    }
  }

  fun observeTyping(threadId: String, uid: String): Flow<String> = callbackFlow {
    val reg = db.collection("threads").document(threadId).collection("typing").addSnapshotListener { snap, _ ->
      val now = System.currentTimeMillis()
      val other = snap?.documents?.firstOrNull { it.id != uid && now - it.long("at") < 7000 }
      trySend(other?.str("name").orEmpty())
    }
    awaitClose { reg.remove() }
  }

  suspend fun setMessageReaction(threadId: String, messageId: String, uid: String, emoji: String?) {
    val ref = db.collection("threads").document(threadId).collection("messages").document(messageId).collection("reactions").document(uid)
    if (emoji.isNullOrBlank()) ref.delete().await()
    else ref.set(mapOf("emoji" to emoji, "at" to System.currentTimeMillis())).await()
  }

  // ---------------- community ----------------

  fun observePosts(uid: String): Flow<List<CommunityPost>> = callbackFlow {
    val reactions = HashMap<String, ListenerRegistration>()
    val cache = HashMap<String, Pair<Int, Boolean>>()
    var posts: List<CommunityPost> = emptyList()

    fun emitNow() {
      trySend(posts.map { p ->
        val c = cache[p.id]
        if (c == null) p else p.copy(reactionCount = maxOf(p.reactionCount, c.first), mine = c.second)
      })
    }

    fun watch(postId: String) {
      if (reactions.containsKey(postId)) return
      val reg = db.collection("posts").document(postId).collection("reactions").addSnapshotListener { snap, _ ->
        var mine = false
        snap?.documents?.forEach { if (it.id == uid) mine = true }
        cache[postId] = (snap?.size() ?: 0) to mine
        emitNow()
      }
      reactions[postId] = reg
    }

    val reg = db.collection("posts").orderBy("at", Query.Direction.DESCENDING).limit(60)
      .addSnapshotListener { snap, _ ->
        if (snap == null) return@addSnapshotListener
        posts = snap.documents.map { d ->
          CommunityPost(
            id = d.id,
            uid = d.str("uid"),
            authorName = d.str("authorName").ifBlank { d.str("name") },
            authorRole = d.str("authorRole").ifBlank { "user" },
            title = d.str("title"),
            body = d.str("body").ifBlank { d.str("text") },
            at = d.long("at"),
            profileEffect = d.str("profileEffect"),
            nameColor = d.str("nameColor"),
            premium = d.bool("premiumActive"),
            reactionCount = d.long("likeCount").toInt(),
          )
        }
        val ids = posts.map { it.id }.toSet()
        reactions.keys.filter { it !in ids }.forEach { reactions.remove(it)?.remove() }
        posts.forEach { watch(it.id) }
        emitNow()
      }
    awaitClose {
      reg.remove()
      reactions.values.forEach { runCatching { it.remove() } }
      reactions.clear()
    }
  }

  suspend fun createPost(session: Session, name: String, title: String, body: String, effect: String, color: String, premium: Boolean) {
    val cleanBody = body.trim().take(5000)
    if (cleanBody.isBlank()) throw IllegalArgumentException("Write something first")
    val now = System.currentTimeMillis()
    val id = "${now}_${random(6)}"
    db.collection("posts").document(id).set(
      mapOf(
        "uid" to session.uid,
        "authorName" to name.ifBlank { session.name }.take(40),
        "authorRole" to "user",
        "title" to title.trim().take(120),
        "body" to cleanBody,
        "at" to now,
        "likeCount" to 0,
        "profileEffect" to effect,
        "nameColor" to color,
        "premiumActive" to premium,
      ),
    ).await()
  }

  suspend fun togglePostReaction(postId: String, uid: String, on: Boolean) {
    val ref = db.collection("posts").document(postId).collection("reactions").document(uid)
    if (on) ref.set(mapOf("emoji" to "❤️", "at" to System.currentTimeMillis())).await()
    else ref.delete().await()
  }

  suspend fun leaderboard(): List<LeaderEntry> {
    val snap = runCatching {
      db.collection("users").orderBy("gamification.xp", Query.Direction.DESCENDING).limit(30).get().await()
    }.getOrNull() ?: return emptyList()
    return snap.documents.mapNotNull { d ->
      val g = d.get("gamification") as? Map<*, *> ?: return@mapNotNull null
      val st = g["streak"] as? Map<*, *>
      val sub = d.get("subscription") as? Map<*, *>
      if (d.bool("leaderboardHidden")) return@mapNotNull null
      val premium = (sub?.get("active") as? Boolean) == true || d.str("role") in listOf("admin", "owner")
      LeaderEntry(
        uid = d.id,
        name = d.str("displayName").ifBlank { d.str("name") }.ifBlank { if (d.str("mobile").isBlank()) "Learner" else "+91 " + d.str("mobile") }.take(30),
        xp = ((g["xp"] as? Number)?.toInt()) ?: 0,
        streak = ((st?.get("current") as? Number)?.toInt()) ?: 0,
        role = d.str("role").ifBlank { "user" },
        effect = if (premium) d.str("profileEffect") else "none",
        color = if (premium) d.str("nameColor") else "",
      )
    }
  }

  data class Person(val uid: String, val name: String, val subtitle: String)

  suspend fun searchPeople(query: String, selfUid: String): List<Person> {
    val snap = runCatching { db.collection("users").limit(250).get().await() }.getOrNull() ?: return emptyList()
    val q = query.trim().lowercase()
    return snap.documents.mapNotNull { d ->
      if (d.id == selfUid) return@mapNotNull null
      val name = d.str("displayName").ifBlank { d.str("name") }
      val mobile = d.str("mobile")
      val email = d.str("email")
      val label = name.ifBlank { if (mobile.isNotBlank()) "+91 $mobile" else email.ifBlank { d.id } }
      val hay = "$label $email $mobile ${d.id}".lowercase()
      if (q.isNotBlank() && !hay.contains(q)) return@mapNotNull null
      Person(d.id, label.take(40), email.ifBlank { if (mobile.isNotBlank()) "+91 $mobile" else "" })
    }.take(30)
  }

  // ---------------- calls ----------------

  suspend fun createCall(fromUid: String, fromName: String, video: Boolean, invitees: List<Pair<String, String>>): String {
    val now = System.currentTimeMillis()
    val id = "${now}_${random(5)}"
    val names = LinkedHashMap<String, String>()
    names[fromUid] = fromName
    invitees.forEach { (uid, name) -> if (uid.isNotBlank()) names[uid] = name }
    val participants = (listOf(fromUid) + invitees.map { it.first }).filter { it.isNotBlank() }.distinct()
    db.collection("calls").document(id).set(
      mapOf(
        "id" to id,
        "from" to fromUid,
        "fromName" to fromName,
        "video" to video,
        "createdAt" to now,
        "status" to "ringing",
        "participants" to participants,
        "names" to names,
        "to" to invitees.firstOrNull()?.first.orEmpty(),
      ),
    ).await()
    return id
  }

  fun observeCall(callId: String): Flow<CallRoom?> = callbackFlow {
    val reg = db.collection("calls").document(callId).addSnapshotListener { snap, _ ->
      if (snap == null || !snap.exists()) return@addSnapshotListener
      val participants = (snap.get("participants") as? List<*>)?.mapNotNull { it?.toString() } ?: emptyList()
      val rawNames = snap.get("names") as? Map<*, *> ?: emptyMap<Any, Any>()
      trySend(
        CallRoom(
          callId = callId,
          from = snap.str("from"),
          fromName = snap.str("fromName"),
          video = snap.bool("video"),
          status = snap.str("status"),
          participants = participants,
          names = rawNames.entries.associate { (k, v) -> k.toString() to v.toString() },
          createdAt = snap.long("createdAt"),
        )
      )
    }
    awaitClose { reg.remove() }
  }

  fun observeCallInvites(uid: String): Flow<List<CallInvite>> = callbackFlow {
    if (uid.isBlank()) {
      trySend(emptyList())
      awaitClose { }
      return@callbackFlow
    }
    val reg = db.collection("calls")
      .whereArrayContains("participants", uid)
      .addSnapshotListener { snap, _ ->
        val now = System.currentTimeMillis()
        val invites = snap?.documents?.mapNotNull { d ->
          val status = d.str("status")
          val from = d.str("from")
          val created = d.long("createdAt")
          if (status != "ringing" || from == uid || created <= 0 || now - created > 120_000) return@mapNotNull null
          val names = d.get("names") as? Map<*, *> ?: emptyMap<Any, Any>()
          CallInvite(
            callId = d.id,
            from = from,
            fromName = names[from]?.toString() ?: "Learner",
            video = d.bool("video"),
            incoming = true,
            participants = (d.get("participants") as? List<*>)?.mapNotNull { it?.toString() } ?: emptyList(),
          )
        }.orEmpty()
        trySend(invites)
      }
    awaitClose { reg.remove() }
  }

  suspend fun joinCall(callId: String, uid: String, name: String, activate: Boolean = true) {
    val fields = mutableMapOf<String, Any>(
      "participants" to com.google.firebase.firestore.FieldValue.arrayUnion(uid),
      "names" to mapOf(uid to name),
    )
    if (activate) fields["status"] = "active"
    db.collection("calls").document(callId).set(fields, SetOptions.merge()).await()
  }

  suspend fun endCall(callId: String) {
    runCatching {
      db.collection("calls").document(callId)
        .set(mapOf("status" to "ended", "endedAt" to System.currentTimeMillis()), SetOptions.merge()).await()
    }
  }

  private fun random(n: Int): String = (1..n).map { "abcdefghijklmnopqrstuvwxyz0123456789".random() }.joinToString("")
}
