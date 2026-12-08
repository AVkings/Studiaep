package com.example.data

import android.net.Uri
import com.example.BuildConfig
import kotlinx.coroutines.flow.Flow
import org.json.JSONArray
import org.json.JSONObject
import java.security.SecureRandom
import java.util.Date

sealed interface AuthGate {
  data object Loading : AuthGate
  data object Unauthenticated : AuthGate
  data class NeedsPhoneProfile(val mobile: String) : AuthGate
  data class NeedsOnboarding(val session: UserSession, val profile: UserProfile?) : AuthGate
  data class Banned(val label: String) : AuthGate
  data class Ready(val session: UserSession, val profile: UserProfile) : AuthGate
}

class StudiKitRepository(
  private val api: StudiKitApiClient,
  private val store: SessionStore,
) {

  val sessionFlow: Flow<UserSession> = store.sessionFlow
  val darkModeFlow: Flow<Boolean> = store.darkModeFlow
  val mainBatchFlow: Flow<String> = store.mainBatchFlow
  val enrolledIdsFlow: Flow<List<String>> = store.enrolledIdsFlow
  val activityFlow: Flow<Map<String, Int>> = store.activityFlow
  val focusSessionsTodayFlow: Flow<Int> = store.focusSessionsTodayFlow
  val themeStyleFlow: Flow<String> = store.themeStyleFlow
  val themeAccentFlow: Flow<String> = store.themeAccentFlow
  val appIconFlow: Flow<String> = store.appIconFlow
  val brandLogoFlow: Flow<String> = store.brandLogoFlow
  val brandLogoNameFlow: Flow<String> = store.brandLogoNameFlow

  suspend fun setDarkMode(enabled: Boolean) = store.setDarkMode(enabled)
  suspend fun setThemeStyle(id: String) = store.setThemeStyle(id)
  suspend fun setThemeAccent(id: String) = store.setThemeAccent(id)
  suspend fun setAppIcon(id: String) = store.setAppIcon(id)

  suspend fun bootstrapGate(): AuthGate {
    val session = store.getSession()
    if (!session.isSignedIn) return AuthGate.Unauthenticated

    return try {
      val profile = fetchUserProfile(session)
      if (profile?.banned == true) {
        val label = profile.mobile.takeIf { it.isNotBlank() }?.let { "+91 $it" }
          ?: profile.email.ifBlank { "This account" }
        return AuthGate.Banned(label)
      }

      if (session.provider == "phone" && (profile == null || profile.displayName.trim().length < 2)) {
        return AuthGate.NeedsPhoneProfile(session.mobile)
      }

      val effectiveProfile = profile ?: UserProfile(
        uid = session.uid,
        displayName = session.displayName,
        email = session.email,
        mobile = session.mobile,
        provider = session.provider,
      )

      store.mergeActivityFromServer(effectiveProfile.activity)

      val onboardingComplete = isOnboardingComplete(effectiveProfile)
      if (!onboardingComplete) {
        val cached = store.getCachedOnboarding(session.uid)
        if (cached != null && cached.done && cached.batches.isNotEmpty() && effectiveProfile.displayName.isNotBlank()) {
          store.saveOnboardingCache(session.uid, cached)
          AuthGate.Ready(session, effectiveProfile.copy(onboarding = cached))
        } else {
          AuthGate.NeedsOnboarding(session, effectiveProfile)
        }
      } else {
        store.saveOnboardingCache(session.uid, effectiveProfile.onboarding)
        AuthGate.Ready(session, effectiveProfile)
      }
    } catch (_: Throwable) {
      val cached = store.getCachedOnboarding(session.uid)
      if (cached != null && cached.done && cached.batches.isNotEmpty()) {
        val fallback = UserProfile(
          uid = session.uid,
          displayName = session.displayName,
          email = session.email,
          mobile = session.mobile,
          contactMobile = cached.contactMobile,
          provider = session.provider,
          onboarding = cached,
        )
        AuthGate.Ready(session, fallback)
      } else {
        AuthGate.NeedsOnboarding(session, null)
      }
    }
  }

  private fun isOnboardingComplete(p: UserProfile): Boolean {
    val hasName = p.displayName.trim().length >= 2
    val hasBatch = p.onboarding.batches.any { it.isNotBlank() }
    val contactDigits = p.contactMobile.ifBlank { p.onboarding.contactMobile }.filter { it.isDigit() }.takeLast(10)
    val hasContact = isValidIndianMobile(contactDigits)
    return p.onboarding.done && hasName && hasBatch && hasContact
  }

  suspend fun fetchUserProfile(session: UserSession): UserProfile? {
    if (!session.isSignedIn) return null
    return if (session.provider == "phone" && session.sessionToken.isNotBlank()) {
      api.getPhoneProfile(session.sessionToken)
    } else {
      val token = ensureFreshIdToken(session)
      api.getFirestoreUserProfile(session.uid, token)
    }
  }

  suspend fun recordAppPresence(session: UserSession) {
    api.recordAppPresence(BuildConfig.VERSION_NAME, buildAuthHeaders(session))
  }

  // ---- Phone OTP Flow ----

  suspend fun sendOtp(rawMobile: String): String {
    val mobile = normalizeIndianMobile(rawMobile)
      ?: throw IllegalArgumentException("Enter a valid 10-digit Indian mobile number")
    val deviceId = store.getOrCreateDeviceId()
    val returnedDev = api.sendOtp(mobile, deviceId)
    if (!returnedDev.isNullOrBlank()) {
      store.saveDeviceId(returnedDev)
    }
    return mobile
  }

  suspend fun verifyOtp(rawMobile: String, otp: String): AuthGate {
    val mobile = normalizeIndianMobile(rawMobile)
      ?: throw IllegalArgumentException("Enter a valid 10-digit Indian mobile number")
    val cleanOtp = otp.trim()
    if (cleanOtp.length < 4) throw IllegalArgumentException("Enter the OTP you received")
    val deviceId = store.getOrCreateDeviceId()
    val res = api.verifyOtp(mobile, cleanOtp, deviceId)
    val uid = "phone_$mobile"
    val session = UserSession(
      uid = uid,
      provider = "phone",
      displayName = "+91 $mobile",
      mobile = mobile,
      sessionToken = res.session,
      idToken = "",
    )
    store.saveSession(session)
    if (res.session.isNotBlank()) {
      runCatching {
        api.postPhoneProfile(res.session, "sync", JSONObject().put("mobile", mobile))
      }
    }
    return bootstrapGate()
  }

  suspend fun saveNewPhoneProfile(name: String, email: String): AuthGate {
    val cleanName = name.trim().replace(Regex("\\s+"), " ").take(40)
    val cleanEmail = email.trim()
    if (cleanName.length < 2) throw IllegalArgumentException("Please enter your name (at least 2 characters)")
    if (!Regex("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$").matches(cleanEmail)) {
      throw IllegalArgumentException("Please enter a valid email address")
    }
    val session = store.getSession()
    if (session.sessionToken.isBlank()) throw IllegalStateException("Phone session missing")
    api.postPhoneProfile(
      session.sessionToken,
      "save-profile",
      JSONObject().put("name", cleanName).put("email", cleanEmail),
    )
    store.saveSession(session.copy(displayName = cleanName, email = cleanEmail))
    return bootstrapGate()
  }

  // ---- Google Browser /app-auth Flow ----

  suspend fun buildAppAuthUrl(): Uri {
    val state = generateRandomState()
    store.setPendingAuthState(state)
    return Uri.parse("${StudiKitApiClient.SITE_BASE}/app-auth").buildUpon()
      .appendQueryParameter("app", "studikitesz")
      .appendQueryParameter("redirect", "studikitesz://auth")
      .appendQueryParameter("state", state)
      .build()
  }

  suspend fun handleAppAuthRedirect(uri: Uri): AuthGate {
    if (uri.scheme != "studikitesz" || uri.host != "auth") {
      throw IllegalArgumentException("Unexpected authorization redirect")
    }
    val error = uri.getQueryParameter("error")
    if (!error.isNullOrBlank()) {
      throw IllegalStateException(error)
    }
    val code = uri.getQueryParameter("code")
      ?.takeIf { it.isNotBlank() }
      ?: parseFragmentParam(uri.fragment, "code")
      ?: throw IllegalArgumentException("Authorization code missing in callback")

    val returnedState = uri.getQueryParameter("state")
      ?.takeIf { it.isNotBlank() }
      ?: parseFragmentParam(uri.fragment, "state")
      .orEmpty()
    val expectedState = store.getPendingAuthState()
    if (expectedState.isNotBlank() && returnedState.isNotBlank() && expectedState != returnedState) {
      throw IllegalStateException("Authorization state mismatch — please retry sign-in")
    }
    return exchangeAppCode(code)
  }

  suspend fun exchangeAppCode(code: String): AuthGate {
    val cleanCode = code.trim()
    if (cleanCode.length < 4) throw IllegalArgumentException("Enter the temporary authorization code")
    val payload = api.exchangeAppLoginCode(cleanCode)
    val uid = payload.uid.ifBlank {
      if (payload.mobile.isNotBlank()) "phone_${payload.mobile}" else ""
    }
    if (uid.isBlank() || (payload.idToken.isBlank() && payload.session.isBlank())) {
      throw IllegalStateException("Authorization exchange did not return a valid session")
    }
    val session = UserSession(
      uid = uid,
      provider = payload.provider,
      displayName = payload.displayName.ifBlank { payload.email.ifBlank { "Learner" } },
      email = payload.email,
      mobile = payload.mobile,
      photoUrl = payload.photoUrl,
      sessionToken = payload.session,
      idToken = payload.idToken,
      refreshToken = payload.refreshToken,
    )
    store.saveSession(session)

    if (session.provider == "google" && session.idToken.isNotBlank()) {
      runCatching {
        val now = System.currentTimeMillis()
        val existing = api.getFirestoreUserProfile(uid, session.idToken)
        if (existing == null) {
          api.upsertFirestoreUser(
            uid = uid,
            idToken = session.idToken,
            fields = mapOf(
              "email" to session.email,
              "displayName" to session.displayName,
              "photoURL" to session.photoUrl,
              "provider" to "google",
              "banned" to false,
              "lastLoginAt" to now,
            ),
          )
        } else {
          api.upsertFirestoreUser(
            uid = uid,
            idToken = session.idToken,
            fields = mapOf("lastLoginAt" to now),
          )
        }
      }
    }
    return bootstrapGate()
  }

  // ---- Onboarding ----

  suspend fun saveOnboarding(
    displayName: String,
    contactMobile: String,
    batchIds: List<String>,
    goal: String,
    dailyMinutes: Int,
    level: String,
    reminders: Boolean,
  ): OnboardingState {
    val session = store.getSession()
    if (!session.isSignedIn) throw IllegalStateException("Please sign in first")

    val cleanName = displayName.trim().replace(Regex("\\s+"), " ").take(40)
    val cleanMobile = normalizeIndianMobile(contactMobile)
      ?: throw IllegalArgumentException("Enter a valid 10-digit Indian contact number")
    val cleanBatches = batchIds.map { it.trim() }.filter { it.isNotBlank() }.distinct().take(12)
    if (cleanName.length < 2) throw IllegalArgumentException("Enter your name (at least 2 characters)")
    if (cleanBatches.isEmpty()) throw IllegalArgumentException("Choose at least one batch")

    val now = System.currentTimeMillis()
    val state = OnboardingState(
      done = true,
      batches = cleanBatches,
      mainBatch = cleanBatches.first(),
      goal = goal.take(40),
      dailyMinutes = dailyMinutes.coerceIn(10, 240),
      reminders = reminders,
      level = level.take(40),
      contactMobile = cleanMobile,
      updatedAt = now,
    )

    if (session.provider == "phone" && session.sessionToken.isNotBlank()) {
      val dataObj = JSONObject().apply {
        put("done", state.done)
        put("batches", JSONArray(state.batches))
        put("mainBatch", state.mainBatch)
        put("goal", state.goal)
        put("dailyMinutes", state.dailyMinutes)
        put("reminders", state.reminders)
        put("level", state.level)
        put("contactMobile", state.contactMobile)
        put("updatedAt", state.updatedAt)
      }
      api.postPhoneProfile(
        session.sessionToken,
        "save-onboarding",
        JSONObject().put("data", dataObj).put("displayName", cleanName),
      )
    } else {
      val token = ensureFreshIdToken(session)
      val onboardingMap = mapOf(
        "done" to state.done,
        "batches" to state.batches,
        "mainBatch" to state.mainBatch,
        "goal" to state.goal,
        "dailyMinutes" to state.dailyMinutes,
        "reminders" to state.reminders,
        "level" to state.level,
        "contactMobile" to state.contactMobile,
        "updatedAt" to state.updatedAt,
      )
      api.upsertFirestoreUser(
        uid = session.uid,
        idToken = token,
        fields = mapOf(
          "displayName" to cleanName,
          "name" to cleanName,
          "contactMobile" to cleanMobile,
          "onboarding" to onboardingMap,
          "updatedAt" to now,
        ),
      )
    }

    store.saveSession(session.copy(displayName = cleanName))
    store.saveOnboardingCache(session.uid, state)
    return state
  }

  // ---- Courses & Media ----

  suspend fun getBatches(force: Boolean = false): List<BatchItem> = api.getAllBatches(force)

  suspend fun getCourseContent(courseId: String, folderId: String = "0"): List<CourseContentItem> {
    val items = api.getCourseContent(courseId, folderId)
    val freeId = if (folderId == "0") {
      items.firstOrNull { !it.isFolder }?.entityId ?: runCatching { api.findFreePreviewId(courseId) }.getOrNull()
    } else {
      runCatching { api.findFreePreviewId(courseId) }.getOrNull()
    }
    return items.map { it.copy(isFree = freeId != null && it.entityId == freeId) }
  }

  suspend fun isFreePreview(courseId: String, contentId: String): Boolean {
    return runCatching { api.findFreePreviewId(courseId) == contentId }.getOrDefault(false)
  }

  suspend fun openMedia(
    courseId: String,
    contentId: String,
    vdcId: String = "",
    title: String = "",
    forceRefresh: Boolean = false,
    customUrl: String = "",
    customFileType: Int = 2,
  ): PlayMediaResult {
    val session = store.getSession()
    if (customUrl.isNotBlank()) {
      if (!session.isSignedIn) throw IllegalStateException("Sign in to access admin-published lessons")
      val uri = Uri.parse(customUrl)
      if (uri.scheme != "https" || uri.host.isNullOrBlank()) {
        throw IllegalArgumentException("This custom lesson has an invalid secure URL")
      }
      return PlayMediaResult(
        fileUrl = customUrl,
        fileType = customFileType,
        title = title,
      )
    }
    if (!session.isSignedIn) {
      val free = isFreePreview(courseId, contentId)
      if (!free) throw IllegalStateException("Sign in required — first lecture of each batch is free")
    }
    val key = api.mintPlaybackKey()
    val headers = buildAuthHeaders(session)
    return api.playMedia(
      courseId = courseId,
      contentId = contentId,
      key = key.key,
      deviceId = key.deviceId,
      authHeaders = headers,
      vdcId = vdcId,
      title = title,
      forceRefresh = forceRefresh,
    )
  }

  suspend fun getLiveClasses(courseId: String, type: String): List<LiveClassItem> {
    val session = store.getSession()
    val key = api.mintPlaybackKey()
    val headers = buildAuthHeaders(session)
    return api.getLiveClasses(courseId, type, key.key, key.deviceId, headers)
  }

  // ---- Progress, XP & Activity Sync ----

  suspend fun getCourseProgress(courseId: String): CourseProgress {
    val session = store.getSession()
    if (!session.isSignedIn) return CourseProgress()
    val token = ensureFreshIdToken(session)
    return runCatching { api.getCourseProgress(session.uid, courseId, token) }
      .getOrDefault(CourseProgress())
  }

  suspend fun markLessonProgress(
    courseId: String,
    contentId: String,
    title: String,
    type: String,
    pct: Int,
    posSeconds: Long = 0L,
    page: Int = 0,
    done: Boolean = false,
  ): GamificationState? {
    val session = store.getSession()
    if (!session.isSignedIn) return null
    val token = ensureFreshIdToken(session)
    val current = runCatching { api.getCourseProgress(session.uid, courseId, token) }.getOrDefault(CourseProgress())
    val old = current.watched[contentId]
    val newlyDone = done && (old?.done != true)
    val updatedItem = WatchedItem(
      pct = maxOf(old?.pct ?: 0, pct),
      posSeconds = maxOf(old?.posSeconds ?: 0L, posSeconds),
      page = maxOf(old?.page ?: 0, page),
      done = (old?.done == true) || done,
      at = System.currentTimeMillis(),
      title = title.ifBlank { old?.title.orEmpty() },
      type = type.ifBlank { old?.type ?: "video" },
    )
    val nextMap = current.watched.toMutableMap().apply { put(contentId, updatedItem) }
    val nextProgress = CourseProgress(
      watched = nextMap,
      lastContentId = contentId,
      lastTitle = title.ifBlank { current.lastTitle },
      updatedAt = System.currentTimeMillis(),
    )
    runCatching { api.saveCourseProgress(session.uid, courseId, nextProgress, token) }

    store.recordActivity(if (newlyDone) 5 else 1)

    if (newlyDone) {
      val profile = runCatching { fetchUserProfile(session) }.getOrNull()
      val g = profile?.gamification ?: GamificationState()
      val xpGain = if (type == "pdf") 5 else 10
      val today = SessionStore.todayKey(Date())
      val yesterday = SessionStore.todayKey(Date(System.currentTimeMillis() - 86_400_000L))
      val nextStreak = if (g.lastActiveDay != today) {
        if (g.lastActiveDay == yesterday) g.streakCurrent + 1 else 1
      } else {
        g.streakCurrent.coerceAtLeast(1)
      }
      val nextBest = maxOf(g.streakBest, nextStreak)
      val nextGamification = GamificationState(
        xp = g.xp + xpGain,
        streakCurrent = nextStreak,
        streakBest = nextBest,
        lastActiveDay = today,
      )
      syncGamificationAndActivity(session, token, nextGamification)
      return nextGamification
    }
    return null
  }

  suspend fun recordFocusCompletion(): GamificationState? {
    store.incrementFocusToday()
    store.recordActivity(3)
    val session = store.getSession()
    if (!session.isSignedIn) return null
    val token = ensureFreshIdToken(session)
    val profile = runCatching { fetchUserProfile(session) }.getOrNull()
    val g = profile?.gamification ?: GamificationState()
    val today = SessionStore.todayKey(Date())
    val yesterday = SessionStore.todayKey(Date(System.currentTimeMillis() - 86_400_000L))
    val nextStreak = if (g.lastActiveDay != today) {
      if (g.lastActiveDay == yesterday) g.streakCurrent + 1 else 1
    } else {
      g.streakCurrent.coerceAtLeast(1)
    }
    val nextGamification = GamificationState(
      xp = g.xp + 15,
      streakCurrent = nextStreak,
      streakBest = maxOf(g.streakBest, nextStreak),
      lastActiveDay = today,
    )
    syncGamificationAndActivity(session, token, nextGamification)
    return nextGamification
  }

  private suspend fun syncGamificationAndActivity(
    session: UserSession,
    token: String?,
    gamification: GamificationState,
  ) {
    val gMap = mapOf(
      "xp" to gamification.xp,
      "streak" to mapOf(
        "current" to gamification.streakCurrent,
        "best" to gamification.streakBest,
        "lastActiveDay" to gamification.lastActiveDay,
      ),
    )
    runCatching {
      api.upsertFirestoreUser(
        uid = session.uid,
        idToken = token,
        fields = mapOf("gamification" to gMap, "activityAt" to System.currentTimeMillis()),
      )
    }
  }

  suspend fun setMainBatch(batchId: String) = store.setMainBatch(batchId)

  suspend fun toggleEnrolledBatch(batchId: String): List<String> = store.toggleEnrolledBatch(batchId)

  // ---- Community & Notes ----

  suspend fun getLeaderboard(): List<LeaderboardEntry> {
    val session = store.getSession()
    val token = ensureFreshIdToken(session)
    return api.getLeaderboard(token)
  }

  suspend fun getCommunityPosts(): List<CommunityPost> {
    val session = store.getSession()
    val token = ensureFreshIdToken(session)
    return api.getCommunityPosts(token)
  }

  suspend fun createPost(title: String, body: String, profileEffect: String, nameColor: String, premiumActive: Boolean) {
    val session = store.getSession()
    if (!session.isSignedIn) throw IllegalStateException("Sign in to post")
    val token = ensureFreshIdToken(session)
    api.createCommunityPost(
      uid = session.uid,
      authorName = session.displayName.ifBlank { "Learner" },
      title = title,
      bodyText = body,
      profileEffect = profileEffect,
      nameColor = nameColor,
      premiumActive = premiumActive,
      idToken = token,
    )
  }

  suspend fun voteOnPoll(postId: String, optionId: String) {
    val session = store.getSession()
    if (!session.isSignedIn) throw IllegalStateException("Sign in to vote")
    val token = ensureFreshIdToken(session)
    api.voteOnPoll(postId, session.uid, optionId, token)
  }

  suspend fun getLectureNotes(courseId: String, contentId: String): List<LectureNoteItem> {
    val session = store.getSession()
    if (!session.isSignedIn) return emptyList()
    val token = ensureFreshIdToken(session)
    return runCatching { api.getLectureNotes(courseId, contentId, session.uid, token) }
      .getOrDefault(emptyList())
  }

  suspend fun addLectureNote(
    courseId: String,
    contentId: String,
    existing: List<LectureNoteItem>,
    text: String,
  ): List<LectureNoteItem> {
    val session = store.getSession()
    if (!session.isSignedIn) throw IllegalStateException("Sign in to save notes")
    val token = ensureFreshIdToken(session)
    return api.saveLectureNote(
      courseId = courseId,
      contentId = contentId,
      uid = session.uid,
      authorName = session.displayName.ifBlank { "Learner" },
      existing = existing,
      newText = text,
      idToken = token,
    )
  }

  suspend fun downloadPdfBytes(url: String): ByteArray = api.downloadPdfBytes(url)

  // ---- Free screens (remote content pages) ----

  suspend fun getFreeScreens(): List<FreeScreenItem> = api.getFreeScreens()

  // ---- App Version Check ----

  suspend fun checkAppUpdate(): AppVersionInfo? {
    val session = store.getSession()
    val token = ensureFreshIdToken(session)
    val latest = runCatching { api.getLatestAppVersion(token) }.getOrNull() ?: return null
    return if (latest.versionCode > BuildConfig.VERSION_CODE) latest else null
  }

  // ---- Admin Notices & Inbox ----

  suspend fun getActiveNotices(): List<AdminNoticeItem> {
    val session = store.getSession()
    if (!session.isSignedIn) return emptyList()
    val token = ensureFreshIdToken(session)
    return runCatching { api.getActiveNotices(session.uid, token) }.getOrDefault(emptyList())
  }

  suspend fun getForceMessage(): ForceMessageItem? {
    val session = store.getSession()
    if (!session.isSignedIn) return null
    val token = ensureFreshIdToken(session)
    val doc = api.getForceMessage(session.uid, token) ?: return null
    val active = doc.optBoolean("active", true)
    val released = doc.optBoolean("released", false)
    val allowLeave = doc.optBoolean("allowLeave", false)
    if (!active || released || allowLeave) return null
    val text = doc.optString("text").ifBlank { doc.optString("message") }
    if (text.isBlank()) return null
    val rawPoll = doc.optJSONObject("poll")
    val options = rawPoll?.optJSONArray("options")
    val pollOptions = buildList {
      if (options != null) {
        for (i in 0 until options.length()) {
          val option = options.optJSONObject(i) ?: continue
          val optionText = option.optString("text").trim()
          if (optionText.isNotBlank()) {
            add(ForcePollOption(option.optString("id").ifBlank { "o$i" }, optionText.take(80)))
          }
        }
      }
    }
    val poll = rawPoll
      ?.takeIf { pollOptions.isNotEmpty() }
      ?.let {
        ForcePoll(
          question = it.optString("question").take(140),
          options = pollOptions,
          endsAt = it.optLong("endsAt", 0L),
        )
      }
    return ForceMessageItem(
      id = doc.optString("id", session.uid),
      title = doc.optString("title").ifBlank { "Important Message" },
      text = text,
      poll = poll,
    )
  }

  suspend fun getForcePollResults(): ForcePollResults {
    val session = store.getSession()
    if (!session.isSignedIn) return ForcePollResults()
    val token = ensureFreshIdToken(session)
    return api.getForcePollResults(session.uid, session.uid, token)
  }

  suspend fun voteForcePoll(optionId: String): ForcePollResults {
    val session = store.getSession()
    if (!session.isSignedIn) throw IllegalStateException("Sign in to answer this poll")
    val token = ensureFreshIdToken(session)
    api.voteForcePoll(
      uid = session.uid,
      voterUid = session.uid,
      displayName = session.displayName.ifBlank { session.email },
      optionId = optionId,
      idToken = token,
    )
    return api.getForcePollResults(session.uid, session.uid, token)
  }

  suspend fun dismissNotice(noticeId: String) {
    val session = store.getSession()
    if (!session.isSignedIn) return
    val token = ensureFreshIdToken(session)
    runCatching { api.dismissNotice(session.uid, noticeId, token) }
  }

  suspend fun getInbox(): List<InboxMessageItem> {
    val session = store.getSession()
    if (!session.isSignedIn) return emptyList()
    val token = ensureFreshIdToken(session)
    return runCatching {
      api.getInboxMessages(
        uid = session.uid,
        skSession = session.sessionToken.takeIf { it.isNotBlank() },
        idToken = token,
      )
    }.getOrDefault(emptyList())
  }

  suspend fun filterUnnotifiedIds(ids: Collection<String>): List<String> {
    if (ids.isEmpty()) return emptyList()
    val notified = store.getNotifiedIds()
    return ids.filter { it.isNotBlank() && !notified.contains(it) }
  }

  suspend fun markNotifiedIds(ids: Collection<String>) = store.markNotifiedIds(ids)

  suspend fun markInboxRead(inboxId: String) {
    val session = store.getSession()
    if (!session.isSignedIn) return
    val token = ensureFreshIdToken(session)
    api.markInboxRead(
      uid = session.uid,
      inboxId = inboxId,
      skSession = session.sessionToken.takeIf { it.isNotBlank() },
      idToken = token,
    )
  }

  // ---- Leaderboard Privacy & Profile Name ----

  suspend fun updateLeaderboardVisibility(hidden: Boolean): Boolean {
    val session = store.getSession()
    if (!session.isSignedIn) throw IllegalStateException("Please sign in first")
    val headers = buildAuthHeaders(session)
    return api.updateLeaderboardVisibility(headers, hidden)
  }

  suspend fun updateProfileName(displayName: String): UserProfile? {
    val session = store.getSession()
    if (!session.isSignedIn) throw IllegalStateException("Please sign in first")
    val name = displayName.trim().replace(Regex("\\s+"), " ").take(40)
    if (name.length < 2) throw IllegalArgumentException("Name must be at least 2 characters")
    api.updateProfileName(buildAuthHeaders(session), name)
    val updatedSession = session.copy(displayName = name)
    store.saveSession(updatedSession)
    return fetchUserProfile(updatedSession)
  }

  suspend fun getProfileEffects(): List<ProfileEffectPreset> = api.getProfileEffects()

  suspend fun saveProfileStyle(profileEffect: String, nameColor: String): UserProfile? {
    val session = store.getSession()
    if (!session.isSignedIn) throw IllegalStateException("Please sign in first")
    val profile = fetchUserProfile(session)
    if (profile?.hasPremiumAccess() != true) throw IllegalStateException("Premium is required to customize profile effects")
    api.saveProfileStyle(
      authHeaders = buildAuthHeaders(session),
      profileEffect = profileEffect,
      nameColor = nameColor,
    )
    return fetchUserProfile(session)
  }

  // ---- Latest Enrolled Upload Lookup (for Widget) ----

  suspend fun fetchLatestEnrolledUpload(
    batchIds: List<String>,
    batchesCatalog: List<BatchItem>,
  ): LatestBatchUpload? {
    val targetIds = batchIds.filter { it.isNotBlank() }.distinct().take(2)
    if (targetIds.isEmpty()) return null
    val titleMap = batchesCatalog.associate { it.id to it.title }
    var best: LatestBatchUpload? = null
    var bestNumericId = -1L

    for (courseId in targetIds) {
      val root = runCatching { api.getCourseContent(courseId, "0") }.getOrNull() ?: continue
      val candidates = mutableListOf<CourseContentItem>()
      candidates.addAll(root.filter { !it.isFolder })
      val folders = root.filter { it.isFolder }
      folders.takeLast(2).forEach { folder ->
        runCatching { api.getCourseContent(courseId, folder.entityId) }.getOrNull()?.let { nested ->
          candidates.addAll(nested.filter { !it.isFolder })
          val subFolders = nested.filter { it.isFolder }
          subFolders.lastOrNull()?.let { sub ->
            runCatching { api.getCourseContent(courseId, sub.entityId) }.getOrNull()?.let { deep ->
              candidates.addAll(deep.filter { !it.isFolder })
            }
          }
        }
      }
      for (item in candidates) {
        val numId = item.entityId.toLongOrNull() ?: 0L
        if (best == null || numId >= bestNumericId) {
          bestNumericId = numId
          best = LatestBatchUpload(
            batchId = courseId,
            batchTitle = titleMap[courseId] ?: "Batch $courseId",
            itemTitle = item.title,
            itemType = if (item.isPdf) "pdf" else "video",
            entityId = item.entityId,
            isNew = false,
          )
        }
      }
    }
    return best
  }

  // ---- Messaging System ----

  suspend fun getMyThreads(): List<ChatThreadSummary> {
    val session = store.getSession()
    if (!session.isSignedIn) return emptyList()
    val token = ensureFreshIdToken(session)
    return runCatching { api.getMyThreads(session.uid, token) }.getOrDefault(emptyList())
  }

  suspend fun getThreadMessages(threadId: String): List<ChatMessageItem> {
    val session = store.getSession()
    val token = ensureFreshIdToken(session)
    return api.getThreadMessages(threadId, token)
  }

  suspend fun sendThreadMessage(
    threadId: String,
    text: String,
    profileEffect: String,
    nameColor: String,
    premiumActive: Boolean,
  ): ChatMessageItem {
    val session = store.getSession()
    if (!session.isSignedIn) throw IllegalStateException("Please sign in to send messages")
    val token = ensureFreshIdToken(session)
    val senderName = session.displayName.ifBlank { "Learner" }
    return api.sendThreadMessage(
      threadId = threadId,
      uid = session.uid,
      senderName = senderName,
      text = text,
      profileEffect = profileEffect,
      nameColor = nameColor,
      premiumActive = premiumActive,
      idToken = token,
    )
  }

  suspend fun startDirectThread(otherUid: String): String {
    val session = store.getSession()
    if (!session.isSignedIn) throw IllegalStateException("Please sign in first")
    return listOf(session.uid, otherUid).sorted().joinToString("__")
  }

  suspend fun searchLearners(query: String): List<LearnerLookupItem> {
    val session = store.getSession()
    if (!session.isSignedIn) return emptyList()
    val token = ensureFreshIdToken(session)
    return runCatching { api.searchLearners(query, session.uid, token) }.getOrDefault(emptyList())
  }

  // ---- Report Issue ----

  suspend fun submitIssueReport(subject: String, message: String) {
    val cleanMsg = message.trim()
    if (cleanMsg.length < 4) throw IllegalArgumentException("Please describe the issue (at least 4 characters)")
    val session = store.getSession()
    val token = ensureFreshIdToken(session)
    val name = session.displayName.ifBlank { "Android User" }
    val contact = session.email.ifBlank {
      session.mobile.takeIf { it.isNotBlank() }?.let { "+91 $it" } ?: "android-guest"
    }
    api.submitIssueReport(
      name = name,
      contact = contact,
      uid = session.uid,
      subject = subject.trim(),
      message = cleanMsg,
      idToken = token,
    )
  }

  // ---- Telegram Join & Verification ----

  suspend fun shouldShowTelegramPrompt(profile: UserProfile?): Boolean {
    if (profile == null || profile.telegramVerified) return false
    val lastDismissed = store.getTelegramDismissedAt()
    return (System.currentTimeMillis() - lastDismissed) >= 30L * 60L * 1000L
  }

  suspend fun snoozeTelegramPrompt() = store.snoozeTelegramPrompt()

  suspend fun createTelegramVerifyUrl(): String {
    val session = store.getSession()
    if (!session.isSignedIn) throw IllegalStateException("Sign in first to verify Telegram")
    val headers = buildAuthHeaders(session)
    val token = api.createTelegramLinkToken(headers)
    return "https://t.me/Studikitesbot?start=skv1_$token"
  }

  suspend fun signOut() {
    store.clearSession()
  }

  // ---- Helpers ----

  private suspend fun ensureFreshIdToken(session: UserSession): String? {
    if (session.idToken.isBlank()) return null
    if (session.refreshToken.isNotBlank() && isJwtNearExpiry(session.idToken)) {
      return runCatching {
        val (freshId, freshRefresh) = api.refreshStudikiIdToken(session.refreshToken)
        store.saveSession(session.copy(idToken = freshId, refreshToken = freshRefresh))
        freshId
      }.getOrDefault(session.idToken)
    }
    return session.idToken
  }

  private suspend fun buildAuthHeaders(session: UserSession): Map<String, String> {
    val token = ensureFreshIdToken(session)
    return buildMap {
      if (!token.isNullOrBlank()) put("Authorization", "Bearer $token")
      if (session.sessionToken.isNotBlank()) put("x-sk-session", session.sessionToken)
    }
  }

  private fun isJwtNearExpiry(jwt: String): Boolean {
    return runCatching {
      val parts = jwt.split(".")
      if (parts.size < 2) return false
      val decoded = android.util.Base64.decode(parts[1], android.util.Base64.URL_SAFE or android.util.Base64.NO_PADDING)
      val obj = JSONObject(String(decoded))
      val expSec = obj.optLong("exp", 0L)
      if (expSec <= 0L) return false
      val nowSec = System.currentTimeMillis() / 1000L
      expSec - nowSec < 120L
    }.getOrDefault(false)
  }

  private fun parseFragmentParam(fragment: String?, key: String): String? {
    if (fragment.isNullOrBlank()) return null
    return fragment.split("&")
      .mapNotNull { part ->
        val idx = part.indexOf('=')
        if (idx <= 0) null
        else Uri.decode(part.substring(0, idx)) to Uri.decode(part.substring(idx + 1))
      }
      .firstOrNull { it.first == key }?.second
  }

  private fun generateRandomState(): String {
    val bytes = ByteArray(16)
    SecureRandom().nextBytes(bytes)
    return bytes.joinToString("") { "%02x".format(it) }
  }

  companion object {
    fun normalizeIndianMobile(raw: String): String? {
      val digits = raw.filter { it.isDigit() }.takeLast(10)
      return digits.takeIf { isValidIndianMobile(it) }
    }

    fun isValidIndianMobile(digits: String): Boolean =
      Regex("^[6-9]\\d{9}$").matches(digits)
  }
}
