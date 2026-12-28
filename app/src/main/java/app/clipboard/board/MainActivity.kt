package app.clipboard.board

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ClipStore.init(this)
        Prefs.load(this)
        handleIntent(intent)
        setContent { BoardApp() }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        // Focused now: Android always allows this read. Catches the
        // latest copy even if background capture was blocked.
        CaptureEngine.tryCapture(this, "app-open")
        if (Prefs.captureEnabled) CaptureService.start(this)
    }

    private fun handleIntent(intent: Intent?) {
        if (intent?.getBooleanExtra(EXTRA_SHOW_BOARD, false) == true) {
            window.decorView.post { OverlayManager.showBoard(this) }
        }
    }

    companion object {
        const val EXTRA_SHOW_BOARD = "show_board"
    }
}

// ------------------------------------------------------------- permission state

private data class PermissionState(
    val accessibility: Boolean,
    val overlay: Boolean,
    val notifications: Boolean,
    val battery: Boolean,
)

private fun readPermissionState(context: Context): PermissionState {
    val expected = ComponentName(context, BoardAccessibilityService::class.java)
        .flattenToString()
    val enabled = Settings.Secure.getString(
        context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
    ) ?: ""
    val accessibility = enabled.split(':').any {
        it.equals(expected, ignoreCase = true) ||
            it.endsWith("/" + BoardAccessibilityService::class.java.name)
    }
    val overlay = Build.VERSION.SDK_INT < Build.VERSION_CODES.M ||
        Settings.canDrawOverlays(context)
    val notifications = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
        ContextCompat.checkSelfPermission(
            context, Manifest.permission.POST_NOTIFICATIONS
        ) == PackageManager.PERMISSION_GRANTED
    val power = context.getSystemService(Context.POWER_SERVICE) as PowerManager
    val battery = power.isIgnoringBatteryOptimizations(context.packageName)
    return PermissionState(accessibility, overlay, notifications, battery)
}

// --------------------------------------------------------------------- UI

@Composable
private fun BoardApp() {
    val dark = isSystemInDarkTheme()
    val colors = if (dark) {
        darkColorScheme(
            primary = Color.White,
            onPrimary = Color.Black,
            background = Color(0xFF050505),
            surface = Color(0xFF1B1B1D),
            onSurface = Color.White,
            onSurfaceVariant = Color(0xFF9A9AA0),
        )
    } else {
        lightColorScheme(
            primary = Color.Black,
            onPrimary = Color.White,
            background = Color(0xFFF6F6F7),
            surface = Color.White,
            onSurface = Color.Black,
            onSurfaceVariant = Color(0xFF66666C),
        )
    }
    MaterialTheme(colorScheme = colors) {
        val background = if (dark) {
            Brush.verticalGradient(listOf(Color(0xFF1B1B1D), Color(0xFF050505)))
        } else {
            Brush.verticalGradient(listOf(Color.White, Color(0xFFF0F0F2)))
        }
        Box(Modifier.fillMaxSize().background(background)) {
            BoardScreen()
        }
    }
}

@Composable
private fun BoardScreen() {
    val context = LocalContext.current
    val entries by ClipStore.entries.collectAsState()
    var query by remember { mutableStateOf("") }
    var confirmClear by remember { mutableStateOf(false) }
    var captureOn by remember { mutableStateOf(Prefs.captureEnabled) }
    var bubbleOn by remember { mutableStateOf(Prefs.bubbleEnabled) }

    // Re-read real permission state whenever the app comes back to front.
    var resumeTick by remember { mutableIntStateOf(0) }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) resumeTick++
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    val permissions = remember(resumeTick) { readPermissionState(context) }

    val filtered = if (query.isBlank()) entries
    else entries.filter { it.text.contains(query, ignoreCase = true) }
    val pinned = filtered.filter { it.pinned }
    val recent = filtered.filter { !it.pinned }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(20.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Text("ClipUp", fontSize = 30.sp, fontWeight = FontWeight.Bold)
            Text(
                "Every copy, kept on this device. Long-press a text field " +
                    "or tap Paste and the board pops up.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 14.sp,
            )
            Spacer(Modifier.height(14.dp))
        }

        item { SetupCard(permissions) }

        item {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.72f),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Capture every copy", fontWeight = FontWeight.SemiBold)
                            Text(
                                "Accessibility + foreground service",
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(
                            checked = captureOn,
                            onCheckedChange = { on ->
                                captureOn = on
                                Prefs.setCaptureEnabled(context, on)
                                if (on) CaptureService.start(context)
                                else CaptureService.stop(context)
                                OverlayManager.refreshBubble(context)
                            },
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Edge bubble", fontWeight = FontWeight.SemiBold)
                            Text(
                                "Small handle on the screen edge",
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(
                            checked = bubbleOn,
                            onCheckedChange = { on ->
                                bubbleOn = on
                                Prefs.setBubbleEnabled(context, on)
                                OverlayManager.refreshBubble(context)
                            },
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(onClick = { OverlayManager.showBoard(context) }) {
                            Icon(Icons.Filled.ContentPaste, contentDescription = null, Modifier.size(18.dp))
                            Spacer(Modifier.size(6.dp))
                            Text("Open board")
                        }
                        TextButton(
                            onClick = { confirmClear = true },
                            enabled = entries.isNotEmpty(),
                        ) { Text("Clear history") }
                    }
                }
            }
        }

        item {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text("Search the board") },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth(),
            )
        }

        if (filtered.isEmpty()) {
            item {
                Text(
                    if (entries.isEmpty())
                        "Nothing copied yet. Copy something anywhere — it lands here and stays across reboot."
                    else "No matches for “$query”.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 24.dp),
                )
            }
        }

        if (pinned.isNotEmpty()) {
            item { SectionLabel("PINNED") }
            items(pinned, key = { it.id }) { entry -> EntryRow(entry) }
        }
        if (recent.isNotEmpty()) {
            item { SectionLabel("RECENT") }
            items(recent, key = { it.id }) { entry -> EntryRow(entry) }
        }

        item {
            Spacer(Modifier.height(8.dp))
            Text(
                "${entries.size} stored · newest 500 kept, pinned never trimmed · " +
                    "sensitive-flagged clips and password-field copies are skipped · " +
                    "no internet permission, nothing leaves this device.",
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text("Clear history?") },
            text = { Text("Pinned entries are kept. This cannot be undone.") },
            confirmButton = {
                TextButton(onClick = {
                    ClipStore.clearUnpinned()
                    confirmClear = false
                }) { Text("Clear") }
            },
            dismissButton = {
                TextButton(onClick = { confirmClear = false }) { Text("Cancel") }
            },
        )
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text,
        fontSize = 11.sp,
        letterSpacing = 1.4.sp,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 8.dp),
    )
}

