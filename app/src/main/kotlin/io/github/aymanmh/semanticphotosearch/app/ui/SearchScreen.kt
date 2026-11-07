/*
 * Hanin
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.app.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DateRangePicker
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberDateRangePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import coil3.compose.AsyncImage
import io.github.aymanmh.semanticphotosearch.R
import io.github.aymanmh.semanticphotosearch.app.help.HELP_SEARCHING_WELL_ID
import io.github.aymanmh.semanticphotosearch.app.model.DownloadAction
import io.github.aymanmh.semanticphotosearch.app.permissions.PhotoPermissionState
import io.github.aymanmh.semanticphotosearch.app.permissions.rememberBatteryExemptionRequester
import io.github.aymanmh.semanticphotosearch.app.permissions.rememberPhotoPermissionLauncher
import io.github.aymanmh.semanticphotosearch.app.search.DatePreset
import io.github.aymanmh.semanticphotosearch.app.search.ResultItem
import io.github.aymanmh.semanticphotosearch.app.search.SearchError
import io.github.aymanmh.semanticphotosearch.app.search.SearchReducer
import io.github.aymanmh.semanticphotosearch.app.search.SearchUiEffect
import io.github.aymanmh.semanticphotosearch.app.search.SearchUiState
import io.github.aymanmh.semanticphotosearch.app.search.SearchViewModel
import io.github.aymanmh.semanticphotosearch.app.search.matchScoreLabel
import io.github.aymanmh.semanticphotosearch.app.search.resultFindSimilar
import io.github.aymanmh.semanticphotosearch.app.viewer.formatMediaTime
import io.github.aymanmh.semanticphotosearch.data.model.ModelImportResult
import io.github.aymanmh.semanticphotosearch.data.model.ModelLoadState
import io.github.aymanmh.semanticphotosearch.domain.MediaId
import io.github.aymanmh.semanticphotosearch.domain.MediaKind
import io.github.aymanmh.semanticphotosearch.domain.ModelStatus
import io.github.aymanmh.semanticphotosearch.domain.PhotoAccess
import io.github.aymanmh.semanticphotosearch.domain.PhotoAccessSurfaces
import io.github.aymanmh.semanticphotosearch.domain.photoAccessSurfaces
import kotlinx.coroutines.flow.collect

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun SearchScreen(
    viewModel: SearchViewModel,
    onOpenSettings: () -> Unit,
    onOpenSkippedPhotos: () -> Unit,
    onOpenViewer: (Long, MediaId) -> Unit,
    onOpenHelp: (String?) -> Unit,
) {
    val state by viewModel.state.collectAsState()
    val context = LocalContext.current
    val latestOnOpenViewer by rememberUpdatedState(onOpenViewer)
    // Slice 13: a photo and a video tile both open the Viewer. "Open with" stays an explicit
    // action (multi-select and the Viewer), through the shared external-open helper.
    LaunchedEffect(viewModel) {
        viewModel.uiEffects.collect { effect ->
            when (effect) {
                is SearchUiEffect.NavigateToViewer -> {
                    latestOnOpenViewer(effect.snapshotToken, effect.id)
                }
            }
        }
    }
    val requestPhotoAccess = rememberPhotoPermissionLauncher { viewModel.onPhotoPermissionResult() }
    val requestBatteryExemption = rememberBatteryExemptionRequester { viewModel.onBatteryExemptionResult() }
    val importModel =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) viewModel.importModel(uri)
        }
    val permissionState =
        rememberPhotoPermissionState(
            access = state.access,
            askedBefore = state.askedPhotoPermission,
            selectedPhotoCount = state.selectedPhotoCount,
        )
    val permanentlyDenied = permissionState == PhotoPermissionState.DENIED_PERMANENT
    var allowAllOpen by remember { mutableStateOf(false) }
    // PARTIAL can only reach full access from the app's system settings; re-requesting the
    // permission would show the selection screen again. NONE uses the normal request unless the
    // permission is permanently denied.
    val onAllowAll: () -> Unit = {
        if (state.access == PhotoAccess.PARTIAL || permanentlyDenied) {
            allowAllOpen = true
        } else {
            requestPhotoAccess()
        }
    }
    val surfaces =
        photoAccessSurfaces(
            access = state.access,
            selectedPhotoCount = state.selectedPhotoCount,
            introDismissed = state.partialAccessIntroDismissed,
            resultCount = if (state.isHome) null else state.allItems.size,
        )
    var foldersOpen by remember { mutableStateOf(false) }
    var customRangeOpen by remember { mutableStateOf(false) }
    var photoAccessOpen by remember { mutableStateOf(false) }
    val onImportModel: () -> Unit = { importModel.launch(arrayOf("*/*")) }

    LifecycleResumeEffect(Unit) {
        viewModel.onAppResumed()
        onPauseOrDispose { viewModel.onScreenPaused() }
    }

    BackHandler(enabled = state.selectionMode) { viewModel.clearSelection() }
    BackHandler(enabled = !state.selectionMode && SearchReducer.backHandled(state)) { viewModel.goHome() }

    Scaffold(
        topBar = {
            if (state.selectionMode) {
                val selected = state.allItems.filter { it.id in state.selectedIds }
                SelectionTopBar(
                    count = selected.size,
                    canOpenWith = selected.size == 1,
                    onClose = viewModel::clearSelection,
                    onShare = { sharePhotos(context, selected) },
                    onOpenWith = {
                        selected.firstOrNull()?.let { item ->
                            openMediaExternally(context, item.id, item.kind, item.photo?.volume, item.photo?.mimeType)
                        }
                    },
                )
            } else {
                HomeTopBar(onOpenSettings = onOpenSettings)
            }
        },
    ) { innerPadding ->
        Column(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
            SearchField(
                state = state,
                viewModel = viewModel,
                placeholder = stringResource(if (state.indexVideos) R.string.home_hint_videos else R.string.home_hint),
            )
            if (state.isHome && state.photosLoaded && state.accessStateLoaded && surfaces.introCard) {
                PartialAccessIntroCard(
                    count = state.selectedPhotoCount,
                    videoAware = state.indexVideos,
                    onAddPhotos = requestPhotoAccess,
                    onAllowAll = onAllowAll,
                    onDismiss = viewModel::dismissPartialAccessIntro,
                )
            }
            if (state.modelStatus == ModelStatus.MISSING) {
                ModelMissingBanner(
                    downloading = state.modelDownloading,
                    resume = state.modelDownloadAction == DownloadAction.RESUME,
                    importResult = state.modelImportResult,
                    modelLoad = state.modelLoad,
                    onDownload = viewModel::downloadModel,
                    onImport = onImportModel,
                    onDismissImportResult = viewModel::clearModelImportResult,
                )
            }
            val zeroAccess = state.isHome && state.photosLoaded && state.accessStateLoaded && surfaces.zeroAccess
            when {
                zeroAccess -> {
                    ZeroAccessContent(
                        videoAware = state.indexVideos,
                        onChoosePhotos = requestPhotoAccess,
                        onAllowAll = onAllowAll,
                    )
                }

                state.isHome -> {
                    HomeContent(
                        state = state,
                        viewModel = viewModel,
                        onGrantPermission = requestPhotoAccess,
                        onOpenSkipped = onOpenSkippedPhotos,
                        onDownloadModel = viewModel::downloadModel,
                        onImportModel = onImportModel,
                        onRequestBatteryExemption = {
                            viewModel.onBatteryExemptionRequested()
                            requestBatteryExemption()
                        },
                    )
                }

                else -> {
                    FilterChips(
                        state = state,
                        viewModel = viewModel,
                        onOpenFolders = { foldersOpen = true },
                        onOpenCustomRange = { customRangeOpen = true },
                    )
                    ResultsContent(
                        state = state,
                        viewModel = viewModel,
                        surfaces = surfaces,
                        onAddPhotos = requestPhotoAccess,
                        onAllowAll = onAllowAll,
                        showScores = state.showMatchScores,
                        onOpenHelp = { onOpenHelp(HELP_SEARCHING_WELL_ID) },
                    )
                }
            }
        }
    }

    if (photoAccessOpen) {
        PhotoAccessSheet(
            access = state.access,
            selectedPhotoCount = state.selectedPhotoCount,
            videoAware = state.indexVideos,
            permanentlyDenied = permanentlyDenied,
            onDismiss = { photoAccessOpen = false },
            onRequestSelection = {
                photoAccessOpen = false
                requestPhotoAccess()
            },
            onAllowAll = requestPhotoAccess,
            onExplainAllowAll = { allowAllOpen = true },
        )
    }
    if (allowAllOpen) {
        AllowAllExplainerSheet(
            onDismiss = { allowAllOpen = false },
            onOpenSettings = { openAppSettings(context) },
        )
    }
    if (foldersOpen) {
        FoldersSheet(
            state = state,
            onDismiss = { foldersOpen = false },
            onToggle = viewModel::toggleFolder,
            onClear = viewModel::clearFolders,
        )
    }
    if (customRangeOpen) {
        CustomRangeDialog(
            onDismiss = { customRangeOpen = false },
            onApply = { from, to ->
                customRangeOpen = false
                viewModel.setCustomDateRange(from, to)
            },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun HomeTopBar(onOpenSettings: () -> Unit) {
    TopAppBar(
        title = { Text(stringResource(R.string.app_name)) },
        actions = {
            IconButton(onClick = onOpenSettings) {
                Icon(
                    painter = painterResource(R.drawable.ic_settings),
                    contentDescription = stringResource(R.string.settings_open_content_description),
                )
            }
        },
    )
}

@Composable
private fun PartialAccessIntroCard(
    count: Int,
    videoAware: Boolean,
    onAddPhotos: () -> Unit,
    onAllowAll: () -> Unit,
    onDismiss: () -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text =
                        stringResource(
                            if (videoAware) R.string.partial_intro_title_videos else R.string.partial_intro_title,
                            count,
                        ),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = onDismiss) {
                    Icon(
                        painter = painterResource(R.drawable.ic_close),
                        contentDescription = stringResource(R.string.partial_intro_close),
                    )
                }
            }
            Text(
                text =
                    stringResource(
                        if (videoAware) R.string.partial_intro_body_videos else R.string.partial_intro_body,
                    ),
                style = MaterialTheme.typography.bodySmall,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = onAddPhotos) {
                    Text(stringResource(R.string.partial_intro_add))
                }
                TextButton(onClick = onAllowAll) {
                    Text(stringResource(R.string.partial_intro_allow_all))
                }
            }
        }
    }
}

