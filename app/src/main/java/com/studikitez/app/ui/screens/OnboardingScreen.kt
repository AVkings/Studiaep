package com.studikitez.app.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.studikitez.app.data.UserProfile
import com.studikitez.app.ui.MainViewModel
import com.studikitez.app.ui.components.GlassCard
import com.studikitez.app.ui.components.enterFade

@Composable
fun OnboardingScreen(vm: MainViewModel, profile: UserProfile?) {
  val ui by vm.ui.collectAsStateWithLifecycle()
  LaunchedEffect(Unit) { vm.loadBatches() }

  var step by rememberSaveable { mutableIntStateOf(0) }
  var name by rememberSaveable { mutableStateOf(profile?.name?.takeIf { !it.startsWith("+91") }.orEmpty()) }
  var mobile by rememberSaveable { mutableStateOf(profile?.contactMobile?.filter { it.isDigit() }?.takeLast(10).orEmpty()) }
  val selected = remember { mutableStateListOf<String>() }
  var goal by rememberSaveable { mutableStateOf("board") }
  var minutes by rememberSaveable { mutableIntStateOf(30) }

  LaunchedEffect(profile) {
    if (selected.isEmpty() && profile != null) selected.addAll(profile.batches.take(12))
  }

  Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).padding(22.dp)) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 8.dp)) {
      repeat(3) { i ->
        val active = i <= step
        val color by animateColorAsState(
          if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
          tween(320),
          label = "step-$i",
        )
        Box(Modifier.weight(1f).height(5.dp).clip(CircleShape).background(color))
      }
    }
    Spacer(Modifier.height(26.dp))

    AnimatedContent(
      targetState = step,
      transitionSpec = {
        val forward = targetState > initialState
        (slideInHorizontally(tween(300)) { if (forward) it / 2 else -it / 2 } + fadeIn(tween(240))) togetherWith
          (slideOutHorizontally(tween(260)) { if (forward) -it / 2 else it / 2 } + fadeOut(tween(180)))
      },
      label = "onboarding-step",
      modifier = Modifier.weight(1f),
    ) { current ->
      when (current) {
        0 -> Column {
          Text("Let's make it yours", style = MaterialTheme.typography.displayLarge, fontSize = 34.sp, lineHeight = 38.sp)
          Text("Your name shows on the leaderboard and in messages.", color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp))
          Spacer(Modifier.height(24.dp))
          OutlinedTextField(
            value = name, onValueChange = { name = it.take(40) },
            label = { Text("Your name") }, singleLine = true,
            modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp),
          )
          Spacer(Modifier.height(14.dp))
          OutlinedTextField(
            value = mobile, onValueChange = { mobile = it.filter { c -> c.isDigit() }.take(10) },
            label = { Text("Contact number") }, prefix = { Text("+91 ") }, singleLine = true,
            modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
          )
        }
        1 -> Column {
          Text("Pick your batches", style = MaterialTheme.typography.displayLarge, fontSize = 34.sp, lineHeight = 38.sp)
          Text("You can change these later. The first batch becomes your home.", color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp, bottom = 16.dp))
          if (ui.loadingBatches) {
            Box(Modifier.fillMaxWidth().height(140.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
          } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
              itemsIndexed(ui.batches) { index, batch ->
                val on = selected.contains(batch.id)
                GlassCard(
                  modifier = Modifier.fillMaxWidth().enterFade(index * 40),
                  padding = 14.dp,
                  onClick = {
                    if (on) selected.remove(batch.id)
                    else if (selected.size < 12) selected.add(batch.id)
                  },
                ) {
                  Row(verticalAlignment = Alignment.CenterVertically) {
                    val checkScale by animateFloatAsState(
                      if (on) 1f else 0.4f,
                      spring(dampingRatio = 0.45f, stiffness = Spring.StiffnessMedium),
                      label = "check-$index",
                    )
                    Box(
                      Modifier.size(26.dp).clip(CircleShape).background(
                        if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.background
                      ).graphicsLayer { scaleX = checkScale; scaleY = checkScale },
                      contentAlignment = Alignment.Center,
                    ) {
                      if (on) Icon(Icons.Rounded.Check, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(16.dp))
                    }
                    Spacer(Modifier.size(12.dp))
                    Text(batch.title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    if (on) Text("${selected.indexOf(batch.id) + 1}", color = MaterialTheme.colorScheme.primary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                  }
                }
              }
            }
          }
        }
        else -> Column {
          Text("Set the pace", style = MaterialTheme.typography.displayLarge, fontSize = 34.sp, lineHeight = 38.sp)
          Text("A small daily target beats a big someday.", color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp))
          Spacer(Modifier.height(22.dp))
          Text("What are you working toward?", style = MaterialTheme.typography.titleMedium)
          Spacer(Modifier.height(10.dp))
          listOf("board" to "Board exams", "school" to "School", "competitive" to "Competitive", "curious" to "Just curious").forEach { (key, label) ->
            val on = goal == key
            val bg by animateColorAsState(
              if (on) MaterialTheme.colorScheme.primary.copy(alpha = 0.18f) else MaterialTheme.colorScheme.surfaceVariant,
              tween(220), label = "goal-$key",
            )
            Box(
              Modifier.fillMaxWidth().padding(vertical = 4.dp).clip(RoundedCornerShape(16.dp))
                .background(bg)
                .clickable { goal = key }.padding(16.dp)
            ) {
              Text(label, fontWeight = if (on) FontWeight.Bold else FontWeight.Normal, color = if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
            }
          }
          Spacer(Modifier.height(20.dp))
          Text("Daily study target", style = MaterialTheme.typography.titleMedium)
          Spacer(Modifier.height(10.dp))
          Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(15, 30, 60, 90).forEach { m ->
              val on = minutes == m
              Box(
                Modifier.weight(1f).clip(RoundedCornerShape(14.dp))
                  .background(if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant)
                  .clickable { minutes = m }.padding(vertical = 14.dp),
                contentAlignment = Alignment.Center,
              ) {
                // scale pop on select
                val s by animateFloatAsState(if (on) 1.12f else 1f, spring(dampingRatio = 0.45f), label = "min-$m")
                Text("${m}m", color = if (on) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Bold, modifier = Modifier.graphicsLayer { scaleX = s; scaleY = s })
              }
            }
          }
        }
      }
    }

    Spacer(Modifier.height(16.dp))
    ui.error?.let {
      Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(bottom = 8.dp))
    }
    Button(
      onClick = {
        when (step) {
          0 -> {
            if (name.trim().length < 2) vm.toast("Enter your name")
            else if (!Regex("^[6-9]\\d{9}$").matches(mobile)) vm.toast("Enter a valid 10-digit number")
            else step = 1
          }
          1 -> if (selected.isEmpty()) vm.toast("Choose at least one batch") else step = 2
          else -> vm.saveOnboarding(name, mobile, selected.toList(), goal, minutes)
        }
      },
      enabled = !ui.busy,
      modifier = Modifier.fillMaxWidth().height(54.dp),
      shape = RoundedCornerShape(18.dp),
    ) {
      if (ui.busy) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
      else Text(if (step < 2) "Continue" else "Enter StudiKitEZ", fontWeight = FontWeight.Bold)
    }
    Spacer(Modifier.height(8.dp))
  }
}
