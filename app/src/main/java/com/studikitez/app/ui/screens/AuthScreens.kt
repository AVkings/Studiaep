package com.studikitez.app.ui.screens

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Phone
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.google.android.gms.auth.api.phone.SmsRetriever
import com.google.android.gms.common.api.CommonStatusCodes
import com.google.android.gms.common.api.Status
import com.studikitez.app.ui.MainViewModel
import com.studikitez.app.ui.components.enterFade
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

@Composable
fun LoginScreen(vm: MainViewModel, onGoogle: () -> Unit) {
  val ui by vm.ui.collectAsStateWithLifecycle()
  var mobile by rememberSaveable { mutableStateOf("") }
  var step by rememberSaveable { mutableIntStateOf(0) }

  if (step == 1) {
    OtpScreen(vm = vm, mobile = mobile, onBack = { step = 0 })
    return
  }

  AuroraBackground {
    Column(
      Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 26.dp, vertical = 34.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
    ) {
      Spacer(Modifier.height(20.dp))
      Box(Modifier.enterFade(0)) { LiquidS(size = 132.dp) }
      Spacer(Modifier.height(18.dp))
      Text(
        "STUDIKITEZ",
        modifier = Modifier.enterFade(90),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        fontSize = 12.sp, letterSpacing = 7.sp, fontWeight = FontWeight.Bold,
      )
      Spacer(Modifier.height(30.dp))
      Text(
        "Your next lesson,\nwithout the noise.",
        modifier = Modifier.enterFade(160),
        style = MaterialTheme.typography.displayLarge,
        fontSize = 40.sp, lineHeight = 44.sp, textAlign = TextAlign.Center,
      )
      Text(
        "Batches, notes, live classes and your people — one calm place.",
        modifier = Modifier.enterFade(230).padding(top = 12.dp, start = 10.dp, end = 10.dp),
        color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.5.sp, textAlign = TextAlign.Center,
      )
      Spacer(Modifier.height(38.dp))

      Button(
        onClick = onGoogle,
        enabled = !ui.busy,
        modifier = Modifier.enterFade(300).fillMaxWidth().height(56.dp),
        shape = RoundedCornerShape(18.dp),
        colors = ButtonDefaults.buttonColors(
          containerColor = if (MaterialTheme.colorScheme.background.luminanceSafe() > 0.5f) Color(0xFF111114) else Color.White,
          contentColor = if (MaterialTheme.colorScheme.background.luminanceSafe() > 0.5f) Color.White else Color(0xFF111114),
        ),
      ) {
        Text("G", fontWeight = FontWeight.Black, fontSize = 20.sp)
        Spacer(Modifier.width(12.dp))
        Text("Continue with Google", fontWeight = FontWeight.Bold, fontSize = 15.sp)
      }
      Spacer(Modifier.height(12.dp))
      OutlinedButton(
        onClick = { step = 2 },
        enabled = !ui.busy,
        modifier = Modifier.enterFade(360).fillMaxWidth().height(56.dp),
        shape = RoundedCornerShape(18.dp),
      ) {
        Icon(Icons.Rounded.Phone, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(10.dp))
        Text("Use my mobile number", fontWeight = FontWeight.Bold, fontSize = 15.sp)
      }

      AnimatedVisibility(
        visible = step == 2,
        enter = fadeIn() + slideInVertically { it / 3 },
      ) {
        Column(Modifier.fillMaxWidth().padding(top = 18.dp)) {
          OutlinedTextField(
            value = mobile,
            onValueChange = { raw -> mobile = raw.filter { it.isDigit() }.take(10) },
            label = { Text("Mobile number") },
            prefix = { Text("+91 ") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { vm.sendOtp(mobile) { ok -> if (ok) step = 1 } }),
          )
          Spacer(Modifier.height(12.dp))
          Button(
            onClick = { vm.sendOtp(mobile) { ok -> if (ok) step = 1 } },
            enabled = !ui.busy && mobile.length == 10,
            modifier = Modifier.fillMaxWidth().height(52.dp),
            shape = RoundedCornerShape(16.dp),
          ) {
            if (ui.busy) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
            else Text("Send one-time code", fontWeight = FontWeight.Bold)
          }
        }
      }

      ui.error?.let {
        Spacer(Modifier.height(14.dp))
        Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
      }

      Spacer(Modifier.height(28.dp))
      Row(
        Modifier.enterFade(420),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Icon(Icons.Rounded.Shield, contentDescription = null, modifier = Modifier.size(14.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.width(8.dp))
        Text(
          "Free forever. One account across app and website.",
          color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.5.sp,
        )
      }
      Spacer(Modifier.height(14.dp))
      Text(
        "By continuing you agree to the community guidelines and the anti-screenshot security policy.",
        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
        fontSize = 10.5.sp, textAlign = TextAlign.Center, lineHeight = 15.sp,
      )
    }
  }
}

@Composable
@Suppress("DEPRECATION")
fun OtpScreen(vm: MainViewModel, mobile: String, onBack: () -> Unit) {
  val ui by vm.ui.collectAsStateWithLifecycle()
  val context = LocalContext.current
  var otp by rememberSaveable { mutableStateOf("") }
  var seconds by remember { mutableIntStateOf(30) }
  var autoSent by remember { mutableStateOf(false) }
  val focus = remember { FocusRequester() }
  val scope = rememberCoroutineScope()

  fun startListening() {
    scope.launch {
      runCatching { SmsRetriever.getClient(context).startSmsUserConsent("+91$mobile").await() }
    }
  }

  val consentLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
    if (result.resultCode == Activity.RESULT_OK) {
      val message = result.data?.getStringExtra(SmsRetriever.EXTRA_SMS_MESSAGE).orEmpty()
      val code = Regex("(?<!\\d)(\\d{4,8})(?!\\d)").find(message)?.groupValues?.getOrNull(1).orEmpty()
      if (code.length in 4..8) {
        otp = code
        if (code.length == 6 && !autoSent) {
          autoSent = true
          vm.verifyOtp(mobile, code)
        }
      }
    }
  }

  LaunchedEffect(Unit) {
    startListening()
    focus.requestFocus()
    while (seconds > 0) {
      delay(1000)
      seconds--
    }
  }

  DisposableEffect(context) {
    val receiver = object : BroadcastReceiver() {
      override fun onReceive(ctx: Context?, intent: Intent?) {
        val status = intent?.getParcelableExtra<Status>(SmsRetriever.EXTRA_STATUS)
        if (status?.statusCode != CommonStatusCodes.SUCCESS) return
        val consentIntent = intent.getParcelableExtra<Intent>(SmsRetriever.EXTRA_CONSENT_INTENT) ?: return
        consentLauncher.launch(consentIntent)
      }
    }
    ContextCompat.registerReceiver(context, receiver, IntentFilter(SmsRetriever.SMS_RETRIEVED_ACTION), ContextCompat.RECEIVER_EXPORTED)
    onDispose { runCatching { context.unregisterReceiver(receiver) } }
  }

  AuroraBackground {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(26.dp)) {
      IconButton(onClick = onBack, modifier = Modifier.enterFade(0)) {
        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
      }
      Spacer(Modifier.height(26.dp))
      Text(
        "Check your messages",
        modifier = Modifier.enterFade(80),
        style = MaterialTheme.typography.displayLarge, fontSize = 38.sp, lineHeight = 42.sp,
      )
      Text(
        "We sent a one-time code to +91 $mobile. Tap the suggestion to fill it in automatically.",
        modifier = Modifier.enterFade(150).padding(top = 8.dp),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        style = MaterialTheme.typography.bodyLarge,
      )
      Spacer(Modifier.height(28.dp))
      OutlinedTextField(
        value = otp,
        onValueChange = { raw ->
          otp = raw.filter { it.isDigit() }.take(8)
          if (otp.length == 6) vm.verifyOtp(mobile, otp)
        },
        label = { Text("One-time code") },
        singleLine = true,
        modifier = Modifier.enterFade(220).fillMaxWidth().focusRequester(focus),
        shape = RoundedCornerShape(18.dp),
        textStyle = MaterialTheme.typography.headlineMedium.copy(letterSpacing = 8.sp),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword, imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { vm.verifyOtp(mobile, otp) }),
      )
      Spacer(Modifier.height(16.dp))
      Button(
        onClick = { vm.verifyOtp(mobile, otp) },
        enabled = !ui.busy && otp.length >= 4,
        modifier = Modifier.enterFade(290).fillMaxWidth().height(54.dp),
        shape = RoundedCornerShape(18.dp),
      ) {
        if (ui.busy) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
        else Text("Verify and continue", fontWeight = FontWeight.Bold)
      }
      Row(Modifier.fillMaxWidth().padding(top = 14.dp), horizontalArrangement = Arrangement.Center) {
        Text("Didn't get it? ", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
        TextButton(onClick = {
          if (seconds == 0) {
            seconds = 30
            vm.sendOtp(mobile)
            startListening()
          }
        }, enabled = seconds == 0 && !ui.busy) {
          Text(if (seconds > 0) "Resend in ${seconds}s" else "Resend code", fontWeight = FontWeight.Bold, fontSize = 13.sp)
        }
      }
      ui.error?.let {
        Text(
          it, color = MaterialTheme.colorScheme.error,
          modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
          textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyMedium,
        )
      }
      Spacer(Modifier.height(20.dp))
      Text(
        "The code is unique to this device and expires quickly.",
        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
        fontSize = 11.sp, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth(),
      )
    }
  }
}

private fun Color.luminanceSafe(): Float = 0.2126f * red + 0.7152f * green + 0.0722f * blue