@Composable
private fun PartialAccessFooter(
    count: Int,
    videoAware: Boolean,
    onAddPhotos: () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            text =
                stringResource(
                    if (videoAware) R.string.partial_footer_videos else R.string.partial_footer,
                    count,
                ),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        TextButton(onClick = onAddPhotos) {
            Text(stringResource(R.string.partial_intro_add))
        }
    }
}

@Composable
private fun PartialAccessEmptyState(
    count: Int,
    videoAware: Boolean,
    onAddPhotos: () -> Unit,
    onAllowAll: () -> Unit,
    onOpenHelp: () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text =
                stringResource(
                    if (videoAware) R.string.partial_empty_videos else R.string.partial_empty,
                    count,
                ),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = onAddPhotos) {
                Text(stringResource(R.string.partial_intro_add))
            }
            TextButton(onClick = onAllowAll) {
                Text(stringResource(R.string.partial_zero_allow_all))
            }
        }
        TextButton(onClick = onOpenHelp) {
            Text(stringResource(R.string.help_search_tips))
        }
    }
}

@Composable
private fun ZeroAccessContent(
    videoAware: Boolean,
    onChoosePhotos: () -> Unit,
    onAllowAll: () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text =
                stringResource(
                    if (videoAware) R.string.partial_zero_title_videos else R.string.partial_zero_title,
                ),
            style = MaterialTheme.typography.titleLarge,
        )
        Text(
            text =
                stringResource(
                    if (videoAware) R.string.partial_zero_body_videos else R.string.partial_zero_body,
                ),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(vertical = 8.dp),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = onChoosePhotos) {
                Text(stringResource(R.string.partial_zero_choose))
            }
            TextButton(onClick = onAllowAll) {
                Text(stringResource(R.string.partial_zero_allow_all))
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SelectionTopBar(
    count: Int,
    canOpenWith: Boolean,
    onClose: () -> Unit,
    onShare: () -> Unit,
    onOpenWith: () -> Unit,
) {
    TopAppBar(
        title = { Text(stringResource(R.string.search_selection_count, count)) },
        navigationIcon = {
            IconButton(onClick = onClose) {
                Icon(
                    painter = painterResource(R.drawable.ic_close),
                    contentDescription = stringResource(R.string.search_selection_close),
                )
            }
        },
        actions = {
            TextButton(onClick = onShare) {
                Text(stringResource(R.string.search_selection_share))
            }
            TextButton(onClick = onOpenWith, enabled = canOpenWith) {
                Text(stringResource(R.string.search_selection_open_with))
            }
        },
    )
}

@Composable
private fun SearchField(
    state: SearchUiState,
    viewModel: SearchViewModel,
    placeholder: String,
) {
    val focusManager = LocalFocusManager.current
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        state.similarSource?.let { source ->
            InputChip(
                selected = true,
                onClick = { },
                label = { Text(stringResource(R.string.search_similar_source)) },
                avatar = {
                    AsyncImage(
                        model =
                            if (source.photo?.kind == MediaKind.VIDEO) {
                                VideoThumbnail(source.id, source.photo.volume)
                            } else {
                                photoUri(source.photo, source.id)
                            },
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.size(24.dp).clip(CircleShape),
                    )
                },
                trailingIcon = {
                    IconButton(onClick = viewModel::goHome) {
                        Icon(
                            painter = painterResource(R.drawable.ic_close),
                            contentDescription = stringResource(R.string.search_similar_clear),
                        )
                    }
                },
            )
        }
        OutlinedTextField(
            value = state.query,
            onValueChange = viewModel::onQueryChange,
            modifier = Modifier.fillMaxWidth(),
            placeholder = { Text(placeholder, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            leadingIcon = {
                Icon(
                    painter = painterResource(R.drawable.ic_search),
                    contentDescription = stringResource(R.string.search_icon_content_description),
                )
            },
            trailingIcon = {
                if (state.query.isNotEmpty()) {
                    IconButton(onClick = viewModel::onClearQuery) {
                        Icon(
                            painter = painterResource(R.drawable.ic_close),
                            contentDescription = stringResource(R.string.search_clear_content_description),
                        )
                    }
                }
            },
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions =
                KeyboardActions(
                    onSearch = {
                        viewModel.onSearchSubmit()
                        focusManager.clearFocus()
                    },
                ),
        )
    }
}

@Composable
private fun ModelMissingBanner(
    downloading: Boolean,
    resume: Boolean,
    importResult: ModelImportResult?,
    modelLoad: ModelLoadState,
    onDownload: () -> Unit,
    onImport: () -> Unit,
    onDismissImportResult: () -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.errorContainer,
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)) {
            Text(
                text =
                    stringResource(
                        when {
                            modelLoad.loading -> R.string.model_import_loading
                            downloading -> R.string.model_missing_downloading
                            else -> R.string.model_missing_banner
                        },
                    ),
                style = MaterialTheme.typography.bodyMedium,
            )
            if (modelLoad.loading) {
                modelLoad.progress?.let { fraction ->
                    LinearProgressIndicator(
                        progress = { fraction },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = onDownload, enabled = !downloading && !modelLoad.loading) {
                    Text(
                        stringResource(
                            if (resume) R.string.model_missing_resume else R.string.model_missing_download,
                        ),
                    )
                }
                TextButton(onClick = onImport, enabled = !modelLoad.loading && !downloading) {
                    Text(stringResource(R.string.model_missing_import))
                }
            }
            if (importResult != null && importResult != ModelImportResult.INSTALLED) {
                Text(
                    text = modelImportResultText(importResult),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
                TextButton(onClick = onDismissImportResult) {
                    Text(stringResource(R.string.onboarding_import_dismiss))
                }
            }
        }
    }
}

@Composable
private fun modelImportResultText(result: ModelImportResult): String =
    when (result) {
        ModelImportResult.SIZE_MISMATCH, ModelImportResult.HASH_MISMATCH -> {
            stringResource(R.string.onboarding_model_import_bad)
        }

        ModelImportResult.NO_SPACE -> {
            stringResource(R.string.onboarding_model_import_space)
        }

        ModelImportResult.IO_ERROR -> {
            stringResource(R.string.onboarding_model_import_io)
        }

        ModelImportResult.INSTALLED -> {
            stringResource(R.string.onboarding_model_import_ok)
        }
    }

@Composable
private fun HomeContent(
    state: SearchUiState,
    viewModel: SearchViewModel,
    onGrantPermission: () -> Unit,
    onOpenSkipped: () -> Unit,
    onDownloadModel: () -> Unit,
    onImportModel: () -> Unit,
    onRequestBatteryExemption: () -> Unit,
) {
    val focusManager = LocalFocusManager.current
    Column(modifier = Modifier.fillMaxSize()) {
        IndexingBanner(
            banner = state.banner,
            videoAware = state.indexVideos,
            onPause = viewModel::pauseIndexing,
            onResume = viewModel::resumeIndexing,
            onGrantPermission = onGrantPermission,
            onRetry = viewModel::retryIndexing,
            onRebuildIndex = viewModel::rebuildIndex,
            onOpenSkipped = onOpenSkipped,
            onDownloadModel = onDownloadModel,
            onImportModel = onImportModel,
            onIndexNow = viewModel::indexNow,
            showBatteryExemptionAction = !state.batteryExempt,
            onRequestBatteryExemption = onRequestBatteryExemption,
        )
        if (state.historyLoaded) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.home_recent_title),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f),
                )
                if (state.recentSearches.isNotEmpty()) {
                    TextButton(onClick = viewModel::onClearRecentSearches) {
                        Text(stringResource(R.string.home_recent_clear_all))
                    }
                }
            }
            if (state.recentSearches.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.TopCenter) {
                    Text(
                        text = stringResource(R.string.home_recent_empty),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                LazyColumn(modifier = Modifier.fillMaxSize()) {
                    items(state.recentSearches, key = { it }) { query ->
                        ListItem(
                            headlineContent = { Text(query) },
                            modifier =
                                Modifier.clickable {
                                    focusManager.clearFocus()
                                    viewModel.onRecentSearch(query)
                                },
                            trailingContent = {
                                IconButton(onClick = { viewModel.onDeleteRecentSearch(query) }) {
                                    Icon(
                                        painter = painterResource(R.drawable.ic_close),
                                        contentDescription = stringResource(R.string.home_recent_remove),
                                    )
                                }
                            },
                        )
                        HorizontalDivider()
                    }
                }
            }
        }
    }
}

