package com.example.ui.screens

import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material.icons.filled.ZoomOut
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.ui.PdfUiState
import com.example.ui.components.TactileButton
import com.example.ui.components.TactileCard
import com.example.ui.theme.InkBlack
import com.example.ui.theme.PureWhite
import java.io.File

@Composable
fun PdfReaderScreen(
  state: PdfUiState,
  onBack: () -> Unit,
  onMarkCompleted: () -> Unit,
  onDownload: () -> Unit = {},
) {
  val scheme = MaterialTheme.colorScheme
  val context = LocalContext.current
  var renderedPages by remember(state.pdfBytes) { mutableStateOf<List<Bitmap>>(emptyList()) }
  var renderError by remember(state.pdfBytes) { mutableStateOf<String?>(null) }
  var zoomPage by remember { mutableStateOf<Pair<Int, Bitmap>?>(null) }

  BackHandler {
    if (zoomPage != null) zoomPage = null else onBack()
  }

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
            val maxPages = renderer.pageCount.coerceAtMost(60)
            val list = ArrayList<Bitmap>(maxPages)
            for (i in 0 until maxPages) {
              renderer.openPage(i).use { page ->
                val targetWidth = 1400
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
      if (state.pdfUrl.startsWith("http") && state.pdfBytes != null) {
        IconButton(
          onClick = onDownload,
          modifier = Modifier.testTag("pdf_download_button"),
        ) {
          Icon(Icons.Default.Download, contentDescription = "Save PDF in app")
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
              Spacer(modifier = Modifier.height(12.dp))
              TactileButton(
                onClick = onDownload,
                modifier = Modifier.fillMaxWidth(),
              ) {
                Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Save PDF in app", style = MaterialTheme.typography.labelLarge)
              }
            }
          }
        }
        else -> {
          Column(modifier = Modifier.fillMaxSize()) {
            Text(
              text = "Pinch any page to zoom · ${renderedPages.size} pages",
              style = MaterialTheme.typography.labelSmall,
              color = scheme.onSurfaceVariant,
              modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp),
            )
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
                    .border(1.dp, scheme.outline, RoundedCornerShape(12.dp))
                    .clickable { zoomPage = (index + 1) to bmp },
                ) {
                  Image(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = "Page ${index + 1}",
                    modifier = Modifier.fillMaxWidth(),
                    contentScale = ContentScale.FillWidth,
                  )
                  Row(
                    modifier = Modifier
                      .fillMaxWidth()
                      .padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                  ) {
                    Text(
                      text = "Page ${index + 1} / ${renderedPages.size}",
                      style = MaterialTheme.typography.labelSmall,
                      color = scheme.onSurfaceVariant,
                    )
                    Spacer(modifier = Modifier.weight(1f))
                    Text(
                      text = "Tap to zoom",
                      style = MaterialTheme.typography.labelSmall,
                      color = scheme.onSurfaceVariant,
                    )
                  }
                }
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

  zoomPage?.let { (page, bmp) ->
    ZoomablePageDialog(
      bitmap = bmp,
      pageNumber = page,
      totalPages = renderedPages.size,
      onDismiss = { zoomPage = null },
    )
  }
}

@Composable
private fun ZoomablePageDialog(
  bitmap: Bitmap,
  pageNumber: Int,
  totalPages: Int,
  onDismiss: () -> Unit,
) {
  var scale by remember { mutableFloatStateOf(1f) }
  var offset by remember { mutableStateOf(Offset.Zero) }

  fun zoomBy(factor: Float) {
    scale = (scale * factor).coerceIn(1f, 6f)
    if (scale <= 1f) offset = Offset.Zero
  }

  Dialog(
    onDismissRequest = onDismiss,
    properties = DialogProperties(usePlatformDefaultWidth = false),
  ) {
    Box(
      modifier = Modifier
        .fillMaxSize()
        .background(InkBlack.copy(alpha = 0.97f)),
    ) {
      Image(
        bitmap = bitmap.asImageBitmap(),
        contentDescription = "Zoomed page $pageNumber",
        contentScale = ContentScale.Fit,
        modifier = Modifier
          .fillMaxSize()
          .graphicsLayer(
            scaleX = scale,
            scaleY = scale,
            translationX = offset.x,
            translationY = offset.y,
          )
          .pointerInput(Unit) {
            detectTransformGestures { _, pan, zoom, _ ->
              scale = (scale * zoom).coerceIn(1f, 6f)
              offset = if (scale <= 1f) Offset.Zero else offset + pan
            }
          },
      )
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          "Page $pageNumber / $totalPages",
          color = PureWhite,
          style = MaterialTheme.typography.labelLarge,
        )
        Spacer(modifier = Modifier.weight(1f))
        IconButton(onClick = { zoomBy(0.7f) }) {
          Icon(Icons.Default.ZoomOut, contentDescription = "Zoom out", tint = PureWhite)
        }
        IconButton(onClick = { zoomBy(1.4f) }) {
          Icon(Icons.Default.ZoomIn, contentDescription = "Zoom in", tint = PureWhite)
        }
        IconButton(onClick = onDismiss) {
          Icon(Icons.Default.Close, contentDescription = "Close", tint = PureWhite)
        }
      }
      Column(
        modifier = Modifier
          .align(Alignment.BottomCenter)
          .fillMaxWidth()
          .padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
      ) {
        Text(
          "Pinch to zoom · drag to pan · ${(scale * 100).toInt()}%",
          color = PureWhite.copy(alpha = 0.8f),
          style = MaterialTheme.typography.labelSmall,
        )
        Spacer(modifier = Modifier.height(8.dp))
        TactileButton(
          onClick = {
            scale = 1f
            offset = Offset.Zero
          },
          primary = false,
          height = 40.dp,
          modifier = Modifier.width(150.dp),
        ) {
          Text("Reset zoom", style = MaterialTheme.typography.labelMedium)
        }
      }
    }
  }
}
