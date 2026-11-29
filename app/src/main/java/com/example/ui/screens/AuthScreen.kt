package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.OpenInBrowser
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ui.AuthUiState
import com.example.ui.components.BrandMark
import com.example.ui.components.TactileButton
import com.example.ui.components.TactileCard
import kotlinx.coroutines.launch

@Composable
fun AuthScreen(
  authState: AuthUiState,
  onSendOtp: (String) -> Unit,
  onVerifyOtp: (String) -> Unit,
  onBackToPhone: () -> Unit,
  onSavePhoneProfile: (String, String) -> Unit,
  onBuildAppAuthUri: suspend () -> Uri,
  onToggleCodeFallback: (Boolean) -> Unit,
  onSubmitManualCode: (String) -> Unit,
  onBrowseFree: () -> Unit,
) {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  val scheme = MaterialTheme.colorScheme

  var mobileInput by remember { mutableStateOf("") }
  var otpInput by remember { mutableStateOf("") }
  var nameInput by remember { mutableStateOf("") }
  var emailInput by remember { mutableStateOf("") }
  var manualCodeInput by remember { mutableStateOf("") }

  Box(
    modifier = Modifier
      .fillMaxSize()
      .background(scheme.background)
      .windowInsetsPadding(WindowInsets.safeDrawing),
    contentAlignment = Alignment.TopCenter,
  ) {
    Column(
      modifier = Modifier
        .widthIn(max = 520.dp)
        .fillMaxSize()
        .verticalScroll(rememberScrollState())
        .padding(horizontal = 20.dp, vertical = 16.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
    ) {
      // Top brand header
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        BrandMark(size = 38.dp)
        Spacer(modifier = Modifier.width(10.dp))
        Column {
          Text(
            text = stringResource(R.string.app_name),
            style = MaterialTheme.typography.titleLarge,
            color = scheme.onBackground,
          )
          Text(
            text = "studikitesz.pages.dev",
            style = MaterialTheme.typography.labelSmall,
            color = scheme.onSurfaceVariant,
          )
        }
      }

      Spacer(modifier = Modifier.height(18.dp))

      // Crisp monochrome illustration card
      Box(
        modifier = Modifier
          .fillMaxWidth()
          .height(172.dp)
          .clip(RoundedCornerShape(22.dp))
          .border(1.5.dp, scheme.outline, RoundedCornerShape(22.dp))
          .background(scheme.surfaceVariant),
      ) {
        Image(
          painter = painterResource(id = R.drawable.img_onboarding_hero),
          contentDescription = "StudiKitEZ monochrome learning illustration",
          modifier = Modifier.fillMaxSize(),
          contentScale = ContentScale.Crop,
        )
      }

      Spacer(modifier = Modifier.height(20.dp))

      Text(
        text = when (authState.otpStep) {
          2 -> "Enter verification code"
          3 -> "Complete your profile"
          else -> stringResource(R.string.login_title)
        },
        style = MaterialTheme.typography.headlineMedium,
        color = scheme.onBackground,
        textAlign = TextAlign.Center,
      )
      Spacer(modifier = Modifier.height(6.dp))
      Text(
        text = when (authState.otpStep) {
          2 -> "We sent an SMS OTP to +91 ${authState.pendingMobile}"
          3 -> "Tell us your name and email to unlock your batches."
          else -> stringResource(R.string.login_subtitle)
        },
        style = MaterialTheme.typography.bodyMedium,
        color = scheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
      )

      Spacer(modifier = Modifier.height(16.dp))

      // Error / Info banner
      if (!authState.error.isNullOrBlank() || !authState.info.isNullOrBlank()) {
        val isError = !authState.error.isNullOrBlank()
        Box(
          modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(if (isError) scheme.errorContainer else scheme.surfaceVariant)
            .border(
              1.5.dp,
              if (isError) scheme.error else scheme.outlineVariant,
              RoundedCornerShape(14.dp),
            )
            .padding(horizontal = 14.dp, vertical = 12.dp),
        ) {
          Text(
            text = authState.error ?: authState.info.orEmpty(),
            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
            color = if (isError) scheme.error else scheme.onSurface,
          )
        }
        Spacer(modifier = Modifier.height(14.dp))
      }

      val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = scheme.outlineVariant,
        unfocusedBorderColor = scheme.outline,
        focusedLabelColor = scheme.onSurface,
        cursorColor = scheme.onSurface,
      )

      TactileCard(modifier = Modifier.fillMaxWidth()) {
        when (authState.otpStep) {
          1 -> {
            Text(
              text = "MOBILE NUMBER (INDIA)",
              style = MaterialTheme.typography.labelSmall,
              color = scheme.onSurfaceVariant,
            )
            Spacer(modifier = Modifier.height(8.dp))
            OutlinedTextField(
              value = mobileInput,
              onValueChange = { raw ->
                mobileInput = raw.filter { it.isDigit() }.takeLast(10)
              },
              modifier = Modifier
                .fillMaxWidth()
                .testTag("mobile_input"),
              placeholder = { Text("98765 43210") },
              prefix = {
                Text(
                  text = "+91  ",
                  style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                )
              },
              leadingIcon = {
                Icon(Icons.Default.PhoneAndroid, contentDescription = null)
              },
              singleLine = true,
              keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Phone,
                imeAction = ImeAction.Done,
              ),
              keyboardActions = KeyboardActions(onDone = { onSendOtp(mobileInput) }),
              shape = RoundedCornerShape(14.dp),
              colors = fieldColors,
            )
            Spacer(modifier = Modifier.height(14.dp))
            TactileButton(
              onClick = { onSendOtp(mobileInput) },
              enabled = !authState.busy && mobileInput.length == 10,
              modifier = Modifier
                .fillMaxWidth()
                .testTag("send_otp_button"),
            ) {
              if (authState.busy) {
                CircularProgressIndicator(
                  modifier = Modifier.size(20.dp),
                  strokeWidth = 2.dp,
                  color = scheme.onPrimary,
                )
                Spacer(modifier = Modifier.width(8.dp))
              }
              Text(
                text = if (authState.busy) "Sending OTP…" else "Send OTP",
                style = MaterialTheme.typography.labelLarge,
              )
            }
          }

          2 -> {
            Row(
              modifier = Modifier.fillMaxWidth(),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              IconButton(
                onClick = onBackToPhone,
                modifier = Modifier.testTag("otp_back_button"),
              ) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Change number")
              }
              Text(
                text = "+91 ${authState.pendingMobile}",
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
              )
            }
            Spacer(modifier = Modifier.height(6.dp))
            OutlinedTextField(
              value = otpInput,
              onValueChange = { raw -> otpInput = raw.filter { it.isDigit() }.take(8) },
              modifier = Modifier
                .fillMaxWidth()
                .testTag("otp_input"),
              label = { Text("Enter SMS OTP") },
              placeholder = { Text("6-digit OTP") },
              singleLine = true,
              keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.NumberPassword,
                imeAction = ImeAction.Done,
              ),
              keyboardActions = KeyboardActions(onDone = { onVerifyOtp(otpInput) }),
              shape = RoundedCornerShape(14.dp),
              colors = fieldColors,
            )
            Spacer(modifier = Modifier.height(14.dp))
            TactileButton(
              onClick = { onVerifyOtp(otpInput) },
              enabled = !authState.busy && otpInput.length >= 4,
              modifier = Modifier
                .fillMaxWidth()
                .testTag("verify_otp_button"),
            ) {
              if (authState.busy) {
                CircularProgressIndicator(
                  modifier = Modifier.size(20.dp),
                  strokeWidth = 2.dp,
                  color = scheme.onPrimary,
                )
                Spacer(modifier = Modifier.width(8.dp))
              }
              Text(
                text = if (authState.busy) "Verifying…" else "Verify & Continue",
                style = MaterialTheme.typography.labelLarge,
              )
            }
            Spacer(modifier = Modifier.height(8.dp))
            TextButton(
              onClick = { onSendOtp(authState.pendingMobile) },
              enabled = !authState.busy,
              modifier = Modifier
                .align(Alignment.CenterHorizontally)
                .testTag("resend_otp_button"),
            ) {
              Text("Resend OTP", color = scheme.onSurface)
            }
          }

          3 -> {
            OutlinedTextField(
              value = nameInput,
              onValueChange = { nameInput = it.take(40) },
              modifier = Modifier
                .fillMaxWidth()
                .testTag("phone_profile_name_input"),
              label = { Text("Full name") },
              singleLine = true,
              keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
              shape = RoundedCornerShape(14.dp),
              colors = fieldColors,
            )
            Spacer(modifier = Modifier.height(10.dp))
            OutlinedTextField(
              value = emailInput,
              onValueChange = { emailInput = it },
              modifier = Modifier
                .fillMaxWidth()
                .testTag("phone_profile_email_input"),
              label = { Text("Email address") },
              singleLine = true,
              keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Email,
                imeAction = ImeAction.Done,
              ),
              shape = RoundedCornerShape(14.dp),
              colors = fieldColors,
            )
            Spacer(modifier = Modifier.height(14.dp))
            TactileButton(
              onClick = { onSavePhoneProfile(nameInput, emailInput) },
              enabled = !authState.busy,
              modifier = Modifier
                .fillMaxWidth()
                .testTag("save_phone_profile_button"),
            ) {
              Text("Save Profile", style = MaterialTheme.typography.labelLarge)
            }
          }
        }
      }

      if (authState.otpStep == 1) {
        Spacer(modifier = Modifier.height(18.dp))
        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          HorizontalDivider(modifier = Modifier.weight(1f), color = scheme.outline)
          Text(
            text = "  OR  ",
            style = MaterialTheme.typography.labelSmall,
            color = scheme.onSurfaceVariant,
          )
          HorizontalDivider(modifier = Modifier.weight(1f), color = scheme.outline)
        }
        Spacer(modifier = Modifier.height(18.dp))

        // Google Browser /app-auth button
        TactileButton(
          onClick = {
            scope.launch {
              val uri = onBuildAppAuthUri()
              runCatching {
                CustomTabsIntent.Builder()
                  .setShowTitle(true)
                  .build()
                  .launchUrl(context, uri)
              }.onFailure {
                context.startActivity(Intent(Intent.ACTION_VIEW, uri))
              }
            }
          },
          primary = false,
          enabled = !authState.busy,
          modifier = Modifier
            .fillMaxWidth()
            .testTag("google_browser_auth_button"),
        ) {
          Icon(
            imageVector = Icons.Default.OpenInBrowser,
            contentDescription = null,
            modifier = Modifier.size(20.dp),
          )
          Spacer(modifier = Modifier.width(10.dp))
          Text(
            text = stringResource(R.string.google_cta),
            style = MaterialTheme.typography.labelLarge,
          )
        }

        Spacer(modifier = Modifier.height(8.dp))
        Text(
          text = stringResource(R.string.google_browser_note),
          style = MaterialTheme.typography.bodyMedium,
          color = scheme.onSurfaceVariant,
          textAlign = TextAlign.Center,
          modifier = Modifier.padding(horizontal = 8.dp),
        )

        Spacer(modifier = Modifier.height(8.dp))
        Text(
          text = if (authState.showCodeFallback) "Hide temporary code entry" else "Have a code from browser? Paste it",
          style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
          color = scheme.onSurface,
          modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .clickable { onToggleCodeFallback(!authState.showCodeFallback) }
            .padding(horizontal = 12.dp, vertical = 10.dp)
            .testTag("toggle_manual_code_button"),
        )

        AnimatedVisibility(visible = authState.showCodeFallback) {
          TactileCard(modifier = Modifier.fillMaxWidth()) {
            Text(
              text = "PASTE TEMPORARY CODE FROM /APP-AUTH",
              style = MaterialTheme.typography.labelSmall,
              color = scheme.onSurfaceVariant,
            )
            Spacer(modifier = Modifier.height(8.dp))
            OutlinedTextField(
              value = manualCodeInput,
              onValueChange = { manualCodeInput = it },
              modifier = Modifier
                .fillMaxWidth()
                .testTag("manual_code_input"),
              placeholder = { Text("Paste temporary code") },
              leadingIcon = { Icon(Icons.Default.Key, contentDescription = null) },
              singleLine = true,
              shape = RoundedCornerShape(14.dp),
              colors = fieldColors,
            )
            Spacer(modifier = Modifier.height(10.dp))
            TactileButton(
              onClick = { onSubmitManualCode(manualCodeInput) },
              enabled = !authState.busy && manualCodeInput.trim().length >= 4,
              modifier = Modifier
                .fillMaxWidth()
                .testTag("submit_manual_code_button"),
            ) {
              Text("Verify Browser Code", style = MaterialTheme.typography.labelLarge)
            }
          }
        }

        Spacer(modifier = Modifier.height(14.dp))
        TextButton(
          onClick = onBrowseFree,
          modifier = Modifier.testTag("browse_free_button"),
        ) {
          Icon(
            imageVector = Icons.Default.PlayArrow,
            contentDescription = null,
            tint = scheme.onSurfaceVariant,
            modifier = Modifier.size(18.dp),
          )
          Spacer(modifier = Modifier.width(6.dp))
          Text(
            text = stringResource(R.string.browse_free),
            color = scheme.onSurfaceVariant,
            style = MaterialTheme.typography.labelLarge,
          )
        }
      }

      Spacer(modifier = Modifier.height(16.dp))
    }
  }
}
