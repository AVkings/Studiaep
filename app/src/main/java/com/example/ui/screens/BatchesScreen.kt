package com.example.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.data.BatchItem
import com.example.ui.components.TactileButton
import com.example.ui.components.TactileCard

private val CATALOG_FILTERS = listOf(
  "" to "All",
  "class 12" to "Class 12",
  "class 11" to "Class 11",
  "class 10" to "Class 10",
  "class 9" to "Class 9",
  "cuet" to "CUET",
  "nirmaan" to "NIRMAAN",
  "free" to "Free",
  "2025-26" to "2025-26",
)

@Composable
fun BatchesScreen(
  batches: List<BatchItem>,
  loading: Boolean,
  error: String?,
  enrolledIds: List<String>,
  onRefresh: () -> Unit,
  onOpenBatch: (BatchItem) -> Unit,
) {
  val scheme = MaterialTheme.colorScheme
  var query by remember { mutableStateOf("") }
  var filter by remember { mutableStateOf("") }

  val filtered = remember(batches, query, filter) {
    val q = query.trim().lowercase()
    val f = filter.trim().lowercase()
    batches.filter { b ->
      val titleLower = b.title.lowercase()
      val matchesFilter = f.isEmpty() || titleLower.contains(f)
      val matchesQuery = q.isEmpty() || titleLower.contains(q) || b.id.contains(q)
      matchesFilter && matchesQuery
    }
  }

  Column(
    modifier = Modifier
      .fillMaxSize()
      .background(scheme.background),
  ) {
    Column(modifier = Modifier.padding(horizontal = 20.dp, vertical = 14.dp)) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Column {
          Text("Explore Batches", style = MaterialTheme.typography.headlineMedium)
          Text(
            "${batches.size} courses synced from studikitesz",
            style = MaterialTheme.typography.labelSmall,
            color = scheme.onSurfaceVariant,
          )
        }
        IconButton(
          onClick = onRefresh,
          modifier = Modifier.testTag("refresh_batches_button"),
        ) {
          Icon(Icons.Default.Refresh, contentDescription = "Refresh catalog")
        }
      }

      Spacer(modifier = Modifier.height(12.dp))
      OutlinedTextField(
        value = query,
        onValueChange = { query = it },
        placeholder = { Text("Search batches, classes, or ID…") },
        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
        singleLine = true,
        modifier = Modifier
          .fillMaxWidth()
          .testTag("batches_search_input"),
        shape = RoundedCornerShape(14.dp),
        colors = OutlinedTextFieldDefaults.colors(
          focusedBorderColor = scheme.outlineVariant,
          unfocusedBorderColor = scheme.outline,
        ),
      )

      Spacer(modifier = Modifier.height(10.dp))
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        CATALOG_FILTERS.forEach { (key, label) ->
          val active = filter == key
          Box(
            modifier = Modifier
              .clip(CircleShape)
              .background(if (active) scheme.primary else scheme.surfaceVariant)
              .border(1.5.dp, if (active) scheme.primary else scheme.outline, CircleShape)
              .clickable { filter = key }
              .padding(horizontal = 14.dp, vertical = 8.dp)
              .testTag("filter_chip_${label.lowercase().replace(" ", "_")}"),
          ) {
            Text(
              text = label,
              style = MaterialTheme.typography.labelLarge,
              color = if (active) scheme.onPrimary else scheme.onSurface,
            )
          }
        }
      }
    }

    when {
      loading && batches.isEmpty() -> {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
          CircularProgressIndicator(color = scheme.primary)
        }
      }
      !error.isNullOrBlank() && batches.isEmpty() -> {
        Box(
          modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
          contentAlignment = Alignment.Center,
        ) {
          TactileCard {
            Text("Catalog unavailable", style = MaterialTheme.typography.titleLarge)
            Spacer(modifier = Modifier.height(4.dp))
            Text(error, style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
            Spacer(modifier = Modifier.height(12.dp))
            TactileButton(onClick = onRefresh, modifier = Modifier.fillMaxWidth()) {
              Text("Retry", style = MaterialTheme.typography.labelLarge)
            }
          }
        }
      }
      filtered.isEmpty() -> {
        Column(
          modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
          horizontalAlignment = Alignment.CenterHorizontally,
          verticalArrangement = Arrangement.Center,
        ) {
          Image(
            painter = painterResource(id = R.drawable.img_empty_notes),
            contentDescription = "No batches found",
            modifier = Modifier
              .size(120.dp)
              .clip(RoundedCornerShape(18.dp)),
          )
          Spacer(modifier = Modifier.height(12.dp))
          Text("No matching batches", style = MaterialTheme.typography.titleLarge)
          Text(
            "Try clearing your filter or search query.",
            style = MaterialTheme.typography.bodyMedium,
            color = scheme.onSurfaceVariant,
          )
        }
      }
      else -> {
        LazyColumn(
          modifier = Modifier.fillMaxSize(),
          contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
          verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
          items(filtered, key = { it.id }) { batch ->
            val enrolled = enrolledIds.contains(batch.id)
            TactileCard(
              selected = enrolled,
              onClick = { onOpenBatch(batch) },
              modifier = Modifier.testTag("catalog_batch_${batch.id}"),
            ) {
              AsyncImage(
                model = batch.thumbnail,
                contentDescription = batch.title,
                modifier = Modifier
                  .fillMaxWidth()
                  .height(150.dp)
                  .clip(RoundedCornerShape(12.dp))
                  .background(scheme.surfaceVariant),
                contentScale = ContentScale.Crop,
              )
              Spacer(modifier = Modifier.height(10.dp))
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Text(
                  text = "BATCH ${batch.id}",
                  style = MaterialTheme.typography.labelSmall,
                  color = scheme.onSurfaceVariant,
                )
                if (enrolled) {
                  Row(
                    modifier = Modifier
                      .clip(CircleShape)
                      .background(scheme.primary)
                      .padding(horizontal = 8.dp, vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                  ) {
                    Icon(
                      Icons.Default.Check,
                      contentDescription = null,
                      tint = scheme.onPrimary,
                      modifier = Modifier.size(12.dp),
                    )
                    Spacer(modifier = Modifier.width(3.dp))
                    Text(
                      "ENROLLED",
                      style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                      color = scheme.onPrimary,
                    )
                  }
                }
              }
              Spacer(modifier = Modifier.height(4.dp))
              Text(
                text = batch.title,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
              )
            }
          }
        }
      }
    }
  }
}
