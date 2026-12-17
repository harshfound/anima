package com.anima.app.feature.extensions

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.anima.app.R
import com.anima.app.core.designsystem.components.MonochromePill
import com.anima.app.core.designsystem.components.PillTone
import com.anima.app.core.designsystem.theme.AnimaColors
import com.anima.app.core.designsystem.theme.animaPressScale
import com.anima.app.core.model.ManifestAddon
import org.koin.androidx.compose.koinViewModel

private enum class ExtensionsTab { INSTALLED, REPOSITORIES, CORE }

@Composable
fun ExtensionsRoute(
    pendingRepoUrl: String? = null,
    onBack: () -> Unit,
    viewModel: ExtensionsViewModel = koinViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(pendingRepoUrl) { viewModel.handlePendingRepoFromNav(pendingRepoUrl) }
    LaunchedEffect(viewModel) {
        viewModel.effects.collect { effect ->
            when (effect) {
                is ExtensionsEffect.ShowMessage -> snackbarHostState.showSnackbar(effect.message)
            }
        }
    }

    ExtensionsScreen(
        state = state,
        snackbarHostState = snackbarHostState,
        initialTabRepositories = !pendingRepoUrl.isNullOrBlank(),
        onBack = onBack,
        onRefreshAll = viewModel::refreshAll,
        onOpenAddRepo = { viewModel.openAddRepoSheet() },
        onDismissAddRepo = viewModel::dismissAddRepoSheet,
        onRepoUrlInputChange = viewModel::updateRepoUrlInput,
        onSubmitAddRepo = viewModel::submitAddRepository,
        onRefreshRepo = viewModel::refreshRepository,
        onRemoveRepo = viewModel::removeRepository,
        onInstallAddon = viewModel::installAddon,
        onUpdateAddon = viewModel::updateAddon,
        onToggleAddonEnabled = viewModel::toggleAddonEnabled,
        onRequestUninstall = viewModel::requestUninstall,
        onConfirmUninstall = viewModel::confirmUninstall,
        onDismissUninstall = viewModel::dismissUninstall,
        onOpenAddonSettings = viewModel::openAddonSettings,
        onUpdateSettingDraft = viewModel::updateSettingDraft,
        onSaveAddonSettings = viewModel::saveAddonSettings,
        onDismissAddonSettings = viewModel::dismissAddonSettings,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExtensionsScreen(
    state: ExtensionsUiState,
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() },
    initialTabRepositories: Boolean = false,
    onBack: () -> Unit,
    onRefreshAll: () -> Unit,
    onOpenAddRepo: () -> Unit,
    onDismissAddRepo: () -> Unit,
    onRepoUrlInputChange: (String) -> Unit,
    onSubmitAddRepo: () -> Unit,
    onRefreshRepo: (String) -> Unit,
    onRemoveRepo: (String) -> Unit,
    onInstallAddon: (String, ManifestAddon) -> Unit,
    onUpdateAddon: (InstalledExtensionUi) -> Unit,
    onToggleAddonEnabled: (String, Boolean) -> Unit,
    onRequestUninstall: (InstalledExtensionUi) -> Unit,
    onConfirmUninstall: () -> Unit,
    onDismissUninstall: () -> Unit,
    onOpenAddonSettings: (String, String) -> Unit,
    onUpdateSettingDraft: (String, String) -> Unit,
    onSaveAddonSettings: () -> Unit,
    onDismissAddonSettings: () -> Unit,
) {
    var activeTab by rememberSaveable {
        mutableStateOf(if (initialTabRepositories) ExtensionsTab.REPOSITORIES else ExtensionsTab.INSTALLED)
    }

    Box(modifier = Modifier.fillMaxSize().background(AnimaColors.Background)) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.statusBars)
                .navigationBarsPadding(),
        ) {
            ExtensionsTopBar(
                isRefreshingAll = state.isRefreshingAll,
                onBack = onBack,
                onRefreshAll = onRefreshAll,
                onOpenAddRepo = onOpenAddRepo,
            )

            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                MonochromePill(
                    text = "Installed (${state.installedExternal.size})",
                    tone = if (activeTab == ExtensionsTab.INSTALLED) PillTone.Selected else PillTone.Neutral,
                    onClick = { activeTab = ExtensionsTab.INSTALLED },
                )
                MonochromePill(
                    text = "Repos (${state.repositories.size})",
                    tone = if (activeTab == ExtensionsTab.REPOSITORIES) PillTone.Selected else PillTone.Neutral,
                    onClick = { activeTab = ExtensionsTab.REPOSITORIES },
                )
                MonochromePill(
                    text = "Core (${state.coreAddons.size})",
                    tone = if (activeTab == ExtensionsTab.CORE) PillTone.Selected else PillTone.Neutral,
                    onClick = { activeTab = ExtensionsTab.CORE },
                )
            }

            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                when (activeTab) {
                    ExtensionsTab.INSTALLED -> {
                        if (state.installedExternal.isEmpty()) {
                            item(key = "installed_empty") {
                                ExtensionsEmptyStateCard(
                                    title = "No External Stream Add-ons Installed",
                                    subtitle = "Add an external repository manifest (`https://...`) to install stream add-ons.",
                                    actionLabel = if (state.repositories.isEmpty()) "+ Add Repository" else "Browse Repositories",
                                    onAction = {
                                        if (state.repositories.isEmpty()) onOpenAddRepo() else activeTab = ExtensionsTab.REPOSITORIES
                                    },
                                )
                            }
                        } else {
                            items(state.installedExternal, key = { "ext_${it.id}" }) { item ->
                                InstalledExtensionCard(
                                    item = item,
                                    onToggleEnabled = { onToggleAddonEnabled(item.id, it) },
                                    onUpdateClick = { onUpdateAddon(item) },
                                    onOpenSettings = { onOpenAddonSettings(item.id, item.name) },
                                    onUninstallClick = { onRequestUninstall(item) },
                                )
                            }
                        }
                    }

                    ExtensionsTab.REPOSITORIES -> {
                        if (state.repositories.isEmpty()) {
                            item(key = "repos_empty") {
                                ExtensionsEmptyStateCard(
                                    title = "No External Repositories Added",
                                    subtitle = "Add a community repository URL or open an `anima://add-repo?url=...` link.",
                                    actionLabel = "+ Add Repository",
                                    onAction = onOpenAddRepo,
                                )
                            }
                        } else {
                            state.repositories.forEach { repo ->
                                item(key = "repo_hdr_${repo.url}") {
                                    RepositoryHeaderCard(
                                        repo = repo,
                                        onRefresh = { onRefreshRepo(repo.url) },
                                        onRemove = { onRemoveRepo(repo.url) },
                                    )
                                }
                                items(repo.addons, key = { "repo_${repo.url}_${it.addon.id}" }) { addonItem ->
                                    AvailableRepoAddonRow(
                                        item = addonItem,
                                        onInstall = { onInstallAddon(repo.url, addonItem.addon) },
                                    )
                                }
                            }
                        }
                    }

                    ExtensionsTab.CORE -> {
                        items(state.coreAddons, key = { "core_${it.id}" }) { coreItem ->
                            CoreExtensionCard(
                                item = coreItem,
                                onToggleEnabled = { onToggleAddonEnabled(coreItem.id, it) },
                                onOpenSettings = { onOpenAddonSettings(coreItem.id, coreItem.name) },
                            )
                        }
                    }
                }
            }
        }

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 12.dp),
        )
    }

    if (state.isAddRepoSheetOpen) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = onDismissAddRepo,
            sheetState = sheetState,
            containerColor = AnimaColors.SurfaceLow,
            contentColor = AnimaColors.TextPrimary,
        ) {
            AddRepositorySheetContent(
                urlInput = state.addRepoUrlInput,
                errorMessage = state.addRepoError,
                isSubmitting = state.isAddingRepo,
                onUrlChange = onRepoUrlInputChange,
                onSubmit = onSubmitAddRepo,
                onDismiss = onDismissAddRepo,
            )
        }
    }

    state.pendingUninstallAddon?.let { pending ->
        UninstallAddonDialog(addon = pending, onConfirm = onConfirmUninstall, onDismiss = onDismissUninstall)
    }

    state.activeSettingsSheet?.let { activeSheet ->
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = onDismissAddonSettings,
            sheetState = sheetState,
            containerColor = AnimaColors.SurfaceLow,
            contentColor = AnimaColors.TextPrimary,
        ) {
            ExtensionSettingsSheetContent(
                sheet = activeSheet,
                onValueChange = onUpdateSettingDraft,
                onSave = onSaveAddonSettings,
                onDismiss = onDismissAddonSettings,
            )
        }
    }
}

