package com.example

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.speech.RecognizerIntent
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.automirrored.outlined.Chat
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.JarvisTab
import com.example.data.VoiceLanguage
import com.example.service.JarvisFloatingOrbService
import com.example.ui.components.SafetyGuardrailDialog
import com.example.ui.screens.ChatHistoryScreen
import com.example.ui.screens.ControlsScreen
import com.example.ui.screens.CoreHudScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.SetupOnboardingScreen
import com.example.ui.theme.CyanContainer
import com.example.ui.theme.CyanPrimary
import com.example.ui.theme.HudTextMuted
import com.example.ui.theme.JarvisTheme
import com.example.ui.theme.ObsidianDeep
import com.example.ui.theme.ObsidianSurface
import com.example.viewmodel.JarvisViewModel

class MainActivity : ComponentActivity() {

    private val viewModel: JarvisViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )

        setContent {
            JarvisTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    JarvisAppRoot(
                        viewModel = viewModel,
                        onWindowBrightnessChange = { normalized ->
                            val lp = window.attributes
                            lp.screenBrightness = normalized
                            window.attributes = lp
                        }
                    )
                }
            }
        }

        handleOrbTriggerIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        viewModel.refreshSystemState()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleOrbTriggerIntent(intent)
    }

    private fun handleOrbTriggerIntent(intent: Intent?) {
        if (intent?.action == JarvisFloatingOrbService.ACTION_TRIGGER_VOICE) {
            viewModel.selectTab(JarvisTab.CORE)
            viewModel.startVoiceFromExternalTrigger()
        }
    }
}

