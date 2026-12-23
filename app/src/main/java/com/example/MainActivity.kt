package com.example

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.VaultApplication
import com.example.data.local.VaultFileEntity
import com.example.data.local.VaultMediaType
import com.example.data.local.VaultPreferences
import com.example.data.repository.AuthManager
import com.example.data.repository.VaultRepository
import com.example.security.VaultScope
import com.example.ui.components.BusyOverlay
import com.example.ui.components.CreateFolderDialog
import com.example.ui.screens.AppSettingsScreen
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.BackupScreen
import com.example.ui.screens.BiometricSetupScreen
import com.example.ui.screens.DashboardScreen
import com.example.ui.screens.DocumentManagerScreen
import com.example.ui.screens.FolderManagerScreen
import com.example.ui.screens.OnboardingScreen
import com.example.ui.screens.PhotoGalleryScreen
import com.example.ui.screens.PinSetupScreen
import com.example.ui.screens.PinUnlockScreen
import com.example.ui.screens.RestoreScreen
import com.example.ui.screens.SecureFileViewerScreen
import com.example.ui.screens.SecureVideoPlayerScreen
import com.example.ui.screens.SecuritySettingsScreen
import com.example.ui.screens.SplashScreen
import com.example.ui.screens.UserProfileScreen
import com.example.ui.screens.VideoGalleryScreen
import com.example.ui.theme.VaultBgPrimary
import com.example.ui.theme.VaultBgSecondary
import com.example.ui.theme.VaultXTheme
import com.example.ui.viewmodel.AppLockViewModel
import com.example.ui.viewmodel.LockGateState
import com.example.ui.viewmodel.VaultViewModel
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import kotlinx.coroutines.launch

private enum class VaultTab(
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
) {
    HOME("Home", Icons.Filled.Home, Icons.Outlined.Home),
    PHOTOS("Photos", Icons.Filled.PhotoLibrary, Icons.Outlined.PhotoLibrary),
    VIDEOS("Videos", Icons.Filled.VideoLibrary, Icons.Outlined.VideoLibrary),
    FILES("Files", Icons.Filled.Description, Icons.Outlined.Description),
    SETTINGS("Settings", Icons.Filled.Settings, Icons.Outlined.Settings)
}

private sealed interface VaultRoute {
    data object Tabs : VaultRoute
    data object Folders : VaultRoute
    data object Backup : VaultRoute
    data object Restore : VaultRoute
    data object Security : VaultRoute
    data object Profile : VaultRoute
    data object ChangePin : VaultRoute
    data object DecoyPinSetup : VaultRoute
    data class ViewFile(val file: VaultFileEntity) : VaultRoute
    data class PlayVideo(val video: VaultFileEntity) : VaultRoute
}

class MainActivity : FragmentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val app = application as VaultApplication
            val prefs = app.preferences
            val vaultRepo = app.vaultRepository

            val lockViewModel: AppLockViewModel = viewModel(
                factory = viewModelFactory {
                    initializer {
                        AppLockViewModel(
                            preferences = prefs,
                            onLockClearCaches = { vaultRepo.clearMemoryCaches() }
                        )
                    }
                }
            )

            val prefsState by lockViewModel.prefs.collectAsStateWithLifecycle()

            // Dynamically toggle Android FLAG_SECURE screenshot / screen-recording protection
            LaunchedEffect(prefsState.flagSecureEnabled) {
                if (prefsState.flagSecureEnabled) {
                    window.setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE)
                } else {
                    window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
                }
            }

            // Lifecycle observer for automatic background lock timeouts (ON_STOP avoids locking on dialogs/BiometricPrompt)
            val lifecycleOwner = LocalLifecycleOwner.current
            DisposableEffect(lifecycleOwner) {
                val observer = LifecycleEventObserver { _, event ->
                    when (event) {
                        Lifecycle.Event.ON_STOP -> lockViewModel.onAppBackgrounded()
                        Lifecycle.Event.ON_RESUME -> lockViewModel.onAppResumed()
                        else -> {}
                    }
                }
                lifecycleOwner.lifecycle.addObserver(observer)
                onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
            }

            VaultXTheme(accentPreset = prefsState.accentPreset) {
                VaultXRoot(
                    lockViewModel = lockViewModel,
                    vaultRepository = vaultRepo,
                    preferences = prefs
                )
            }
        }
    }
}

private fun safeFirebaseAuth(): FirebaseAuth? = runCatching { Firebase.auth }.getOrNull()

