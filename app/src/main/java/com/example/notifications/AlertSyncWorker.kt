package com.example.notifications

import android.content.Context
import android.util.Log
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.data.SessionStore
import com.example.data.StudiKitApiClient
import com.example.data.StudiKitRepository
import java.util.concurrent.TimeUnit

object AlertSyncScheduler {
  private const val UNIQUE_PERIODIC_WORK = "studikitez-alert-sync"
  private const val UNIQUE_INITIAL_WORK = "studikitez-alert-sync-initial"

  fun schedule(context: Context) {
    val constraints = Constraints.Builder()
      .setRequiredNetworkType(NetworkType.CONNECTED)
      .build()
    val manager = WorkManager.getInstance(context)
    manager.enqueueUniquePeriodicWork(
      UNIQUE_PERIODIC_WORK,
      ExistingPeriodicWorkPolicy.UPDATE,
      PeriodicWorkRequestBuilder<AlertSyncWorker>(15, TimeUnit.MINUTES)
        .setConstraints(constraints)
        .build(),
    )
    manager.enqueueUniqueWork(
      UNIQUE_INITIAL_WORK,
      ExistingWorkPolicy.REPLACE,
      OneTimeWorkRequestBuilder<AlertSyncWorker>()
        .setConstraints(constraints)
        .build(),
    )
  }

  fun cancel(context: Context) {
    WorkManager.getInstance(context).cancelUniqueWork(UNIQUE_PERIODIC_WORK)
    WorkManager.getInstance(context).cancelUniqueWork(UNIQUE_INITIAL_WORK)
  }
}

class AlertSyncWorker(
  context: Context,
  parameters: WorkerParameters,
) : CoroutineWorker(context, parameters) {
  override suspend fun doWork(): Result {
    if (!NotificationHelper.hasPermission(applicationContext)) return Result.success()
    return try {
      val store = SessionStore(applicationContext)
      val repo = StudiKitRepository(StudiKitApiClient(), store)
      val session = store.getSession()
      if (!session.isSignedIn) return Result.success()

      val notices = repo.getActiveNotices()
      val inbox = repo.getInbox()
      val forceMessage = repo.getForceMessage()
      val candidateIds = notices.map { "notice_${it.id}" } +
        inbox.filter { !it.read }.map { "inbox_${it.id}" } +
        listOfNotNull(forceMessage?.let { "force_${it.id}_${it.text.hashCode()}" })
      val unnotified = repo.filterUnnotifiedIds(candidateIds).toSet()
      val shown = mutableListOf<String>()

      notices.filter { "notice_${it.id}" in unnotified }.forEach { notice ->
        if (NotificationHelper.showAdminNotice(applicationContext, notice.id, notice.title, notice.body)) {
          shown += "notice_${notice.id}"
        }
      }
      inbox.filter { !it.read && "inbox_${it.id}" in unnotified }.forEach { message ->
        if (
          NotificationHelper.showAdminNotice(
            applicationContext,
            message.id,
            "New message from ${message.fromName}",
            message.text,
          )
        ) {
          shown += "inbox_${message.id}"
        }
      }
      forceMessage?.let { force ->
        val key = "force_${force.id}_${force.text.hashCode()}"
        if (key in unnotified && NotificationHelper.showAdminNotice(applicationContext, key, force.title, force.text)) {
          shown += key
        }
      }
      repo.markNotifiedIds(shown)
      Result.success()
    } catch (error: Exception) {
      Log.w("StudiKitEZ", "Background alert sync failed", error)
      Result.retry()
    }
  }
}
