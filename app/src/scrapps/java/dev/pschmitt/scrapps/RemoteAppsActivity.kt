package dev.pschmitt.scrapps

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.util.Log
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.scrcpy.remote.R
import com.scrcpy.remote.data.DeviceRepository
import com.scrcpy.remote.data.SavedDevice
import com.scrcpy.remote.ui.ScrcpyRemoteTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import com.scrcpy.remote.ui.design.DeviceAvatar
import com.scrcpy.remote.ui.design.avatarPaletteIndex

/**
 * Scrapps' own screen: pick a saved device, see its apps with their real icons, and open one in a
 * virtual display or pin it to the home screen as if it were installed here.
 */
class RemoteAppsActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val repository = DeviceRepository.get(this)
        setContent {
            ScrcpyRemoteTheme {
                val devices by repository.devices.collectAsState()
                var selectedId by rememberSaveable { mutableStateOf(intent.getStringExtra(EXTRA_DEVICE_ID)) }
                val selected = devices.firstOrNull { it.id == selectedId }
                if (selected == null) {
                    DevicePicker(devices, onPick = { selectedId = it.id }, onBack = ::finish)
                } else {
                    BackHandler { selectedId = null }
                    AppGrid(selected, onBack = { selectedId = null })
                }
            }
        }
    }

    companion object {
        const val EXTRA_DEVICE_ID = "dev.pschmitt.scrapps.DEVICE_ID"

        fun newIntent(context: Context, deviceId: String? = null): Intent =
            Intent(context, RemoteAppsActivity::class.java).putExtra(EXTRA_DEVICE_ID, deviceId)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DevicePicker(devices: List<SavedDevice>, onPick: (SavedDevice) -> Unit, onBack: () -> Unit) {
    Scaffold(topBar = {
        TopAppBar(
            title = { Text(stringResource(R.string.scrapps_pick_device)) },
            navigationIcon = { BackButton(onBack) },
            actions = { OptionsMenu() },
        )
    }) { padding ->
        if (devices.isEmpty()) {
            Text(
                stringResource(R.string.scrapps_no_devices),
                modifier = Modifier.padding(padding).padding(24.dp),
            )
            return@Scaffold
        }
        LazyColumn(
            Modifier.padding(padding).fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            items(devices.sortedByDescending { it.isFavorite }, key = { it.id }) { device ->
                DeviceCard(device) { onPick(device) }
            }
        }
    }
}

private sealed interface AppsState {
    data object Loading : AppsState
    data object AwaitingAuthorisation : AppsState
    data class Loaded(val apps: List<RemoteApp>) : AppsState
    data class Failed(val message: String) : AppsState
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AppGrid(device: SavedDevice, onBack: () -> Unit) {
    val context = LocalContext.current
    val name = device.name.ifBlank { device.host }
    var attempt by remember { mutableIntStateOf(0) }
    var state by remember(device.id) { mutableStateOf<AppsState>(AppsState.Loading) }
    var query by rememberSaveable { mutableStateOf("") }
    var chosen by remember { mutableStateOf<RemoteApp?>(null) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(device.id, attempt) {
        state = AppsState.Loading
        state = try {
            val server = DeviceRepository.get(context).connectionSettings(device.id).serverVersion
            val apps = withContext(Dispatchers.IO) {
                RemoteAppCatalog.fetch(context, device.host, device.port, server, ICON_PX) {
                    state = AppsState.AwaitingAuthorisation
                }
            }
            AppsState.Loaded(apps)
        } catch (e: Exception) {
            Log.w(TAG, "Reading the apps of ${device.id} failed", e)
            AppsState.Failed(describe(e))
        }
    }

    Scaffold(topBar = {
        TopAppBar(
            title = { Text(name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            navigationIcon = { BackButton(onBack) },
            actions = { OptionsMenu() },
        )
    }) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            when (val current = state) {
                AppsState.Loading, AppsState.AwaitingAuthorisation -> Centered {
                    CircularProgressIndicator()
                    Spacer(Modifier.height(16.dp))
                    Text(
                        if (current == AppsState.AwaitingAuthorisation) {
                            stringResource(R.string.status_accept_on_device, device.host)
                        } else {
                            stringResource(R.string.scrapps_loading_apps, name)
                        },
                        textAlign = TextAlign.Center,
                    )
                }
                is AppsState.Failed -> Centered {
                    Text(stringResource(R.string.scrapps_load_failed, name, current.message), textAlign = TextAlign.Center)
                    Spacer(Modifier.height(16.dp))
                    Button(onClick = { attempt++ }) { Text(stringResource(R.string.scrapps_retry)) }
                }
                is AppsState.Loaded -> {
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        singleLine = true,
                        leadingIcon = { Icon(Icons.Default.Search, null) },
                        placeholder = { Text(stringResource(R.string.scrapps_search_apps)) },
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                    )
                    val needle = query.trim()
                    val shown = current.apps.filter {
                        needle.isEmpty() || it.label.contains(needle, true) || it.packageName.contains(needle, true)
                    }
                    LazyVerticalGrid(
                        columns = GridCells.Adaptive(88.dp),
                        modifier = Modifier.fillMaxSize(),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        items(shown, key = { it.packageName }) { app ->
                            AppTile(app) { chosen = app }
                        }
                    }
                }
            }
        }
    }

    chosen?.let { app ->
        val stub = StubApk.packageName(device, app)
        val inDrawer = remember(stub) { StubInstaller.isInstalled(context, stub) }
        AlertDialog(
            onDismissRequest = { chosen = null },
            icon = { AppIcon(app, 56) },
            title = { Text(app.label) },
            text = {
                Column {
                    Text(app.packageName)
                    TextButton(onClick = {
                        chosen = null
                        if (!AppShortcuts.supported(context) || !AppShortcuts.requestPin(context, device, app)) {
                            Toast.makeText(context, R.string.scrapps_pin_unsupported, Toast.LENGTH_LONG).show()
                        }
                    }) { Text(stringResource(R.string.scrapps_add_to_home)) }
                    TextButton(onClick = {
                        chosen = null
                        scope.launch { toggleDrawer(context, device, app, stub, inDrawer) }
                    }) {
                        Text(stringResource(if (inDrawer) R.string.scrapps_remove_from_drawer else R.string.scrapps_add_to_drawer))
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    chosen = null
                    context.startActivity(
                        ScrappsLaunch.mirrorIntent(context, device.host, device.port, device.id, app.packageName),
                    )
                }) { Text(stringResource(R.string.scrapps_open)) }
            },
        )
    }
}

/** Installs or removes the launcher stub that shows [app] in the app drawer; see [StubApk]. */
private suspend fun toggleDrawer(context: Context, device: SavedDevice, app: RemoteApp, stub: String, installed: Boolean) {
    val outcome = runCatching {
        if (installed) {
            StubInstaller.uninstall(context, stub)
        } else {
            Toast.makeText(context, context.getString(R.string.scrapps_drawer_installing, app.label), Toast.LENGTH_SHORT).show()
            val apk = withContext(Dispatchers.IO) { StubApk.build(context, device, app) }
            StubInstaller.install(context, apk).also { apk.delete() }
        }
    }.getOrElse { error ->
        Log.w(TAG, "Could not change the app drawer entry", error)
        StubInstaller.Outcome(false, "", describe(error))
    }
    val message = when {
        !outcome.ok -> context.getString(R.string.scrapps_drawer_failed, app.label, outcome.message)
        installed -> context.getString(R.string.scrapps_drawer_removed, app.label)
        else -> context.getString(R.string.scrapps_drawer_installed, app.label, outcome.route)
    }
    Toast.makeText(context, message, Toast.LENGTH_LONG).show()
}

/** Scrapps' options: for now whether new remote-app icons get the Scrapps badge. */
@Composable
private fun OptionsMenu() {
    val context = LocalContext.current
    var open by remember { mutableStateOf(false) }
    var badge by remember { mutableStateOf(RemoteIcons.badgeEnabled(context)) }
    IconButton(onClick = { open = true }) {
        Icon(Icons.Filled.MoreVert, contentDescription = stringResource(R.string.scrapps_options))
    }
    DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
        DropdownMenuItem(
            text = { Text(stringResource(R.string.scrapps_badge_icons)) },
            trailingIcon = { Checkbox(checked = badge, onCheckedChange = null) },
            onClick = {
                badge = !badge
                RemoteIcons.setBadgeEnabled(context, badge)
            },
        )
    }
}

/** A saved device as upstream's main screen shows it: its avatar, name and address. */
@Composable
private fun DeviceCard(device: SavedDevice, onClick: () -> Unit) {
    Card(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            DeviceAvatar(device.name, avatarPaletteIndex(device.id), icon = device.avatarIcon, size = 48.dp)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    device.name.ifBlank { device.host },
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    device.address,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (device.isFavorite) {
                Icon(Icons.Filled.Star, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            }
            Icon(
                Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun AppTile(app: RemoteApp, onClick: () -> Unit) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 12.dp, horizontal = 4.dp),
    ) {
        AppIcon(app, 56)
        Spacer(Modifier.height(6.dp))
        Text(
            app.label,
            style = MaterialTheme.typography.bodySmall,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun AppIcon(app: RemoteApp, sizeDp: Int) {
    val bitmap = app.icon
    if (bitmap == null) {
        Box(Modifier.size(sizeDp.dp).clip(CircleShape))
        return
    }
    val image = remember(bitmap) { bitmap.asImageBitmap() }
    // An adaptive icon arrives with its full 108 dp layers; show the masked 72 dp middle as a circle.
    val modifier = if (app.adaptive) Modifier.size(sizeDp.dp).clip(CircleShape) else Modifier.size(sizeDp.dp)
    Box(modifier, contentAlignment = Alignment.Center) {
        Image(
            image,
            contentDescription = null,
            modifier = if (app.adaptive) Modifier.requiredSize((sizeDp * 1.5f).dp) else Modifier.fillMaxSize(),
        )
    }
}

@Composable
private fun Centered(content: @Composable () -> Unit) {
    Column(
        Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) { content() }
}

@Composable
private fun BackButton(onBack: () -> Unit) {
    IconButton(onClick = onBack) {
        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.scrapps_back))
    }
}

private const val ICON_PX = 288
private const val TAG = "ScrappsApps"

/** The exception and its causes, each with its type, so "IOException" alone never stands for an error. */
private fun describe(error: Throwable): String =
    generateSequence(error) { it.cause?.takeIf { cause -> cause !== it } }
        .take(3)
        .joinToString(" ← ") { e -> e.message?.takeIf(String::isNotBlank)?.let { "${e.javaClass.simpleName}: $it" } ?: e.javaClass.simpleName }
