package com.example.ui.screens

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.ui.PdfUiState
import com.example.ui.components.TactileButton
import com.example.ui.components.TactileCard
import com.example.ui.theme.PureWhite
import java.io.File

@Composable
fun PdfReaderScreen(
  state: PdfUiState,
  onBack: () -> Unit,
  onMarkCompleted: () -> Unit,
) {
  val scheme = MaterialTheme.colorScheme
  val context = LocalContext.current
  var renderedPages by remember(state.pdfBytes) { mutableStateOf<List<Bitmap>>(emptyList()) }
  var renderError by remember(state.pdfBytes) { mutableStateOf<String?>(null) }

  BackHandler { onBack() }

  DisposableEffect(state.pdfBytes) {
    val bytes = state.pdfBytes
    var tmpFile: File? = null
    if (bytes != null && bytes.isNotEmpty()) {
      runCatching {
        val file = File.createTempFile("sk_notes_", ".pdf", context.cacheDir)
        file.writeBytes(bytes)
        tmpFile = file
        val pfd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
        pfd.use { descriptor ->
          PdfRenderer(descriptor).use { renderer ->
            val maxPages = renderer.pageCount.coerceAtMost(40)
            val list = ArrayList<Bitmap>(maxPages)
            for (i in 0 until maxPages) {
              renderer.openPage(i).use { page ->
                val targetWidth = 1080
                val scale = targetWidth.toFloat() / page.width.coerceAtLeast(1)
                val targetHeight = (page.height * scale).toInt().coerceAtLeast(1)
                val bmp = Bitmap.createBitmap(targetWidth, targetHeight, Bitmap.Config.ARGB_8888)
                bmp.eraseColor(android.graphics.Color.WHITE)
                page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                list.add(bmp)
              }
            }
            renderedPages = list
          }
        }
      }.onFailure { e ->
        renderError = e.message ?: "Could not render PDF"
      }
    }
    onDispose {
      tmpFile?.delete()
    }
  }

  Column(
    modifier = Modifier
      .fillMaxSize()
      .background(scheme.background)
      .windowInsetsPadding(WindowInsets.safeDrawing),
  ) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 12.dp, vertical = 10.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      IconButton(
        onClick = onBack,
        modifier = Modifier.testTag("pdf_back_button"),
      ) {
        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
      }
      Column(modifier = Modifier.weight(1f)) {
        Text("PDF NOTES", style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant)
        Text(
          text = state.title.ifBlank { "Notes" },
          style = MaterialTheme.typography.titleMedium,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
      if (state.pdfUrl.startsWith("http")) {
        IconButton(
          onClick = {
            runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(state.pdfUrl))) }
          },
          modifier = Modifier.testTag("pdf_open_external_button"),
        ) {
          Icon(Icons.Default.OpenInNew, contentDescription = "Open externally")
        }
      }
    }

    Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
      when {
        state.loading -> {
          Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(color = scheme.primary)
          }
        }
        !state.error.isNullOrBlank() || !renderError.isNullOrBlank() -> {
          Box(
            modifier = Modifier
              .fillMaxSize()
              .padding(24.dp),
            contentAlignment = Alignment.Center,
          ) {
            TactileCard {
              Text("Unable to preview PDF", style = MaterialTheme.typography.titleLarge)
              Spacer(modifier = Modifier.height(6.dp))
              Text(
                state.error ?: renderError.orEmpty(),
                style = MaterialTheme.typography.bodyMedium,
                color = scheme.onSurfaceVariant,
              )
              if (state.pdfUrl.startsWith("http")) {
                Spacer(modifier = Modifier.height(12.dp))
                TactileButton(
                  onClick = {
                    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(state.pdfUrl))) }
                  },
                  modifier = Modifier.fillMaxWidth(),
                ) {
                  Text("Open in PDF Viewer", style = MaterialTheme.typography.labelLarge)
                }
              }
            }
          }
        }
        else -> {
          LazyColumn(
            modifier = Modifier
              .fillMaxSize()
              .background(scheme.surfaceVariant),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
          ) {
            itemsIndexed(renderedPages) { index, bmp ->
              Column(
                modifier = Modifier
                  .fillMaxWidth()
                  .clip(RoundedCornerShape(12.dp))
                  .background(PureWhite)
                  .border(1.dp, scheme.outline, RoundedCornerShape(12.dp)),
              ) {
                Image(
                  bitmap = bmp.asImageBitmap(),
                  contentDescription = "Page ${index + 1}",
                  modifier = Modifier.fillMaxWidth(),
                  contentScale = ContentScale.FillWidth,
                )
                Text(
                  text = "Page ${index + 1} / ${renderedPages.size}",
                  style = MaterialTheme.typography.labelSmall,
                  color = scheme.onSurfaceVariant,
                  modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                )
              }
            }
          }
        }
      }
    }

    Box(
      modifier = Modifier
        .fillMaxWidth()
        .background(scheme.background)
        .border(1.dp, scheme.outline)
        .padding(horizontal = 20.dp, vertical = 12.dp),
    ) {
      TactileButton(
        onClick = onMarkCompleted,
        enabled = !state.markedDone && !state.loading,
        primary = !state.markedDone,
        modifier = Modifier
          .fillMaxWidth()
          .testTag("mark_pdf_done_button"),
      ) {
        Icon(Icons.Default.CheckCircle, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(modifier = Modifier.width(8.dp))
        Text(
          text = if (state.markedDone) "Notes Read (+5 XP Earned)" else "Mark Notes Read (+5 XP)",
          style = MaterialTheme.typography.labelLarge,
        )
      }
    }
  }
}
