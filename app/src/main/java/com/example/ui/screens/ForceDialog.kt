package com.example.ui.screens

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.HowToVote
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.ForceMessageItem
import com.example.data.ForcePollResults
import com.example.ui.components.TactileButton
import com.example.ui.components.TactileCard

/**
 * Full-attention announcement for admin broadcasts ("force messages"). Unlike a
 * stock AlertDialog it shows live poll results, a countdown hint and a clear
 * one-tap acknowledgement so it feels intentional rather than a system error.
 */
@Composable
fun ForceAnnouncementDialog(
  message: ForceMessageItem,
  results: ForcePollResults,
  onVote: (String) -> Unit,
  onDismiss: () -> Unit,
) {
  val scheme = MaterialTheme.colorScheme
  val pulse = rememberInfiniteTransition(label = "forcePulse")
  val ringScale by pulse.animateFloat(
    initialValue = 1f,
    targetValue = 1.08f,
    animationSpec = infiniteRepeatable(
      animation = tween(900),
      repeatMode = RepeatMode.Reverse,
    ),
    label = "forceRing",
  )

  Dialog(
    onDismissRequest = { /* deliberately not dismissible by tapping outside */ },
    properties = DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false),
  ) {
    TactileCard(selected = true) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Box(
          modifier = Modifier
            .size(46.dp)
            .scale(ringScale)
            .clip(CircleShape)
            .background(scheme.primaryContainer)
            .border(2.dp, scheme.primary, CircleShape),
          contentAlignment = Alignment.Center,
        ) {
          Icon(
            Icons.Default.Campaign,
            contentDescription = null,
            tint = scheme.onPrimaryContainer,
            modifier = Modifier.size(24.dp),
          )
        }
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
          Text(
            "FROM THE STUDIKITEZ TEAM",
            style = MaterialTheme.typography.labelSmall,
            color = scheme.onSurfaceVariant,
          )
          Text(
            message.title.ifBlank { "Important update" },
            style = MaterialTheme.typography.titleLarge,
          )
        }
      }

      Spacer(modifier = Modifier.height(12.dp))
      Text(message.text, style = MaterialTheme.typography.bodyLarge)

      message.poll?.let { poll ->
        Spacer(modifier = Modifier.height(16.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
          Icon(Icons.Default.HowToVote, contentDescription = null, modifier = Modifier.size(18.dp))
          Spacer(modifier = Modifier.width(6.dp))
          Text(
            poll.question.ifBlank { "Quick question" },
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
          )
        }
        Spacer(modifier = Modifier.height(8.dp))

        val total = results.total.coerceAtLeast(0)
        val expired = poll.endsAt > 0L && System.currentTimeMillis() > poll.endsAt
        poll.options.forEach { option ->
          val votes = results.counts[option.id] ?: 0
          val fraction = if (total == 0) 0f else votes.toFloat() / total
          val selected = results.mine == option.id
          val animatedFraction by animateFloatAsState(
            targetValue = fraction,
            animationSpec = spring(stiffness = 380f),
            label = "pollBar_${option.id}",
          )
          Box(
            modifier = Modifier
              .fillMaxWidth()
              .padding(vertical = 4.dp)
              .clip(RoundedCornerShape(12.dp))
              .background(scheme.surfaceVariant)
              .border(
                width = if (selected) 2.dp else 1.dp,
                color = if (selected) scheme.primary else scheme.outline,
                shape = RoundedCornerShape(12.dp),
              )
              .clickable(enabled = !expired) { onVote(option.id) },
          ) {
            Box(
              modifier = Modifier
                .matchParentSize()
                .padding(2.dp)
                .fillMaxWidth(animatedFraction.coerceIn(0f, 1f))
                .clip(RoundedCornerShape(10.dp))
                .background(scheme.primary.copy(alpha = 0.22f)),
            )
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              if (selected) {
                Icon(
                  Icons.Default.CheckCircle,
                  contentDescription = "Your vote",
                  tint = scheme.primary,
                  modifier = Modifier.size(16.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
              }
              Text(
                option.text,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f),
              )
              Text(
                "${(fraction * 100).toInt()}% · $votes",
                style = MaterialTheme.typography.labelSmall,
                color = scheme.onSurfaceVariant,
              )
            }
          }
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
          buildString {
            append("$total response${if (total == 1) "" else "s"}")
            if (expired) append(" · Poll closed")
            else if (poll.endsAt > 0L) append(" · Tap an option to vote")
          },
          style = MaterialTheme.typography.labelSmall,
          color = scheme.onSurfaceVariant,
        )
      }

      Spacer(modifier = Modifier.height(18.dp))
      TactileButton(
        onClick = onDismiss,
        modifier = Modifier
          .fillMaxWidth()
          .testTag("force_ack_button"),
      ) {
        Text("Got it", style = MaterialTheme.typography.labelLarge)
      }
      Spacer(modifier = Modifier.height(6.dp))
      Text(
        "This message stays until the team clears it.",
        style = MaterialTheme.typography.labelSmall,
        color = scheme.onSurfaceVariant,
      )
    }
  }
}