@Composable
private fun JarvisAppRoot(
    viewModel: JarvisViewModel,
    onWindowBrightnessChange: (Float) -> Unit
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    LaunchedEffect(state.windowBrightnessOverride) {
        state.windowBrightnessOverride?.let { onWindowBrightnessChange(it) }
    }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        viewModel.refreshSystemState()
        if (granted && !state.showSetupWizard) {
            viewModel.toggleListening()
        }
    }

    val allRuntimePermissionsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) {
        viewModel.refreshSystemState()
    }

    val notifPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) {
        viewModel.refreshSystemState()
    }

    val systemVoiceDialogLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val spoken = result.data
                ?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
                ?.firstOrNull()
                ?.trim()
                .orEmpty()
            viewModel.onSystemVoiceDialogResult(spoken)
        }
    }

    LaunchedEffect(state.launchSystemVoiceDialog) {
        if (state.launchSystemVoiceDialog) {
            viewModel.consumeSystemVoiceDialogRequest()
            runCatching {
                systemVoiceDialogLauncher.launch(viewModel.buildSystemVoiceIntent())
            }
        }
    }

    val requestAllRuntimePermissions: () -> Unit = {
        val perms = buildList {
            add(Manifest.permission.RECORD_AUDIO)
            add(Manifest.permission.CAMERA)
            add(Manifest.permission.CALL_PHONE)
            add(Manifest.permission.READ_CONTACTS)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                add(Manifest.permission.POST_NOTIFICATIONS)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                add(Manifest.permission.BLUETOOTH_CONNECT)
            }
        }.toTypedArray()
        allRuntimePermissionsLauncher.launch(perms)
    }

    val requestVoiceActivation: () -> Unit = {
        if (state.permissions.hasMicrophone) {
            viewModel.toggleListening()
        } else {
            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    val requestOrbToggle: (Boolean) -> Unit = { enable ->
        if (enable && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !state.permissions.hasNotifications) {
            notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        viewModel.toggleFloatingOrb(enable)
    }

    // Prominent Safety-First Guardrail Confirmation Modal
    state.pendingSafetyAction?.let { pending ->
        SafetyGuardrailDialog(
            pending = pending,
            onConfirm = { viewModel.confirmPendingSafetyAction() },
            onCancel = { viewModel.cancelPendingSafetyAction() }
        )
    }

    if (state.settingsLoaded && state.showSetupWizard) {
        BackHandler(enabled = state.settings.hasCompletedOnboarding) {
            viewModel.completeOnboarding()
        }
        Scaffold(
            containerColor = ObsidianDeep,
            contentWindowInsets = WindowInsets.safeDrawing
        ) { innerPadding ->
            SetupOnboardingScreen(
                state = state,
                onVerifyAndSaveKey = { key, model -> viewModel.verifyAndSaveGeminiKey(key, model) },
                onSaveKeyWithoutVerify = { key, model -> viewModel.saveGeminiKeyDirectly(key, model) },
                onRequestAllRuntimePermissions = requestAllRuntimePermissions,
                onOpenSystemPermission = { section -> viewModel.openSystemPermissionScreen(section) },
                onFinishSetup = { key, model -> viewModel.completeOnboarding(key, model) },
                modifier = Modifier.padding(innerPadding)
            )
        }
        return
    }

    // Back press from secondary tabs returns cleanly to Voice Core HUD
    BackHandler(enabled = state.activeTab != JarvisTab.CORE) {
        viewModel.selectTab(JarvisTab.CORE)
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useNavigationRail = maxWidth >= 600.dp

        if (useNavigationRail) {
            Scaffold(
                containerColor = ObsidianDeep,
                contentWindowInsets = WindowInsets.safeDrawing
            ) { innerPadding ->
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                ) {
                    NavigationRail(
                        containerColor = ObsidianSurface,
                        contentColor = CyanPrimary
                    ) {
                        JarvisTab.entries.forEach { tab ->
                            val selected = state.activeTab == tab
                            NavigationRailItem(
                                selected = selected,
                                onClick = { viewModel.selectTab(tab) },
                                icon = {
                                    Icon(
                                        imageVector = tabIcon(tab, selected),
                                        contentDescription = tab.title
                                    )
                                },
                                label = { Text(tab.title) },
                                colors = NavigationRailItemDefaults.colors(
                                    selectedIconColor = CyanPrimary,
                                    selectedTextColor = CyanPrimary,
                                    indicatorColor = CyanContainer,
                                    unselectedIconColor = HudTextMuted,
                                    unselectedTextColor = HudTextMuted
                                ),
                                modifier = Modifier.testTag("nav_tab_${tab.name.lowercase()}")
                            )
                        }
                    }

                    Box(modifier = Modifier.weight(1f).fillMaxSize()) {
                        JarvisTabContent(
                            viewModel = viewModel,
                            requestVoiceActivation = requestVoiceActivation,
                            requestMicOnly = { micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO) },
                            requestAllRuntimePermissions = requestAllRuntimePermissions,
                            requestOrbToggle = requestOrbToggle
                        )
                    }
                }
            }
        } else {
            Scaffold(
                containerColor = ObsidianDeep,
                contentWindowInsets = WindowInsets.safeDrawing,
                bottomBar = {
                    NavigationBar(
                        containerColor = ObsidianSurface,
                        windowInsets = WindowInsets.navigationBars,
                        tonalElevation = 4.dp
                    ) {
                        JarvisTab.entries.forEach { tab ->
                            val selected = state.activeTab == tab
                            NavigationBarItem(
                                selected = selected,
                                onClick = { viewModel.selectTab(tab) },
                                icon = {
                                    Icon(
                                        imageVector = tabIcon(tab, selected),
                                        contentDescription = tab.title
                                    )
                                },
                                label = {
                                    Text(
                                        text = tab.title,
                                        style = MaterialTheme.typography.labelSmall
                                    )
                                },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = CyanPrimary,
                                    selectedTextColor = CyanPrimary,
                                    indicatorColor = CyanContainer,
                                    unselectedIconColor = HudTextMuted,
                                    unselectedTextColor = HudTextMuted
                                ),
                                modifier = Modifier.testTag("nav_tab_${tab.name.lowercase()}")
                            )
                        }
                    }
                }
            ) { innerPadding ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                ) {
                    JarvisTabContent(
                        viewModel = viewModel,
                        requestVoiceActivation = requestVoiceActivation,
                        requestMicOnly = { micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO) },
                        requestAllRuntimePermissions = requestAllRuntimePermissions,
                        requestOrbToggle = requestOrbToggle
                    )
                }
            }
        }
    }
}

