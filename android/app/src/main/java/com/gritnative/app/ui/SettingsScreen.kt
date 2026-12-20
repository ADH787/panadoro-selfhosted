package com.gritnative.app.ui

import android.Manifest
import android.app.AlarmManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import com.gritnative.app.ui.components.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.gritnative.app.BuildConfig
import com.gritnative.app.data.AppSettings
import com.gritnative.app.data.AuthService
import com.gritnative.app.data.Backend
import com.gritnative.app.data.FirestoreSync
import com.gritnative.app.data.LeaderboardService
import com.gritnative.app.data.Store
import com.gritnative.app.data.StoreRepository
import com.gritnative.app.data.SyncStatus
import com.gritnative.app.data.SyncUiState
import com.gritnative.app.data.ThemeMode
import com.gritnative.app.data.activeCategories
import com.gritnative.app.data.activeHabits
import com.gritnative.app.data.categoryById
import com.gritnative.app.timer.FocusDnd
import com.gritnative.app.ui.components.FormChip
import com.gritnative.app.ui.components.GritButton
import com.gritnative.app.ui.components.GritButtonStyle
import com.gritnative.app.ui.components.GritField
import com.gritnative.app.ui.components.GritPanel
import com.gritnative.app.ui.components.RoundIconButton
import com.gritnative.app.ui.components.SegmentOption
import com.gritnative.app.ui.components.SegmentedSelector
import com.gritnative.app.ui.components.SettingsRow
import com.gritnative.app.ui.components.SettingsSection
import com.gritnative.app.ui.components.ShapeBadge
import com.gritnative.app.ui.components.Stepper
import com.gritnative.app.ui.components.ToggleRow
import com.gritnative.app.ui.components.translateText
import com.gritnative.app.ui.theme.Grit
import com.gritnative.app.ui.theme.LocalPanadoro
import com.gritnative.app.ui.theme.Symbol
import com.gritnative.app.ui.theme.panadoroDropShadow
import com.gritnative.app.ui.theme.panadoroShape
import com.gritnative.app.widgets.WidgetCatalog
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * Settings keeps the local-first promises visible: appearance, the shape of a
 * week, the Firebase sync key, and a reset that is deliberately two taps.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    store: Store,
    settings: AppSettings,
    syncState: SyncUiState,
    onNewCategory: () -> Unit,
    onEditCategory: (String) -> Unit,
    onDeleteCategory: (String) -> Unit
) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val auth by AuthService.state.collectAsState()
    var emailInput by remember(auth.email) { mutableStateOf(auth.email) }
    var passwordInput by remember { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(false) }
    var resetArmed by remember { mutableStateOf(false) }
    var notificationsEnabled by remember {
        mutableStateOf(NotificationManagerCompat.from(context).areNotificationsEnabled())
    }
    var exactAlarmsEnabled by remember { mutableStateOf(canScheduleExactAlarms(context)) }
    var hasDndAccess by remember { mutableStateOf(FocusDnd.hasPolicyAccess(context)) }
    var overlayAllowed by remember { mutableStateOf(Settings.canDrawOverlays(context)) }
    var awaitingOverlayGrant by remember { mutableStateOf(false) }
    val selfHosted = Backend.isSelfHosted
    var serverUrlInput by remember { mutableStateOf(if (selfHosted) Backend.serverUrl else "") }
    var serverStatus by remember { mutableStateOf("") }
    var serverOk by remember { mutableStateOf(false) }
    var checkingServer by remember { mutableStateOf(false) }
    var insecureTls by remember { mutableStateOf(Backend.allowInsecureTls) }
    var syncInterval by remember { mutableIntStateOf(Backend.syncIntervalSec) }

    fun saveAndTestServer() {
        if (checkingServer) return
        val normalized = Backend.normalizeUrl(serverUrlInput)
        serverUrlInput = normalized
        val changed = normalized != Backend.serverUrl
        Backend.serverUrl = normalized
        if (changed && auth.signedIn) {
            // Tokens from the previous server are meaningless on the new one.
            AuthService.signOut()
        }
        if (normalized.isBlank()) {
            serverOk = false
            serverStatus = "Enter your server URL first"
            return
        }
        checkingServer = true
        serverStatus = "Checking…"
        scope.launch {
            val health = Backend.testConnection(normalized)
            serverOk = health.ok
            serverStatus = if (health.ok) {
                "Connected" + (if (health.version.isNotBlank()) " · v${health.version}" else "") +
                    (if (!health.allowRegistration) " · sign-ups are closed" else "")
            } else {
                health.message
            }
            checkingServer = false
        }
    }

    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                notificationsEnabled =
                    NotificationManagerCompat.from(context).areNotificationsEnabled()
                exactAlarmsEnabled = canScheduleExactAlarms(context)
                hasDndAccess = FocusDnd.hasPolicyAccess(context)
                // Never leave the switch on when the system grant is still
                // missing: FocusDnd would quietly do nothing.
                if (StoreRepository.currentSettings.focusDnd && !hasDndAccess) {
                    StoreRepository.setFocusDnd(false)
                }
                overlayAllowed = Settings.canDrawOverlays(context)
                if (awaitingOverlayGrant) {
                    // Back from Android's "Display over other apps" screen:
                    // switch the bubble on only if the grant actually landed.
                    awaitingOverlayGrant = false
                    if (overlayAllowed) StoreRepository.setFloatingBubble(true)
                } else if (StoreRepository.currentSettings.floatingBubble && !overlayAllowed) {
                    // The overlay grant was revoked outside the app; turn the
                    // switch off so the UI never promises a bubble that cannot show.
                    StoreRepository.setFloatingBubble(false)
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val notificationPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        notificationsEnabled = granted
        if (!granted) openNotificationSettings(context)
    }
    val exactAlarmSettings = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        exactAlarmsEnabled = canScheduleExactAlarms(context)
    }
    val overlayPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        // The ON_RESUME observer above completes the toggle once the grant is
        // known; this keeps the local flag fresh for the permission row.
        overlayAllowed = Settings.canDrawOverlays(context)
    }
    val exportBackup = rememberLauncherForActivityResult(
        SaveBackupDocument()
    ) { uri -> if (uri != null) StoreRepository.exportBackup(uri) }
    val importBackup = rememberLauncherForActivityResult(
        OpenBackupDocument()
    ) { uri -> if (uri != null) StoreRepository.importBackup(uri) }

    LaunchedEffect(resetArmed) {
        if (resetArmed) {
            delay(5_000)
            resetArmed = false
        }
    }

    val configured = auth.signedIn
    val statusColor = when (syncState.status) {
        SyncStatus.ERROR -> MaterialTheme.colorScheme.error
        SyncStatus.SYNCED -> Grit.colors.success
        SyncStatus.SYNCING -> MaterialTheme.colorScheme.tertiary
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    val statusContainer = when (syncState.status) {
        SyncStatus.ERROR -> MaterialTheme.colorScheme.errorContainer
        SyncStatus.SYNCED -> Grit.colors.successContainer
        else -> Grit.colors.field
    }
    val statusContent = when (syncState.status) {
        SyncStatus.ERROR -> MaterialTheme.colorScheme.onErrorContainer
        SyncStatus.SYNCED -> Grit.colors.onSuccessContainer
        else -> MaterialTheme.colorScheme.onSurface
    }
    val statusIcon = when (syncState.status) {
        SyncStatus.ERROR -> "cloud_off"
        SyncStatus.SYNCED -> "cloud_done"
        SyncStatus.SYNCING -> "cloud_sync"
        else -> "cloud"
    }
    val statusText = syncState.message.ifBlank {
        when (syncState.status) {
            SyncStatus.SYNCED -> "Synced"
            SyncStatus.SYNCING -> "Syncing…"
            SyncStatus.ERROR -> "Sync needs attention"
            SyncStatus.IDLE -> "Ready to sync"
            SyncStatus.OFF -> "Sign in to sync"
        }
    }
    val lastSync = syncState.lastSyncAt.ifBlank { settings.lastSyncAt }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = LocalTopBarInset.current, bottom = 112.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item(key = "language") {
            SettingsSection(title = "Language", symbol = "translate", collapsible = true, initiallyExpanded = false, summary = "App language and direction") {
                SettingsRow(
                    symbol = "translate",
                    title = "App language",
                    description = "Arabic switches the whole app to RTL"
                )
                SegmentedSelector(
                    options = listOf(
                        SegmentOption("system", "System"),
                        SegmentOption("en", "English"),
                        SegmentOption("ar", "العربية")
                    ),
                    selected = settings.language,
                    onSelect = { StoreRepository.setLanguage(it) },
                    modifier = Modifier.padding(horizontal = 4.dp)
                )
            }
        }

        item(key = "appearance") {
            SettingsSection(title = "Appearance", symbol = "palette", collapsible = true, initiallyExpanded = false, summary = "Theme, font, colors and AMOLED") {
                SettingsRow(
                    symbol = "contrast",
                    title = "Theme",
                    description = "System, light, dark, or the hand-drawn Panadoro skin"
                )
                SegmentedSelector(
                    options = listOf(
                        SegmentOption(ThemeMode.SYSTEM, "System", "contrast"),
                        SegmentOption(ThemeMode.LIGHT, "Light", "light_mode"),
                        SegmentOption(ThemeMode.DARK, "Dark", "dark_mode"),
                        SegmentOption(ThemeMode.PANADORO, "Panadoro", "brush")
                    ),
                    selected = settings.themeMode,
                    onSelect = { StoreRepository.setThemeMode(it) },
                    modifier = Modifier.padding(horizontal = 4.dp)
                )
                // The hand-drawn skin sets its own face, palette and dark
                // paper. Leaving these controls visible would offer choices
                // that silently do nothing, so they return with the classic
                // themes instead.
                if (settings.themeMode != ThemeMode.PANADORO) {
                    Spacer(Modifier.height(2.dp))
                    SettingsRow(
                        symbol = "edit_note",
                        title = "App font"
                    )
                    SegmentedSelector(
                        options = listOf(
                            SegmentOption("google", "DynaPuff"),
                            SegmentOption("system", "System")
                        ),
                        selected = settings.appFont,
                        onSelect = { StoreRepository.setAppFont(it) },
                        modifier = Modifier.padding(horizontal = 4.dp)
                    )
                    Spacer(Modifier.height(2.dp))
                    SettingsRow(
                        symbol = "palette",
                        title = "Color profile",
                        description = "Dynamic, forest, ocean, amber, rose, violet or slate"
                    )
                    FlowRow(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf(
                            "dynamic" to "Dynamic",
                            "forest" to "Forest",
                            "ocean" to "Ocean",
                            "amber" to "Amber",
                            "rose" to "Rose",
                            "violet" to "Violet",
                            "slate" to "Slate"
                        ).forEach { (id, label) ->
                            FormChip(
                                label = label,
                                selected = settings.colorProfile == id,
                                onClick = { StoreRepository.setColorProfile(id) }
                            )
                        }
                    }
                    ToggleRow(
                        symbol = "nightlight",
                        label = "AMOLED black",
                        description = "Pure black surfaces in the dark theme",
                        checked = settings.amoled,
                        onCheckedChange = { StoreRepository.setAmoled(it) },
                        accent = MaterialTheme.colorScheme.onSurface,
                        accentContainer = MaterialTheme.colorScheme.surfaceContainerHighest,
                        accentOn = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }

        item(key = "tabs") {
            SettingsSection(title = "Tabs", symbol = "filter_list", collapsible = true, initiallyExpanded = false, summary = "Choose which bottom tabs are shown") {
                listOf(
                    "today" to ("Habits" to "wb_sunny"),
                    "tasks" to ("Tasks" to "checklist"),
                    "focus" to ("Focus" to "psychiatry"),
                    "stats" to ("Stats" to "monitoring"),
                    "ranks" to ("Ranks" to "emoji_events")
                ).forEachIndexed { index, (id, meta) ->
                    if (index > 0) BoxDivider()
                    ToggleRow(
                        symbol = meta.second,
                        label = meta.first,
                        description = "",
                        checked = id !in settings.hiddenTabs,
                        onCheckedChange = { shown -> StoreRepository.setTabHidden(id, !shown) }
                    )
                }
            }
        }

        item(key = "week") {
            SettingsSection(title = "Week", symbol = "date_range", collapsible = true, initiallyExpanded = false, summary = "Week start day") {
                SettingsRow(
                    symbol = "date_range",
                    title = "Week starts on",
                    description = "Used by streaks and the weekly view",
                    trailing = {
                        Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                            FormChip(
                                label = "Monday",
                                selected = settings.weekStartMonday,
                                onClick = { StoreRepository.setWeekStartMonday(true) }
                            )
                            FormChip(
                                label = "Sunday",
                                selected = !settings.weekStartMonday,
                                onClick = { StoreRepository.setWeekStartMonday(false) }
                            )
                        }
                    }
                )
            }
        }

        item(key = "alerts") {
            SettingsSection(title = "Alerts", symbol = "notifications", collapsible = true, initiallyExpanded = false, summary = "Alarm, DND, always-on display, floating bubble and permissions") {
                ToggleRow(
                    symbol = "alarm",
                    label = "Alarm sound",
                    description = "Ring and vibrate when a focus phase ends",
                    checked = settings.alarmSound,
                    onCheckedChange = { StoreRepository.setAlarmSound(it) },
                    accent = MaterialTheme.colorScheme.tertiary,
                    accentContainer = MaterialTheme.colorScheme.tertiaryContainer,
                    accentOn = MaterialTheme.colorScheme.onTertiaryContainer
                )
                BoxDivider()
                ToggleRow(
                    symbol = "do_not_disturb_on",
                    label = "Do Not Disturb while focusing",
                    description = if (settings.focusDnd && !hasDndAccess) {
                        "DND access is missing — turn this on again and allow Panadoro in Android settings"
                    } else {
                        "Quiets calls and notifications while a focus phase runs — the session alarm still rings"
                    },
                    checked = settings.focusDnd,
                    onCheckedChange = { enabled ->
                        StoreRepository.setFocusDnd(enabled)
                        if (enabled && !hasDndAccess) {
                            FocusDnd.requestPolicyAccess(context)
                        }
                    },
                    accent = MaterialTheme.colorScheme.error,
                    accentContainer = MaterialTheme.colorScheme.errorContainer,
                    accentOn = MaterialTheme.colorScheme.onErrorContainer
                )
                BoxDivider()
                ToggleRow(
                    symbol = "bedtime",
                    label = "Always-on display",
                    description = "While a phase runs, a dim countdown stays on the screen — " +
                        "it appears by itself after a quiet minute, or use the moon button on the focus stage",
                    checked = settings.alwaysOnDisplay,
                    onCheckedChange = { StoreRepository.setAlwaysOnDisplay(it) }
                )
                BoxDivider()
                ToggleRow(
                    symbol = "floating_bubble",
                    label = "Floating timer bubble",
                    description = "A draggable timer bubble stays on the screen edge over other apps — " +
                        "tap it for play/pause and skip. Needs “Display over other apps”",
                    checked = settings.floatingBubble,
                    onCheckedChange = { enabled ->
                        if (!enabled) {
                            awaitingOverlayGrant = false
                            StoreRepository.setFloatingBubble(false)
                        } else if (Settings.canDrawOverlays(context)) {
                            StoreRepository.setFloatingBubble(true)
                        } else {
                            awaitingOverlayGrant = true
                            Toast.makeText(
                                context,
                                translateText("Allow “Display over other apps” to show the timer bubble"),
                                Toast.LENGTH_LONG
                            ).show()
                            runCatching {
                                overlayPermission.launch(
                                    Intent(
                                        Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                        Uri.parse("package:${context.packageName}")
                                    )
                                )
                            }.onFailure {
                                awaitingOverlayGrant = false
                                Toast.makeText(
                                    context,
                                    translateText("Could not open the overlay permission screen"),
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                        }
                    },
                    accent = MaterialTheme.colorScheme.tertiary,
                    accentContainer = MaterialTheme.colorScheme.tertiaryContainer,
                    accentOn = MaterialTheme.colorScheme.onTertiaryContainer
                )
                BoxDivider()
                SettingsRow(
                    symbol = "notifications",
                    title = "Notifications",
                    description = if (notificationsEnabled) {
                        "Allowed — the live timer and completion alarm can appear"
                    } else {
                        "Turn on session progress and the alarm notification"
                    },
                    trailing = {
                        GritButton(
                            label = if (notificationsEnabled) "Settings" else "Allow",
                            onClick = {
                                if (notificationsEnabled || Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
                                    openNotificationSettings(context)
                                } else {
                                    notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                                }
                            },
                            symbol = if (notificationsEnabled) "settings" else "notifications",
                            style = GritButtonStyle.TONAL
                        )
                    }
                )
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    BoxDivider()
                    SettingsRow(
                        symbol = "alarm",
                        title = "Exact alarms",
                        description = if (exactAlarmsEnabled) {
                            "Allowed — sessions finish on time even while the phone sleeps"
                        } else {
                            "Allow alarms & reminders so the timer can finish in the background"
                        },
                        trailing = {
                            GritButton(
                                label = if (exactAlarmsEnabled) "Settings" else "Allow",
                                onClick = { openExactAlarmSettings(context) },
                                symbol = if (exactAlarmsEnabled) "settings" else "alarm",
                                style = GritButtonStyle.TONAL
                            )
                        }
                    )
                }
            }
        }

        item(key = "widgets") {
            SettingsSection(title = "Productivity widgets", symbol = "apps", collapsible = true, initiallyExpanded = false, summary = "Home-screen widgets and transparency") {
                WidgetCatalog.specs.forEachIndexed { index, spec ->
                    if (index > 0) BoxDivider()
                    SettingsRow(
                        symbol = spec.symbol,
                        title = spec.title,
                        description = "${spec.description} · ${spec.sizeLabel}",
                        trailing = {
                            GritButton(
                                label = "Add",
                                onClick = {
                                    scope.launch {
                                        val requested = runCatching {
                                            WidgetCatalog.requestPin(context, spec)
                                        }.getOrDefault(false)
                                        if (!requested) {
                                            Toast.makeText(
                                                context,
                                                translateText(
                                                    "This launcher did not open the pin dialog. " +
                                                        "Long-press the home screen and choose Widgets → Panadoro."
                                                ),
                                                Toast.LENGTH_LONG
                                            ).show()
                                        }
                                    }
                                },
                                symbol = "add",
                                style = GritButtonStyle.TONAL
                            )
                        }
                    )
                }
                BoxDivider()
                val transparency = ((1f - settings.widgetOpacity).coerceIn(0f, 1f) * 100f).roundToInt()
                SettingsRow(
                    symbol = "water_drop",
                    title = "Widget transparency",
                    description = "Dial the widget background from solid to see-through; text and actions stay sharp",
                    trailing = {
                        Text(
                            text = "$transparency%",
                            color = MaterialTheme.colorScheme.primary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                )
                Slider(
                    value = transparency.toFloat() / 100f,
                    onValueChange = { StoreRepository.setWidgetOpacity(1f - it) },
                    valueRange = 0f..1f,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 6.dp),
                    colors = SliderDefaults.colors(
                        thumbColor = MaterialTheme.colorScheme.primary,
                        activeTrackColor = MaterialTheme.colorScheme.primary,
                        inactiveTrackColor = Grit.colors.field
                    )
                )
            }
        }

        item(key = "categories") {
            SettingsSection(title = "Categories", symbol = "label", collapsible = true, initiallyExpanded = false, summary = "${store.activeCategories.size} categories") {
                store.activeCategories.forEachIndexed { index, category ->
                    val count = store.activeHabits.count { it.categoryId == category.id }
                    SettingsRow(
                        symbol = category.icon,
                        title = category.name,
                        description = "$count ${if (count == 1) "habit" else "habits"}",
                        onClick = { onEditCategory(category.id) },
                        trailing = {
                            Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                                RoundIconButton(
                                    symbol = "edit",
                                    onClick = { onEditCategory(category.id) },
                                    size = 30.dp,
                                    iconSize = 15.dp,
                                    container = Color.Transparent,
                                    content = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                RoundIconButton(
                                    symbol = "delete",
                                    onClick = { onDeleteCategory(category.id) },
                                    size = 30.dp,
                                    iconSize = 15.dp,
                                    container = Color.Transparent,
                                    content = MaterialTheme.colorScheme.error
                                )
                            }
                        }
                    )
                    if (index != store.activeCategories.lastIndex) {
                        BoxDivider()
                    }
                }
                Spacer(Modifier.height(4.dp))
                GritButton(
                    label = "New category",
                    onClick = onNewCategory,
                    symbol = "add",
                    style = GritButtonStyle.TONAL,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        item(key = "sync") {
            SettingsSection(
                title = if (selfHosted) "Self-hosted server" else "Firebase sync",
                symbol = if (selfHosted) "dns" else "cloud_sync",
                collapsible = true,
                initiallyExpanded = false,
                summary = if (selfHosted) "Server URL, account and live sync" else "Account, sync and display name"
            ) {
                if (selfHosted) {
                    GritField(
                        value = serverUrlInput,
                        onValueChange = {
                            serverUrlInput = it
                            serverStatus = ""
                        },
                        caption = "Server URL",
                        placeholder = "https://panadoro.example.com",
                        symbol = "dns"
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(9.dp)
                    ) {
                        GritButton(
                            label = if (checkingServer) "Checking…" else "Save & test",
                            onClick = { saveAndTestServer() },
                            symbol = "sync",
                            style = GritButtonStyle.TONAL,
                            enabled = !checkingServer
                        )
                        if (serverStatus.isNotBlank()) {
                            Text(
                                text = serverStatus,
                                color = if (serverOk) Grit.colors.success
                                else MaterialTheme.colorScheme.error,
                                fontSize = 10.5.sp,
                                lineHeight = 14.sp,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                    if (serverUrlInput.startsWith("http://", ignoreCase = true)) {
                        Text(
                            text = "Plain HTTP is unencrypted — use HTTPS outside a trusted local network.",
                            color = Grit.colors.subtext,
                            fontSize = 10.sp,
                            lineHeight = 13.sp
                        )
                    }
                    ToggleRow(
                        symbol = "link",
                        label = "Allow self-signed certificates",
                        description = "Trust a private HTTPS certificate on your own server; leave off for public certificates",
                        checked = insecureTls,
                        onCheckedChange = {
                            insecureTls = it
                            Backend.allowInsecureTls = it
                        }
                    )
                    BoxDivider()
                }
                val palette = LocalPanadoro.current
                val syncShape = panadoroShape(16.dp, seed = 70)
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(
                            if (palette != null) {
                                Modifier.panadoroDropShadow(syncShape, offsetY = 2.dp, alpha = 0.24f)
                            } else {
                                Modifier
                            }
                        ),
                    shape = syncShape,
                    color = statusContainer,
                    border = if (palette != null) {
                        BorderStroke(2.4.dp, palette.cream)
                    } else {
                        null
                    }
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 11.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(9.dp)
                    ) {
                        Symbol(statusIcon, size = 22.dp, color = statusColor)
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = statusText,
                                color = statusContent,
                                fontSize = 12.sp,
                                lineHeight = 15.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            if (lastSync.isNotBlank()) {
                                Text(
                                    text = "Last sync $lastSync",
                                    color = statusContent.copy(alpha = 0.68f),
                                    fontSize = 10.sp,
                                    lineHeight = 13.sp
                                )
                            }
                        }
                        if (configured) {
                            GritButton(
                                label = "Sync now",
                                onClick = { scope.launch { FirestoreSync.syncNow(silent = false) } },
                                symbol = "sync",
                                style = GritButtonStyle.TONAL,
                                enabled = syncState.status != SyncStatus.SYNCING
                            )
                        }
                    }
                }

                Spacer(Modifier.height(2.dp))
                if (auth.signedIn) {
                    // The ranks name lives with the account: set it once at
                    // sign-up, edit it here.
                    var rankName by remember(settings.displayName) {
                        mutableStateOf(
                            settings.displayName.ifBlank {
                                LeaderboardService.displayName(settings, auth.email)
                            }
                        )
                    }
                    GritField(
                        value = rankName,
                        onValueChange = { rankName = it.take(32) },
                        caption = "Display name",
                        placeholder = "Shown on the focus ranks",
                        symbol = "person",
                        trailing = {
                            GritButton(
                                label = "Save",
                                onClick = {
                                    StoreRepository.setDisplayName(rankName)
                                    scope.launch {
                                        LeaderboardService.publish()
                                        delay(600)
                                        LeaderboardService.refresh()
                                    }
                                },
                                symbol = "check",
                                style = GritButtonStyle.TONAL
                            )
                        }
                    )
                    Spacer(Modifier.height(6.dp))
                    SettingsRow(
                        symbol = "person",
                        title = auth.email.ifBlank { "Signed in" },
                        description = if (selfHosted) {
                            "Your data is private to this account on your server"
                        } else {
                            "Your data is private to this account"
                        },
                        trailing = {
                            GritButton(
                                label = "Sign out",
                                onClick = { AuthService.signOut() },
                                symbol = "power",
                                style = GritButtonStyle.TONAL
                            )
                        }
                    )
                } else {
                    var signUpName by remember { mutableStateOf("") }
                    GritField(
                        value = signUpName,
                        onValueChange = { signUpName = it.take(32) },
                        caption = "Display name",
                        placeholder = "Shown on the focus ranks",
                        symbol = "person"
                    )
                    GritField(
                        value = emailInput,
                        onValueChange = { emailInput = it },
                        caption = "Email",
                        placeholder = "you@example.com",
                        symbol = "inbox"
                    )
                    GritField(
                        value = passwordInput,
                        onValueChange = { passwordInput = it },
                        caption = "Password",
                        placeholder = "At least 6 characters",
                        symbol = "key",
                        visualTransformation = if (showPassword) VisualTransformation.None
                        else PasswordVisualTransformation(),
                        trailing = {
                            RoundIconButton(
                                symbol = "visibility",
                                onClick = { showPassword = !showPassword },
                                size = 30.dp,
                                iconSize = 16.dp,
                                container = Color.Transparent,
                                content = if (showPassword) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.onSurfaceVariant,
                                filled = showPassword
                            )
                        }
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        GritButton(
                            label = if (auth.busy) "Please wait…" else "Sign in",
                            onClick = {
                                scope.launch {
                                    if (AuthService.signIn(emailInput, passwordInput)) {
                                        passwordInput = ""
                                        FirestoreSync.syncNow(silent = false)
                                        LeaderboardService.publish()
                                    }
                                }
                            },
                            symbol = "arrow_forward",
                            style = GritButtonStyle.FILLED,
                            enabled = !auth.busy,
                            modifier = Modifier.weight(1f)
                        )
                        GritButton(
                            label = "Create account",
                            onClick = {
                                scope.launch {
                                    if (AuthService.createAccount(emailInput, passwordInput)) {
                                        if (signUpName.isNotBlank()) {
                                            StoreRepository.setDisplayName(signUpName.trim().take(32))
                                        }
                                        passwordInput = ""
                                        FirestoreSync.syncNow(silent = false)
                                        LeaderboardService.publish()
                                    }
                                }
                            },
                            symbol = "person",
                            style = GritButtonStyle.TONAL,
                            enabled = !auth.busy,
                            modifier = Modifier.weight(1f)
                        )
                    }

                    if (auth.error.isNotBlank()) {
                        Text(
                            text = auth.error,
                            color = MaterialTheme.colorScheme.error,
                            fontSize = 11.sp,
                            lineHeight = 14.sp
                        )
                    }
                }

                Spacer(Modifier.height(4.dp))
                ToggleRow(
                    symbol = "sync",
                    label = "Live sync",
                    description = if (selfHosted) {
                        "Pushes after each edit and checks your server every ${syncInterval} seconds"
                    } else {
                        "Pushes after each edit and checks for changes every 5 seconds"
                    },
                    checked = settings.autoSync,
                    onCheckedChange = { StoreRepository.setAutoSync(it) }
                )
                if (selfHosted) {
                    BoxDivider()
                    SettingsRow(
                        symbol = "schedule",
                        title = "Background check",
                        description = "How often the app asks your server for new changes",
                        trailing = {
                            Stepper(
                                value = syncInterval,
                                onChange = {
                                    val next = it.coerceIn(5, 300)
                                    syncInterval = next
                                    Backend.syncIntervalSec = next
                                },
                                from = 5,
                                to = 300,
                                step = 5,
                                format = { "${it}s" }
                            )
                        }
                    )
                }
            }
        }

        item(key = "data") {
            SettingsSection(title = "Data", symbol = "database", collapsible = true, initiallyExpanded = false, summary = "Backup, import and reset") {
                SettingsRow(
                    symbol = "download",
                    title = "Backup JSON",
                    description = "Save a complete snapshot of habits, tasks, focus history and settings."
                )
                GritButton(
                    label = "Save backup",
                    onClick = { exportBackup.launch("panadoro-backup.json") },
                    symbol = "download",
                    style = GritButtonStyle.TONAL,
                    modifier = Modifier.fillMaxWidth()
                )
                SettingsRow(
                    symbol = "upload",
                    title = "Import backup",
                    description = "Restore a backup from Downloads; signed-in devices upload it to every client."
                )
                GritButton(
                    label = "Choose backup file",
                    onClick = { importBackup.launch(arrayOf("application/json", "text/plain", "*/*")) },
                    symbol = "upload",
                    style = GritButtonStyle.TONAL,
                    modifier = Modifier.fillMaxWidth()
                )
                SettingsRow(
                    symbol = "delete_forever",
                    title = "Reset Panadoro data",
                    description = if (resetArmed) {
                        "Press again to erase habits, tasks and focus history. This syncs the deletion."
                    } else {
                        "Erase every habit, task and session on every synced device"
                    },
                    danger = resetArmed
                )
                GritButton(
                    label = if (resetArmed) "Erase everything" else "Reset…",
                    onClick = {
                        if (resetArmed) {
                            StoreRepository.resetAllData()
                            resetArmed = false
                        } else {
                            resetArmed = true
                        }
                    },
                    symbol = if (resetArmed) "warning" else "restart_alt",
                    style = if (resetArmed) GritButtonStyle.FILLED else GritButtonStyle.TONAL,
                    danger = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        item(key = "about") {
            GritPanel {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    ShapeBadge(
                        symbol = "local_fire_department",
                        shapeName = "Cookie12Sided",
                        container = MaterialTheme.colorScheme.primary,
                        content = MaterialTheme.colorScheme.onPrimary,
                        size = 52.dp,
                        iconSize = 26.dp,
                        filled = true
                    )
                    Text(
                        text = "Panadoro ${BuildConfig.VERSION_NAME}",
                        modifier = Modifier.weight(1f),
                        color = MaterialTheme.colorScheme.onSurface,
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
                Spacer(Modifier.height(8.dp))
                GritButton(
                    label = "Open project repository",
                    onClick = {
                        context.startActivity(
                            Intent(
                                Intent.ACTION_VIEW,
                                Uri.parse("https://github.com/ADH787/panadoro")
                            )
                        )
                    },
                    symbol = "open_in_new",
                    style = GritButtonStyle.TONAL,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

@Composable
private fun BoxDivider() {
    Spacer(
        Modifier
            .fillMaxWidth()
            .height(1.dp)
            .padding(horizontal = 8.dp)
            .background(Grit.colors.outline.copy(alpha = 0.18f))
    )
}

/**
 * Opens the picker at Downloads first. Downloads is backed by MediaProvider,
 * which reads ordinary files reliably on every ROM we tested; some Waydroid
 * images break the internal-storage provider's typed-asset stream. The user
 * can still browse elsewhere, and StoreRepository has its own fallbacks.
 */
private class OpenBackupDocument : ActivityResultContracts.OpenDocument() {
    override fun createIntent(context: Context, input: Array<String>): Intent {
        return super.createIntent(context, input).apply {
            putExtra(
                DocumentsContract.EXTRA_INITIAL_URI,
                Uri.parse("content://com.android.providers.downloads.documents/root/downloads")
            )
        }
    }
}

/** The same Downloads-first hint when saving a backup. */
private class SaveBackupDocument : ActivityResultContracts.CreateDocument("application/json") {
    override fun createIntent(context: Context, input: String): Intent {
        return super.createIntent(context, input).apply {
            putExtra(
                DocumentsContract.EXTRA_INITIAL_URI,
                Uri.parse("content://com.android.providers.downloads.documents/root/downloads")
            )
        }
    }
}

private fun canScheduleExactAlarms(context: Context): Boolean {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return true
    val manager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
    return runCatching { manager.canScheduleExactAlarms() }.getOrDefault(false)
}

private fun openNotificationSettings(context: Context) {
    runCatching {
        context.startActivity(
            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
        )
    }
}

private fun openExactAlarmSettings(context: Context) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
    runCatching {
        context.startActivity(
            Intent(
                Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                Uri.parse("package:${context.packageName}")
            )
        )
    }
}
