package com.studikitez.app.sms

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Telephony

/** Auto-detects the one-time code from an incoming SMS so the OTP screen can
    fill it in without the learner typing anything. */
class SmsCodeReceiver : BroadcastReceiver() {
  companion object {
    const val ACTION_CODE = "com.studikitez.app.SMS_CODE"
    const val EXTRA_CODE = "code"
  }

  override fun onReceive(context: Context, intent: Intent) {
    if (intent.action != Telephony.Sms.Intents.SMS_RECEIVED_ACTION) return
    val messages = Telephony.Sms.Intents.getMessagesFromIntent(intent) ?: return
    val text = messages.joinToString(" ") { it?.messageBody.orEmpty() }
    val code = Regex("(?<!\\d)(\\d{4,8})(?!\\d)").find(text)?.groupValues?.getOrNull(1) ?: return
    val out = Intent(ACTION_CODE).setPackage(context.packageName).putExtra(EXTRA_CODE, code)
    context.sendBroadcast(out)
  }
}
