package com.example.ui.screens

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.DriveFileMove
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.automirrored.filled.InsertDriveFile
import androidx.compose.material3.CircularProgressIndicator
import androidx.core.graphics.createBitmap
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.local.VaultFileEntity
import com.example.data.local.VaultFolderEntity
import com.example.data.local.VaultMediaType
import com.example.ui.components.GlassCard
import com.example.ui.components.MoveToFolderDialog
import com.example.ui.components.ReAuthPinDialog
import com.example.ui.components.RenameDialog
import com.example.ui.components.SecurityBadge
import com.example.ui.components.SyncStatusBadge
import com.example.ui.theme.ThreatRed
import com.example.ui.theme.VaultBgPrimary
import com.example.ui.util.FormattingUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

@Composable
fun SecureFileViewerScreen(
    file: VaultFileEntity,
    folders: List<VaultFolderEntity>,
    decryptBytes: suspend (VaultFileEntity) -> Result<ByteArray>,
    verifyPinOnce: suspend (String) -> Boolean,
    onExportToUri: (VaultFileEntity, android.net.Uri) -> Unit,
    onRename: (VaultFileEntity, String) -> Unit,
    onMove: (VaultFileEntity, String?) -> Unit,
    onDelete: (VaultFileEntity) -> Unit,
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current

    var loading by remember(file.id) { mutableStateOf(true) }
    var error by remember(file.id) { mutableStateOf<String?>(null) }
    var imageBitmap by remember(file.id) { mutableStateOf<Bitmap?>(null) }
    var textPreview by remember(file.id) { mutableStateOf<String?>(null) }
    var pdfTempFile by remember(file.id) { mutableStateOf<File?>(null) }
    var pdfPageBitmap by remember(file.id) { mutableStateOf<Bitmap?>(null) }
    var pdfPageIndex by remember(file.id) { mutableIntStateOf(0) }
    var pdfPageCount by remember(file.id) { mutableIntStateOf(0) }

    var showInfo by remember { mutableStateOf(false) }
    var showRename by remember { mutableStateOf(false) }
    var showMove by remember { mutableStateOf(false) }
    var pendingAuthAction by remember { mutableStateOf<String?>(null) } // "EXPORT" or "DELETE"

    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }

    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument(file.mimeType.ifBlank { "*/*" })
    ) { uri ->
        if (uri != null) onExportToUri(file, uri)
    }

    LaunchedEffect(file.id) {
        loading = true
        error = null
        val res = decryptBytes(file)
        res.onSuccess { bytes ->
            when {
                file.mediaType == VaultMediaType.PHOTO.name || file.mimeType.startsWith("image/") -> {
                    imageBitmap = withContext(Dispatchers.Default) {
                        BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                    }
                }
                file.mimeType.contains("pdf") || file.name.endsWith(".pdf", ignoreCase = true) -> {
                    val temp = File(context.cacheDir, "vx_pdf_preview_${file.id}.pdf")
                    withContext(Dispatchers.IO) { temp.writeBytes(bytes) }
                    pdfTempFile = temp
                }
                file.mimeType.startsWith("text/") || file.name.endsWith(".txt", true) || file.name.endsWith(".md", true) || file.name.endsWith(".csv", true) || file.name.endsWith(".json", true) -> {
                    textPreview = String(bytes.take(256_000).toByteArray(), Charsets.UTF_8)
                }
            }
        }.onFailure {
            error = it.localizedMessage ?: "Failed to authenticate & decrypt file."
        }
        loading = false
    }

    LaunchedEffect(pdfTempFile, pdfPageIndex) {
        val f = pdfTempFile ?: return@LaunchedEffect
        withContext(Dispatchers.IO) {
            try {
                ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                    PdfRenderer(pfd).use { renderer ->
                        pdfPageCount = renderer.pageCount
                        if (renderer.pageCount > 0) {
                            val safeIdx = pdfPageIndex.coerceIn(0, renderer.pageCount - 1)
                            renderer.openPage(safeIdx).use { page ->
                                val bmp = createBitmap(
                                    (page.width * 2).coerceAtMost(2048),
                                    (page.height * 2).coerceAtMost(2048)
                                )
                                bmp.eraseColor(android.graphics.Color.WHITE)
                                page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                                pdfPageBitmap = bmp
                            }
                        }
                    }
                }
            } catch (_: OutOfMemoryError) {
                error = "PDF page is too large to render on this device."
            } catch (e: Exception) {
                error = e.localizedMessage ?: "Unable to render PDF preview."
            }
        }
    }

    // Securely delete temporary decrypted PDF preview file when leaving viewer
    DisposableEffect(Unit) {
        onDispose {
            pdfTempFile?.let { runCatching { it.delete() } }
            imageBitmap = null
            pdfPageBitmap = null
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(VaultBgPrimary)
    ) {
        // Top Action Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Color.White)
            }
            Text(
                file.name,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            IconButton(onClick = { showInfo = !showInfo }) {
                Icon(Icons.Default.Info, contentDescription = "File info")
            }
            IconButton(onClick = { showRename = true }) {
                Icon(Icons.Default.Edit, contentDescription = "Rename")
            }
            IconButton(onClick = { showMove = true }) {
                Icon(Icons.AutoMirrored.Filled.DriveFileMove, contentDescription = "Move")
            }
            IconButton(onClick = { pendingAuthAction = "EXPORT" }) {
                Icon(Icons.Default.Download, contentDescription = "Export decrypted copy")
            }
            IconButton(onClick = { pendingAuthAction = "DELETE" }) {
                Icon(Icons.Default.Delete, contentDescription = "Delete", tint = ThreatRed)
            }
        }

        if (showInfo) {
            GlassCard(modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SecurityBadge(label = "AES-256-GCM")
                    SyncStatusBadge(file.syncStatus)
                }
                Spacer(Modifier.height(8.dp))
                Text("Size: ${FormattingUtils.formatBytes(file.sizeBytes)} (${file.chunkCount} chunks)", style = MaterialTheme.typography.bodySmall)
                Text("MIME: ${file.mimeType}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("SHA-256: ${file.sha256Hex.take(24)}…", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.secondary)
                file.syncError?.let {
                    Spacer(Modifier.height(4.dp))
                    Text(it, style = MaterialTheme.typography.labelSmall, color = ThreatRed)
                }
            }
        }

        Box(modifier = Modifier.fillMaxSize().weight(1f), contentAlignment = Alignment.Center) {
            when {
                loading -> CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                error != null -> Text(error!!, color = ThreatRed, modifier = Modifier.padding(24.dp))
                imageBitmap != null -> {
                    Image(
                        bitmap = imageBitmap!!.asImageBitmap(),
                        contentDescription = file.name,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxSize()
                            .pointerInput(Unit) {
                                detectTransformGestures { _, pan, zoom, _ ->
                                    val newScale = (scale * zoom).coerceIn(1f, 5f)
                                    scale = newScale
                                    offset = if (newScale > 1f) offset + pan else Offset.Zero
                                }
                            }
                            .graphicsLayer(
                                scaleX = scale,
                                scaleY = scale,
                                translationX = offset.x,
                                translationY = offset.y
                            )
                    )
                }
                pdfPageBitmap != null -> {
                    Column(modifier = Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
                        Image(
                            bitmap = pdfPageBitmap!!.asImageBitmap(),
                            contentDescription = "PDF page ${pdfPageIndex + 1}",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxWidth().weight(1f).padding(12.dp)
                        )
                        if (pdfPageCount > 1) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                IconButton(
                                    onClick = { if (pdfPageIndex > 0) pdfPageIndex-- },
                                    enabled = pdfPageIndex > 0
                                ) { Icon(Icons.Default.ChevronLeft, contentDescription = "Previous page") }
                                Text("Page ${pdfPageIndex + 1} / $pdfPageCount", style = MaterialTheme.typography.labelMedium)
                                IconButton(
                                    onClick = { if (pdfPageIndex < pdfPageCount - 1) pdfPageIndex++ },
                                    enabled = pdfPageIndex < pdfPageCount - 1
                                ) { Icon(Icons.Default.ChevronRight, contentDescription = "Next page") }
                            }
                        }
                    }
                }
                textPreview != null -> {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(16.dp)
                    ) {
                        Text(textPreview!!, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
                    }
                }
                else -> {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(24.dp)) {
                        Icon(Icons.AutoMirrored.Filled.InsertDriveFile, contentDescription = null, modifier = Modifier.padding(12.dp), tint = MaterialTheme.colorScheme.secondary)
                        Text("Encrypted binary stored safely", style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(6.dp))
                        Text("Tap the Export icon above (PIN required) to decrypt a copy outside VaultX.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }

    if (showRename) {
        RenameDialog(
            currentName = file.name,
            onConfirm = { name -> onRename(file, name); showRename = false },
            onDismiss = { showRename = false }
        )
    }

    if (showMove) {
        MoveToFolderDialog(
            folders = folders,
            onSelectFolder = { fid -> onMove(file, fid); showMove = false },
            onDismiss = { showMove = false }
        )
    }

    pendingAuthAction?.let { action ->
        ReAuthPinDialog(
            title = if (action == "EXPORT") "Confirm Export" else "Confirm Permanent Delete",
            subtitle = if (action == "EXPORT")
                "Verify your PIN before decrypting \"${file.name}\" outside the vault."
            else
                "Verify your PIN to permanently shred \"${file.name}\".",
            onVerifyPin = verifyPinOnce,
            onAuthenticated = {
                pendingAuthAction = null
                if (action == "EXPORT") exportLauncher.launch(file.name)
                else { onDelete(file); onBack() }
            },
            onDismiss = { pendingAuthAction = null }
        )
    }
}