@Composable
private fun ExtensionsTopBar(
    isRefreshingAll: Boolean,
    onBack: () -> Unit,
    onRefreshAll: () -> Unit,
    onOpenAddRepo: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            modifier = Modifier
                .size(48.dp)
                .clip(CircleShape)
                .background(AnimaColors.SurfaceLow)
                .border(1.dp, AnimaColors.HairlineBorderStrong, CircleShape)
                .animaPressScale(onClick = onBack),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_chevron_left),
                contentDescription = "Back",
                tint = AnimaColors.TextPrimary,
                modifier = Modifier.size(18.dp),
            )
        }

        Text("Extensions", style = MaterialTheme.typography.headlineSmall, color = AnimaColors.TextPrimary, modifier = Modifier.weight(1f))

        if (isRefreshingAll) {
            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = AnimaColors.PrimaryAccent)
        } else {
            IconButton(onClick = onRefreshAll, modifier = Modifier.size(48.dp)) {
                Icon(
                    painter = painterResource(R.drawable.ic_refresh),
                    contentDescription = "Sync repositories",
                    tint = AnimaColors.TextSecondary,
                    modifier = Modifier.size(18.dp),
                )
            }
        }

        MonochromePill(text = "+ Add Repo", tone = PillTone.Selected, onClick = onOpenAddRepo)
    }
}