@Composable
private fun FilterChips(
    state: SearchUiState,
    viewModel: SearchViewModel,
    onOpenFolders: () -> Unit,
    onOpenCustomRange: () -> Unit,
) {
    var dateMenuOpen by remember { mutableStateOf(false) }
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box {
            FilterChip(
                selected = state.filters.dateRange != null,
                onClick = { dateMenuOpen = true },
                label = { Text(dateChipLabel(state)) },
            )
            DropdownMenu(expanded = dateMenuOpen, onDismissRequest = { dateMenuOpen = false }) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.search_date_last_7_days)) },
                    onClick = {
                        dateMenuOpen = false
                        viewModel.setDatePreset(DatePreset.LAST_7_DAYS)
                    },
                )
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.search_date_last_30_days)) },
                    onClick = {
                        dateMenuOpen = false
                        viewModel.setDatePreset(DatePreset.LAST_30_DAYS)
                    },
                )
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.search_date_this_year)) },
                    onClick = {
                        dateMenuOpen = false
                        viewModel.setDatePreset(DatePreset.THIS_YEAR)
                    },
                )
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.search_date_last_year)) },
                    onClick = {
                        dateMenuOpen = false
                        viewModel.setDatePreset(DatePreset.LAST_YEAR)
                    },
                )
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.search_date_custom)) },
                    onClick = {
                        dateMenuOpen = false
                        onOpenCustomRange()
                    },
                )
                if (state.filters.dateRange != null) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.search_date_clear)) },
                        onClick = {
                            dateMenuOpen = false
                            viewModel.clearDateFilter()
                        },
                    )
                }
            }
        }
        FilterChip(
            selected = state.filters.bucketIds.isNotEmpty(),
            onClick = onOpenFolders,
            label = {
                Text(
                    if (state.filters.bucketIds.isEmpty()) {
                        stringResource(R.string.search_filter_folders)
                    } else {
                        stringResource(R.string.search_filter_folders_count, state.filters.bucketIds.size)
                    },
                )
            },
        )
        if (state.indexVideos) {
            val selectedKind = state.filters.kinds.singleOrNull()
            FilterChip(
                selected = selectedKind == null,
                onClick = { viewModel.setKindFilter(null) },
                label = { Text(stringResource(R.string.search_kind_all)) },
            )
            FilterChip(
                selected = selectedKind == MediaKind.PHOTO,
                onClick = { viewModel.setKindFilter(MediaKind.PHOTO) },
                label = { Text(stringResource(R.string.search_kind_photos)) },
            )
            FilterChip(
                selected = selectedKind == MediaKind.VIDEO,
                onClick = { viewModel.setKindFilter(MediaKind.VIDEO) },
                label = { Text(stringResource(R.string.search_kind_videos)) },
            )
        }
        state.yearSuggestion?.let { suggestion ->
            AssistChip(
                onClick = viewModel::applyYearSuggestion,
                label = { Text(stringResource(R.string.search_year_chip, suggestion.year)) },
            )
        }
    }
}