@Composable
private fun VaultXRoot(
    lockViewModel: AppLockViewModel,
    vaultRepository: VaultRepository,
    preferences: VaultPreferences
) {
    val authInstance = remember { safeFirebaseAuth() }
    var currentUser by remember { mutableStateOf(authInstance?.currentUser) }
    DisposableEffect(authInstance) {
        if (authInstance == null) {
            onDispose { }
        } else {
            val listener = FirebaseAuth.AuthStateListener { auth -> currentUser = auth.currentUser }
            authInstance.addAuthStateListener(listener)
            onDispose { authInstance.removeAuthStateListener(listener) }
        }
    }

    val prefsState by lockViewModel.prefs.collectAsStateWithLifecycle()
    val splashDone by lockViewModel.splashFinished.collectAsStateWithLifecycle()
    val isUnlocked by lockViewModel.isUnlocked.collectAsStateWithLifecycle()
    val activeScope by lockViewModel.activeScope.collectAsStateWithLifecycle()
    val pinFeedback by lockViewModel.pinFeedback.collectAsStateWithLifecycle()
    val lockoutMs by lockViewModel.lockoutRemainingMs.collectAsStateWithLifecycle()

    val gate = remember(currentUser, prefsState, splashDone, isUnlocked, activeScope) {
        lockViewModel.resolveGate(currentUser != null, prefsState, splashDone)
    }

    when (gate) {
        LockGateState.Splash -> SplashScreen()
        LockGateState.Onboarding -> OnboardingScreen(onFinish = { lockViewModel.completeOnboarding() })
        LockGateState.NeedsAuth -> AuthScreen(
            rememberSession = prefsState.rememberSession,
            onRememberSessionChange = { lockViewModel.setRememberSession(it) },
            onAuthSuccess = { currentUser = safeFirebaseAuth()?.currentUser }
        )
        LockGateState.NeedsPinSetup -> PinSetupScreen(
            title = "Create Vault PIN",
            subtitle = "Choose a 4-digit, 6-digit, or custom PIN to lock VaultX",
            onPinConfirmed = { pin -> lockViewModel.setupMainPin(pin) }
        )
        LockGateState.NeedsBiometricSetup -> BiometricSetupScreen(
            onEnable = { lockViewModel.finishBiometricSetup(true) },
            onSkip = { lockViewModel.skipBiometricSetup() }
        )
        LockGateState.Locked -> PinUnlockScreen(
            expectedPinLength = prefsState.pinLength,
            biometricEnabled = prefsState.biometricEnabled,
            feedback = pinFeedback,
            lockoutRemainingMs = lockoutMs,
            onSubmitPin = { lockViewModel.verifyUnlockPin(it) },
            onBiometricUnlocked = { lockViewModel.unlockWithBiometric() },
            onClearFeedback = { lockViewModel.clearPinFeedback() }
        )
        is LockGateState.Unlocked -> {
            val user = currentUser ?: return
            key("${user.uid}_${gate.scope.name}") {
                val vaultViewModel: VaultViewModel = viewModel(
                    key = "${user.uid}_${gate.scope.name}",
                    factory = viewModelFactory {
                        initializer {
                            checkNotNull(this[APPLICATION_KEY]) { "APPLICATION_KEY missing" }
                            VaultViewModel(
                                repository = vaultRepository,
                                preferences = preferences,
                                userId = user.uid,
                                vaultScope = gate.scope,
                                displayName = user.displayName ?: "Vault Owner",
                                userEmail = user.email ?: "",
                                isEmailVerified = user.isEmailVerified
                            )
                        }
                    }
                )
                AuthenticatedVaultHost(
                    vaultViewModel = vaultViewModel,
                    lockViewModel = lockViewModel,
                    scope = gate.scope
                )
            }
        }
    }
}