@Composable
private fun EntryRow(entry: ClipEntry) {
    val context = LocalContext.current
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.72f),
        modifier = Modifier
            .fillMaxWidth()
            .clickable {
                CaptureEngine.setClipboardFromBoard(context, entry.text)
                Toast.makeText(context, "Copied", Toast.LENGTH_SHORT).show()
            },
    ) {
        Row(
            Modifier.padding(start = 14.dp, top = 10.dp, bottom = 10.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    entry.text.replace("\n", " "),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    fontSize = 14.sp,
                )
                Text(
                    OverlayManager.relativeTime(entry.createdAt),
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            IconButton(onClick = { ClipStore.setPinned(entry.id, !entry.pinned) }) {
                Icon(
                    Icons.Filled.PushPin,
                    contentDescription = if (entry.pinned) "Unpin" else "Pin",
                    tint = if (entry.pinned) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            IconButton(onClick = { ClipStore.delete(entry.id) }) {
                Icon(
                    Icons.Filled.Delete,
                    contentDescription = "Delete",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun SetupCard(permissions: PermissionState) {
    val context = LocalContext.current
    val allDone = permissions.accessibility && permissions.overlay &&
        permissions.notifications && permissions.battery
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.72f),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                if (allDone) "Setup complete" else "Setup",
                fontWeight = FontWeight.SemiBold,
                fontSize = 16.sp,
            )
            SetupRow(
                done = permissions.accessibility,
                title = "Accessibility service",
                subtitle = "Detects Copy/Paste, pops the board up, pastes for you",
            ) {
                context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            }
            SetupRow(
                done = permissions.overlay,
                title = "Display over other apps",
                subtitle = "The small board window and edge bubble",
            ) {
                context.startActivity(
                    Intent(
                        Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                        Uri.parse("package:" + context.packageName),
                    )
                )
            }
            SetupRow(
                done = permissions.notifications,
                title = "Notifications",
                subtitle = "Capture status with an Open board action",
            ) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    (context as? ComponentActivity)?.let { activity ->
                        ActivityCompat.requestPermissions(
                            activity,
                            arrayOf(Manifest.permission.POST_NOTIFICATIONS),
                            41,
                        )
                    }
                }
            }
            SetupRow(
                done = permissions.battery,
                title = "Battery: unrestricted",
                subtitle = "Stops the system killing capture in the background",
            ) {
                try {
                    context.startActivity(
                        Intent(
                            Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                            Uri.parse("package:" + context.packageName),
                        )
                    )
                } catch (e: Exception) {
                    context.startActivity(
                        Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
                    )
                }
            }
            if (!allDone) {
                Text(
                    "Samsung note: also set ClipUp to “Unrestricted” under " +
                        "Settings → Battery → Background usage limits, or One UI " +
                        "may stop capture after a while.",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 6.dp),
                )
            }
        }
    }
}

@Composable
private fun SetupRow(
    done: Boolean,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(enabled = !done, onClick = onClick)
            .padding(vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            if (done) Icons.Filled.CheckCircle else Icons.Filled.RadioButtonUnchecked,
            contentDescription = null,
            tint = if (done) MaterialTheme.colorScheme.primary
            else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(22.dp),
        )
        Spacer(Modifier.size(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 14.sp, fontWeight = FontWeight.Medium)
            Text(
                subtitle,
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (!done) {
            Text(
                "Enable",
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary,
            )
        }
    }
}