@Composable
private fun ResultsContent(
    state: SearchUiState,
    viewModel: SearchViewModel,
    surfaces: PhotoAccessSurfaces,
    onAddPhotos: () -> Unit,
    onAllowAll: () -> Unit,
    showScores: Boolean,
    onOpenHelp: () -> Unit,
) {
    val gridState = rememberLazyGridState()
    // Slice 9.1: the applied generation changes only when a new result set is in the lists
    // (text search, filter change or find-similar). The saved value keeps a plain return from the
    // Viewer and a configuration change in place; a deliberate re-emission of the same result set
    // does not scroll.
    var lastHandledRevision by rememberSaveable { mutableLongStateOf(state.appliedResultsRevision) }
    LaunchedEffect(state.appliedResultsRevision) {
        if (state.appliedResultsRevision != lastHandledRevision) {
            lastHandledRevision = state.appliedResultsRevision
            gridState.scrollToItem(0)
        }
    }
    Column(modifier = Modifier.fillMaxSize()) {
        state.indexedFraction?.let { fraction ->
            if (fraction < 1f) {
                Text(
                    text = stringResource(R.string.search_indexed_notice, (fraction * 100).toInt()),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                )
            }
        }

        val error = state.error
        when {
            error != null -> {
                SearchErrorPanel(error = error, onRebuildIndex = viewModel::rebuildIndex)
            }

            state.searching && state.allItems.isEmpty() -> {
                CenteredMessage(stringResource(R.string.search_results_searching))
            }

            state.searched && state.allItems.isEmpty() && surfaces.resultsEmpty -> {
                PartialAccessEmptyState(
                    count = state.selectedPhotoCount,
                    videoAware = state.indexVideos,
                    onAddPhotos = onAddPhotos,
                    onAllowAll = onAllowAll,
                    onOpenHelp = onOpenHelp,
                )
            }

            state.searched && state.allItems.isEmpty() -> {
                EmptyState(
                    text =
                        stringResource(
                            if (state.indexVideos) {
                                R.string.search_results_empty_videos
                            } else {
                                R.string.search_results_empty
                            },
                        ),
                    onOpenHelp = onOpenHelp,
                )
            }

            else -> {
                LazyVerticalGrid(
                    state = gridState,
                    columns = GridCells.Adaptive(minSize = 112.dp),
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (state.nameMatches.isNotEmpty()) {
                        item(span = { GridItemSpan(maxLineSpan) }) {
                            SectionHeader(stringResource(R.string.search_results_file_name))
                        }
                        items(state.nameMatches, key = { "name-${it.id.value}" }) { item ->
                            PhotoCell(
                                item = item,
                                state = state,
                                showScore = showScores,
                                onClick = {
                                    if (state.selectionMode) {
                                        viewModel.toggleSelection(item.id)
                                    } else {
                                        viewModel.onResultTapped(item.id)
                                    }
                                },
                                onLongClick = { viewModel.toggleSelection(item.id) },
                                onFindSimilar = { viewModel.onFindSimilar(item.id, item.kind, item.frameMs) },
                            )
                        }
                    }
                    if (state.semantic.isNotEmpty()) {
                        state.semantic.forEachIndexed { index, item ->
                            if (index == state.dividerIndex) {
                                item(span = { GridItemSpan(maxLineSpan) }, key = "divider") {
                                    SectionHeader(stringResource(R.string.search_results_less_relevant))
                                }
                            }
                            item(key = "semantic-${item.id.value}") {
                                PhotoCell(
                                    item = item,
                                    state = state,
                                    showScore = showScores,
                                    onClick = {
                                        if (state.selectionMode) {
                                            viewModel.toggleSelection(item.id)
                                        } else {
                                            viewModel.onResultTapped(item.id)
                                        }
                                    },
                                    onLongClick = { viewModel.toggleSelection(item.id) },
                                    onFindSimilar = { viewModel.onFindSimilar(item.id, item.kind, item.frameMs) },
                                )
                            }
                        }
                    }
                    if (surfaces.resultsFooter) {
                        item(span = { GridItemSpan(maxLineSpan) }, key = "partial-footer") {
                            PartialAccessFooter(
                                count = state.selectedPhotoCount,
                                videoAware = state.indexVideos,
                                onAddPhotos = onAddPhotos,
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PhotoCell(
    item: ResultItem,
    state: SearchUiState,
    showScore: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onFindSimilar: () -> Unit,
) {
    var menuOpen by remember(item.id) { mutableStateOf(false) }
    var loadFailed by remember(item.id) { mutableStateOf(false) }
    val selected = item.id in state.selectedIds
    Box(
        modifier =
            Modifier
                .aspectRatio(1f)
                .clip(RoundedCornerShape(8.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant)
                .then(
                    if (selected) {
                        Modifier.border(3.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(8.dp))
                    } else {
                        Modifier
                    },
                ).alpha(if (item.dimmed) 0.55f else 1f)
                .combinedClickable(
                    onClick = onClick,
                    onLongClick = onLongClick,
                ),
    ) {
        val isVideo = item.kind == MediaKind.VIDEO
        if (item.photo == null) {
            // The catalog does not know this row (revoked access, deleted file): never build a URI
            // that cannot be opened; show the placeholder until the prune removes it (item D).
            Icon(
                painter = painterResource(R.drawable.ic_broken_image),
                contentDescription = stringResource(R.string.viewer_missing_photo),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.fillMaxSize().padding(24.dp),
            )
        } else {
            AsyncImage(
                model =
                    if (isVideo) {
                        VideoThumbnail(id = item.id, volume = item.photo.volume)
                    } else {
                        photoUri(item.photo, item.id)
                    },
                contentDescription =
                    stringResource(
                        when {
                            loadFailed -> R.string.viewer_missing_photo
                            isVideo -> R.string.search_video_content_description
                            else -> R.string.search_photo_content_description
                        },
                    ),
                error = painterResource(R.drawable.ic_broken_image),
                onError = { loadFailed = true },
                onSuccess = { loadFailed = false },
                contentScale = if (loadFailed) ContentScale.Fit else ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
        if (isVideo && !loadFailed) {
            Icon(
                painter = painterResource(R.drawable.ic_play),
                contentDescription = stringResource(R.string.search_video_play_content_description),
                tint = Color.White,
                modifier =
                    Modifier
                        .align(Alignment.Center)
                        .size(36.dp)
                        .background(Color.Black.copy(alpha = 0.45f), CircleShape)
                        .padding(6.dp),
            )
        }
        val frameMs = item.frameMs
        val bottomBadges =
            buildList {
                if (showScore) matchScoreLabel(item.score)?.let { add(stringResource(R.string.search_match_score, it)) }
                if (isVideo && !item.nameMatch && frameMs != null) {
                    add(stringResource(R.string.search_video_at_time, formatMediaTime(frameMs)))
                }
            }
        if (bottomBadges.isNotEmpty()) {
            Column(
                modifier = Modifier.align(Alignment.BottomStart).padding(6.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                bottomBadges.forEach { label -> PhotoBadge(label) }
            }
        }
        val durationMs = item.photo?.durationMs ?: 0L
        if (isVideo && durationMs > 0) {
            PhotoBadge(
                text = formatMediaTime(durationMs),
                modifier = Modifier.align(Alignment.BottomEnd).padding(6.dp),
            )
        }
        if (!state.selectionMode) {
            val findSimilarEnabled =
                resultFindSimilar(
                    item = item,
                    indexed = item.id in state.indexedIds,
                    firstFrameMs = state.firstFrameMs[item.id],
                ) != null
            Box(modifier = Modifier.align(Alignment.TopEnd).padding(4.dp)) {
                IconButton(
                    onClick = { menuOpen = true },
                    modifier =
                        Modifier
                            .size(32.dp)
                            .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.75f), CircleShape),
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_more_vert),
                        contentDescription = stringResource(R.string.search_photo_menu),
                    )
                }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    DropdownMenuItem(
                        text = {
                            Text(
                                stringResource(
                                    if (findSimilarEnabled) {
                                        R.string.search_find_similar
                                    } else {
                                        R.string.search_find_similar_unavailable
                                    },
                                ),
                            )
                        },
                        enabled = findSimilarEnabled,
                        onClick = {
                            menuOpen = false
                            onFindSimilar()
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun PhotoBadge(
    text: String,
    modifier: Modifier = Modifier,
) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurface,
        modifier =
            modifier
                .background(
                    MaterialTheme.colorScheme.surface.copy(alpha = 0.8f),
                    RoundedCornerShape(4.dp),
                ).padding(horizontal = 4.dp, vertical = 2.dp),
    )
}

@Composable
private fun SectionHeader(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
    )
}

@Composable
private fun EmptyState(
    text: String,
    onOpenHelp: () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(text = text, color = MaterialTheme.colorScheme.onSurfaceVariant)
        TextButton(onClick = onOpenHelp) {
            Text(stringResource(R.string.help_search_tips))
        }
    }
}

@Composable
private fun CenteredMessage(text: String) {
    Box(modifier = Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
        Text(text = text, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun SearchErrorPanel(
    error: SearchError,
    onRebuildIndex: () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text =
                stringResource(
                    when (error) {
                        is SearchError.IndexMismatch -> R.string.search_error_index_mismatch
                        SearchError.ModelMissing -> R.string.search_error_model_missing
                        SearchError.Failure -> R.string.search_error_generic
                    },
                ),
        )
        if (error is SearchError.IndexMismatch) {
            TextButton(onClick = onRebuildIndex) {
                Text(stringResource(R.string.search_rebuild_index))
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FoldersSheet(
    state: SearchUiState,
    onDismiss: () -> Unit,
    onToggle: (Long) -> Unit,
    onClear: () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = stringResource(R.string.search_folders_title),
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = onClear, enabled = state.filters.bucketIds.isNotEmpty()) {
                    Text(stringResource(R.string.search_folders_all))
                }
            }
            LazyColumn(modifier = Modifier.fillMaxWidth().heightIn(max = 420.dp)) {
                items(state.folders, key = { it.bucketId }) { folder ->
                    ListItem(
                        headlineContent = {
                            Text(
                                folder.name.ifBlank { stringResource(R.string.search_folders_title) },
                            )
                        },
                        supportingContent = {
                            Text(stringResource(R.string.search_folders_count, folder.photoCount))
                        },
                        trailingContent = {
                            Checkbox(
                                checked = folder.bucketId in state.filters.bucketIds,
                                onCheckedChange = null,
                            )
                        },
                        modifier = Modifier.clickable { onToggle(folder.bucketId) },
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CustomRangeDialog(
    onDismiss: () -> Unit,
    onApply: (fromMs: Long, toMs: Long) -> Unit,
) {
    val pickerState = rememberDateRangePickerState()
    val start = pickerState.selectedStartDateMillis
    val end = pickerState.selectedEndDateMillis
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(
                onClick = {
                    if (start != null && end != null) onApply(start, end)
                },
                enabled = start != null && end != null,
            ) {
                Text(stringResource(R.string.date_picker_apply))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.date_picker_cancel))
            }
        },
    ) {
        DateRangePicker(
            state = pickerState,
            modifier = Modifier.weight(1f),
            showModeToggle = false,
        )
    }
}

@Composable
private fun dateChipLabel(state: SearchUiState): String =
    when (state.datePreset) {
        DatePreset.LAST_7_DAYS -> stringResource(R.string.search_date_last_7_days)
        DatePreset.LAST_30_DAYS -> stringResource(R.string.search_date_last_30_days)
        DatePreset.THIS_YEAR -> stringResource(R.string.search_date_this_year)
        DatePreset.LAST_YEAR -> stringResource(R.string.search_date_last_year)
        DatePreset.CUSTOM -> stringResource(R.string.search_date_custom_label)
        null -> stringResource(R.string.search_filter_date)
    }

private fun sharePhotos(
    context: Context,
    items: List<ResultItem>,
) {
    if (items.isEmpty()) return
    val uris = ArrayList<Uri>(items.size)
    items.forEach { item ->
        uris +=
            if (item.kind == MediaKind.VIDEO) {
                videoUri(item.photo?.volume, item.id)
            } else {
                photoUri(item.photo, item.id)
            }
    }
    val kinds = items.mapTo(HashSet()) { it.kind }
    val type =
        when (kinds) {
            setOf(MediaKind.PHOTO) -> "image/*"
            setOf(MediaKind.VIDEO) -> "video/*"
            else -> "*/*"
        }
    val send =
        Intent(Intent.ACTION_SEND_MULTIPLE).apply {
            this.type = type
            putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    runCatching {
        context.startActivity(
            Intent.createChooser(send, context.getString(R.string.search_selection_share_title)),
        )
    }
}

/**
 * The one kind-aware Open with path: the multi-select action and a video tile tap both use it.
 * A missing or failing app is a no-op, as before.
 */
internal fun openMediaExternally(
    context: Context,
    id: MediaId,
    kind: MediaKind,
    volume: String?,
    mimeType: String?,
) {
    val uri =
        if (kind == MediaKind.VIDEO) {
            videoUri(volume, id)
        } else {
            photoUri(volume, id)
        }
    val fallbackType = if (kind == MediaKind.VIDEO) "video/*" else "image/*"
    val view =
        Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(
                uri,
                mimeType?.takeIf { it.isNotBlank() } ?: fallbackType,
            )
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    runCatching {
        context.startActivity(
            Intent.createChooser(view, context.getString(R.string.search_selection_open_title)),
        )
    }
}