@Composable
private fun AuthenticatedVaultHost(
    vaultViewModel: VaultViewModel,
    lockViewModel: AppLockViewModel,
    scope: VaultScope
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val credentialManager = remember { runCatching { CredentialManager.create(context) }.getOrNull() }
    val snackbarHostState = remember { SnackbarHostState() }

    val prefsState by lockViewModel.prefs.collectAsStateWithLifecycle()
    val allFiles by vaultViewModel.allFiles.collectAsStateWithLifecycle()
    val folders by vaultViewModel.folders.collectAsStateWithLifecycle()
    val stats by vaultViewModel.dashboardStats.collectAsStateWithLifecycle()
    val cloudBackups by vaultViewModel.cloudBackups.collectAsStateWithLifecycle()
    val busyMsg by vaultViewModel.busyMessage.collectAsStateWithLifecycle()
    val busyProgress by vaultViewModel.busyProgress.collectAsStateWithLifecycle()
    val statusMsg by vaultViewModel.statusMessage.collectAsStateWithLifecycle()
    val errorMsg by vaultViewModel.errorMessage.collectAsStateWithLifecycle()
    val isHardwareBacked by vaultViewModel.isHardwareBackedKeystore.collectAsStateWithLifecycle()

    var currentTab by remember { mutableStateOf(VaultTab.HOME) }
    var route by remember { mutableStateOf<VaultRoute>(VaultRoute.Tabs) }
    var showQuickFolderDialog by remember { mutableStateOf(false) }

    // Android Photo Picker (Zero storage permissions!)
    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(maxItems = 25)
    ) { uris ->
        if (uris.isNotEmpty()) vaultViewModel.importMedia(uris, VaultMediaType.PHOTO)
    }

    val videoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(maxItems = 10)
    ) { uris ->
        if (uris.isNotEmpty()) vaultViewModel.importMedia(uris, VaultMediaType.VIDEO)
    }

    // Storage Access Framework document picker
    val documentPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) vaultViewModel.importMedia(uris, VaultMediaType.DOCUMENT)
    }

    LaunchedEffect(statusMsg, errorMsg) {
        val text = errorMsg ?: statusMsg
        if (text != null) {
            snackbarHostState.showSnackbar(text)
            vaultViewModel.consumeMessages()
        }
    }

    val performSignOut: () -> Unit = {
        lockViewModel.lockNow()
        AuthManager.signOut(credentialManager, coroutineScope) {}
    }

    val launchPhotos = {
        lockViewModel.suppressAutoLockForExternalFlow()
        photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
    }
    val launchVideos = {
        lockViewModel.suppressAutoLockForExternalFlow()
        videoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly))
    }
    val launchDocs = {
        lockViewModel.suppressAutoLockForExternalFlow()
        documentPicker.launch(arrayOf("*/*"))
    }

    val photos = remember(allFiles) { allFiles.filter { it.mediaType == VaultMediaType.PHOTO.name } }
    val videos = remember(allFiles) { allFiles.filter { it.mediaType == VaultMediaType.VIDEO.name } }
    val documents = remember(allFiles) { allFiles.filter { it.mediaType == VaultMediaType.DOCUMENT.name } }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(VaultBgPrimary)
    ) {
        when (val activeRoute = route) {
            is VaultRoute.ViewFile -> Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
                SecureFileViewerScreen(
                    file = activeRoute.file,
                    folders = folders,
                    decryptBytes = { vaultViewModel.decryptBytes(it) },
                    verifyPinOnce = { lockViewModel.verifyPinOnce(it) },
                    onExportToUri = { file, uri -> vaultViewModel.exportFile(file, uri) },
                    onRename = { file, newName ->
                        vaultViewModel.renameFile(file, newName)
                        route = VaultRoute.ViewFile(file.copy(name = newName))
                    },
                    onMove = { file, fid -> vaultViewModel.moveFile(file, fid) },
                    onDelete = { file -> vaultViewModel.deleteFiles(listOf(file)) },
                    onBack = { route = VaultRoute.Tabs }
                )
            }

            is VaultRoute.PlayVideo -> Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
                SecureVideoPlayerScreen(
                    video = activeRoute.video,
                    openVideoSource = { vaultViewModel.openVideoSource(it) },
                    onBack = { route = VaultRoute.Tabs }
                )
            }

            VaultRoute.ChangePin -> PinSetupScreen(
                title = "Change Vault PIN",
                subtitle = "Choose your new primary vault unlock PIN",
                allowBack = true,
                onBack = { route = VaultRoute.Security },
                onPinConfirmed = { newPin ->
                    lockViewModel.changeMainPin(newPin) {
                        vaultViewModel.showStatus("Vault PIN updated successfully.")
                        route = VaultRoute.Security
                    }
                }
            )

            VaultRoute.DecoyPinSetup -> PinSetupScreen(
                title = "Set Decoy Vault PIN",
                subtitle = "Must be different from your primary PIN",
                isDecoySetup = true,
                allowBack = true,
                onBack = { route = VaultRoute.Security },
                onPinConfirmed = { decoyPin ->
                    lockViewModel.setupDecoyPin(decoyPin) { res ->
                        res.onSuccess {
                            vaultViewModel.showStatus("Decoy PIN enabled. Enter it at unlock to open the isolated decoy vault.")
                            route = VaultRoute.Security
                        }.onFailure {
                            vaultViewModel.showError(it.localizedMessage ?: "Invalid Decoy PIN.")
                        }
                    }
                }
            )

            else -> BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val useRail = maxWidth >= 700.dp
                Scaffold(
                    containerColor = VaultBgPrimary,
                    contentWindowInsets = WindowInsets.safeDrawing,
                    snackbarHost = { SnackbarHost(snackbarHostState) },
                    bottomBar = {
                        if (!useRail && activeRoute == VaultRoute.Tabs) {
                            NavigationBar(
                                containerColor = VaultBgSecondary,
                                windowInsets = WindowInsets.navigationBars
                            ) {
                                VaultTab.entries.forEach { tab ->
                                    val selected = currentTab == tab
                                    NavigationBarItem(
                                        selected = selected,
                                        onClick = { currentTab = tab },
                                        icon = {
                                            Icon(
                                                if (selected) tab.selectedIcon else tab.unselectedIcon,
                                                contentDescription = tab.label
                                            )
                                        },
                                        label = { Text(tab.label, style = MaterialTheme.typography.labelSmall) },
                                        colors = NavigationBarItemDefaults.colors(
                                            selectedIconColor = Color.White,
                                            selectedTextColor = MaterialTheme.colorScheme.primary,
                                            indicatorColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)
                                        )
                                    )
                                }
                            }
                        }
                    }
                ) { innerPadding ->
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding)
                    ) {
                        if (useRail && activeRoute == VaultRoute.Tabs) {
                            NavigationRail(
                                containerColor = VaultBgSecondary,
                                modifier = Modifier.fillMaxHeight()
                            ) {
                                VaultTab.entries.forEach { tab ->
                                    val selected = currentTab == tab
                                    NavigationRailItem(
                                        selected = selected,
                                        onClick = { currentTab = tab },
                                        icon = {
                                            Icon(
                                                if (selected) tab.selectedIcon else tab.unselectedIcon,
                                                contentDescription = tab.label
                                            )
                                        },
                                        label = { Text(tab.label) }
                                    )
                                }
                            }
                        }

                        Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                            when (activeRoute) {
                                VaultRoute.Folders -> FolderManagerScreen(
                                    folders = folders,
                                    allFiles = allFiles,
                                    onBack = { route = VaultRoute.Tabs },
                                    onCreateFolder = { n, c, h -> vaultViewModel.createFolder(n, c, h) },
                                    onRenameFolder = { f, n -> vaultViewModel.renameFolder(f, n) },
                                    onDeleteFolder = { f -> vaultViewModel.deleteFolder(f) }
                                )

                                VaultRoute.Backup -> BackupScreen(
                                    isDecoyMode = scope == VaultScope.DECOY,
                                    files = allFiles,
                                    cloudBackups = cloudBackups,
                                    onBack = { route = VaultRoute.Tabs },
                                    onCreateBackup = { lbl, list -> vaultViewModel.createBackup(lbl, list) },
                                    onDeleteBackup = { id -> vaultViewModel.deleteBackup(id) },
                                    onOpenRestore = { route = VaultRoute.Restore }
                                )

                                VaultRoute.Restore -> RestoreScreen(
                                    cloudBackups = cloudBackups,
                                    onBack = { route = VaultRoute.Backup },
                                    onRestoreFiles = { ids -> vaultViewModel.restoreBackup(ids) },
                                    onRestoreMasterKey = { pass -> vaultViewModel.restoreMasterKey(pass) }
                                )

                                VaultRoute.Security -> SecuritySettingsScreen(
                                    prefs = prefsState,
                                    isHardwareBacked = isHardwareBacked,
                                    onBack = { route = VaultRoute.Tabs },
                                    onToggleBiometric = { lockViewModel.setBiometricEnabled(it) },
                                    onChangeAutoLock = { lockViewModel.setAutoLock(it) },
                                    onToggleFlagSecure = { lockViewModel.setFlagSecure(it) },
                                    onOpenChangePin = { route = VaultRoute.ChangePin },
                                    onOpenDecoyPinSetup = { route = VaultRoute.DecoyPinSetup },
                                    onDisableDecoy = { lockViewModel.disableDecoyPin() },
                                    verifyPinOnce = { lockViewModel.verifyPinOnce(it) },
                                    onGenerateRecoveryKey = { vaultViewModel.generateAndUploadRecoveryKey() }
                                )

                                VaultRoute.Profile -> UserProfileScreen(
                                    displayName = vaultViewModel.displayName,
                                    email = vaultViewModel.userEmail,
                                    userId = vaultViewModel.userId,
                                    emailVerified = vaultViewModel.isEmailVerified,
                                    stats = stats,
                                    verifyPinOnce = { lockViewModel.verifyPinOnce(it) },
                                    onBack = { route = VaultRoute.Tabs },
                                    onSignOut = performSignOut,
                                    onDeleteAccountConfirmed = {
                                        coroutineScope.launch {
                                            vaultViewModel.wipeAllAccountData()
                                            AuthManager.deleteCurrentAccount()
                                                .onSuccess {
                                                    lockViewModel.resetAllPreferences()
                                                }
                                                .onFailure {
                                                    vaultViewModel.showError(it.localizedMessage ?: "Account deletion requires recent sign-in.")
                                                }
                                        }
                                    }
                                )

                                else -> when (currentTab) {
                                    VaultTab.HOME -> DashboardScreen(
                                        displayName = vaultViewModel.displayName,
                                        isDecoyMode = scope == VaultScope.DECOY,
                                        isHardwareBacked = isHardwareBacked,
                                        stats = stats,
                                        recentFiles = allFiles,
                                        lastSyncMs = prefsState.lastSyncEpochMs,
                                        loadThumbnail = { vaultViewModel.loadThumbnail(it) },
                                        onAddPhotos = launchPhotos,
                                        onAddVideos = launchVideos,
                                        onAddDocuments = launchDocs,
                                        onCreateFolder = { showQuickFolderDialog = true },
                                        onOpenBackup = { route = VaultRoute.Backup },
                                        onOpenFolders = { route = VaultRoute.Folders },
                                        onOpenProfile = { route = VaultRoute.Profile },
                                        onOpenFile = { file ->
                                            route = if (file.mediaType == VaultMediaType.VIDEO.name) {
                                                VaultRoute.PlayVideo(file)
                                            } else VaultRoute.ViewFile(file)
                                        },
                                        onSyncNow = { vaultViewModel.syncNow() },
                                        onLockNow = { lockViewModel.lockNow() }
                                    )

                                    VaultTab.PHOTOS -> PhotoGalleryScreen(
                                        photos = photos,
                                        folders = folders,
                                        loadThumbnail = { vaultViewModel.loadThumbnail(it) },
                                        onImportPhotos = launchPhotos,
                                        onOpenPhoto = { route = VaultRoute.ViewFile(it) },
                                        onMoveSelected = { items, fid -> vaultViewModel.moveFiles(items, fid) },
                                        onDeleteSelected = { items -> vaultViewModel.deleteFiles(items) }
                                    )

                                    VaultTab.VIDEOS -> VideoGalleryScreen(
                                        videos = videos,
                                        folders = folders,
                                        loadThumbnail = { vaultViewModel.loadThumbnail(it) },
                                        onImportVideos = launchVideos,
                                        onPlayVideo = { route = VaultRoute.PlayVideo(it) },
                                        onRenameVideo = { v, name -> vaultViewModel.renameFile(v, name) },
                                        onMoveVideo = { v, fid -> vaultViewModel.moveFile(v, fid) },
                                        onDeleteVideo = { v -> vaultViewModel.deleteFiles(listOf(v)) }
                                    )

                                    VaultTab.FILES -> DocumentManagerScreen(
                                        documents = documents,
                                        folders = folders,
                                        onImportDocuments = launchDocs,
                                        onOpenFolders = { route = VaultRoute.Folders },
                                        onOpenDocument = { route = VaultRoute.ViewFile(it) },
                                        onMoveSelected = { items, fid -> vaultViewModel.moveFiles(items, fid) },
                                        onDeleteSelected = { items -> vaultViewModel.deleteFiles(items) }
                                    )

                                    VaultTab.SETTINGS -> AppSettingsScreen(
                                        prefs = prefsState,
                                        stats = stats,
                                        isDecoyMode = scope == VaultScope.DECOY,
                                        onOpenProfile = { route = VaultRoute.Profile },
                                        onOpenSecurity = { route = VaultRoute.Security },
                                        onOpenBackup = { route = VaultRoute.Backup },
                                        onOpenRestore = { route = VaultRoute.Restore },
                                        onOpenFolders = { route = VaultRoute.Folders },
                                        onSelectAccent = { lockViewModel.setAccentPreset(it) },
                                        onLockNow = { lockViewModel.lockNow() },
                                        onSignOut = performSignOut
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        busyMsg?.let { message ->
            BusyOverlay(message = message, progress = busyProgress)
        }
    }

    if (showQuickFolderDialog) {
        CreateFolderDialog(
            onCreate = { name, cat, hex ->
                vaultViewModel.createFolder(name, cat, hex)
                showQuickFolderDialog = false
            },
            onDismiss = { showQuickFolderDialog = false }
        )
    }
}