@Composable
private fun JarvisTabContent(
    viewModel: JarvisViewModel,
    requestVoiceActivation: () -> Unit,
    requestMicOnly: () -> Unit,
    requestAllRuntimePermissions: () -> Unit,
    requestOrbToggle: (Boolean) -> Unit
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    when (state.activeTab) {
        JarvisTab.CORE -> CoreHudScreen(
            state = state,
            onVoiceOrbClick = requestVoiceActivation,
            onToggleGeminiLive = {
                if (state.permissions.hasMicrophone) {
                    viewModel.toggleGeminiLive()
                } else {
                    requestMicOnly()
                }
            },
            onSingleCommandMic = {
                if (state.permissions.hasMicrophone) {
                    viewModel.toggleSingleCommandVoice()
                } else {
                    requestMicOnly()
                }
            },
            onSubmitCommand = { viewModel.submitCommand(it) },
            onCycleLanguage = {
                val all = VoiceLanguage.entries
                val next = all[(all.indexOf(state.settings.language) + 1) % all.size]
                viewModel.setLanguage(next)
            },
            onToggleTts = { viewModel.setTtsEnabled(!state.settings.ttsEnabled) },
            onStopSpeaking = { viewModel.stopSpeaking() },
            onToggleTorch = { viewModel.toggleFlashlightDirect() },
            onToggleWakeWord = {
                val next = !state.settings.wakeWordEnabled
                if (next && !state.permissions.hasMicrophone) {
                    requestMicOnly()
                }
                viewModel.setWakeWordEnabled(next)
            },
            onToggleFloatingOrb = { requestOrbToggle(!state.isFloatingOrbRunning) },
            onOpenApiSetup = { viewModel.openSetupWizard() },
            onDismissError = { viewModel.dismissError() }
        )

        JarvisTab.CHAT -> ChatHistoryScreen(
            state = state,
            onSubmitCommand = { viewModel.submitCommand(it) },
            onStartVoice = requestVoiceActivation,
            onSpeakMessage = { viewModel.speakText(it) },
            onClearHistory = { viewModel.clearConversationHistory() }
        )

        JarvisTab.CONTROLS -> ControlsScreen(
            state = state,
            sandboxItems = viewModel.sandboxItems,
            onRefreshTelemetry = { viewModel.refreshSystemState() },
            onToggleTorch = { viewModel.toggleFlashlightDirect() },
            onVolumeChange = { viewModel.setVolumeDirect(it) },
            onBrightnessChange = { viewModel.setBrightnessDirect(it) },
            onToggleNumbers = { viewModel.toggleSandboxNumbers() },
            onSandboxItemTap = { viewModel.triggerSandboxItem(it) },
            onRunCommand = { cmd ->
                viewModel.submitCommand(cmd)
            }
        )

        JarvisTab.SETTINGS -> SettingsScreen(
            state = state,
            onRequestMicPermission = requestMicOnly,
            onRequestAllRuntimePermissions = requestAllRuntimePermissions,
            onOpenSystemPermission = { section -> viewModel.openSystemPermissionScreen(section) },
            onOpenSetupWizard = { viewModel.openSetupWizard() },
            onSelectLanguage = { viewModel.setLanguage(it) },
            onToggleWakeWord = { enabled ->
                if (enabled && !state.permissions.hasMicrophone) {
                    requestMicOnly()
                }
                viewModel.setWakeWordEnabled(enabled)
            },
            onToggleTts = { viewModel.setTtsEnabled(it) },
            onSpeechRateChange = { viewModel.setSpeechRate(it) },
            onSpeechPitchChange = { viewModel.setSpeechPitch(it) },
            onToggleSafetyGuardrails = { viewModel.setSafetyGuardrailsEnabled(it) },
            onToggleFloatingOrb = requestOrbToggle,
            onSaveDesktopBridgeUrl = { viewModel.updateDesktopBridgeUrl(it) },
            onTestDesktopBridge = { viewModel.testDesktopBridge() }
        )
    }
}

private fun tabIcon(tab: JarvisTab, selected: Boolean): ImageVector = when (tab) {
    JarvisTab.CORE -> if (selected) Icons.Filled.GraphicEq else Icons.Outlined.GraphicEq
    JarvisTab.CHAT -> if (selected) Icons.AutoMirrored.Filled.Chat else Icons.AutoMirrored.Outlined.Chat
    JarvisTab.CONTROLS -> if (selected) Icons.Filled.Tune else Icons.Outlined.Tune
    JarvisTab.SETTINGS -> if (selected) Icons.Filled.Settings else Icons.Outlined.Settings
}
