/*
 * Semantic Photo Search
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.app.viewer

import android.content.Context
import android.content.Intent
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import coil3.request.ErrorResult
import coil3.request.ImageRequest
import io.github.aymanmh.semanticphotosearch.R
import io.github.aymanmh.semanticphotosearch.app.ui.photoUri
import io.github.aymanmh.semanticphotosearch.domain.MediaId
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import me.saket.telephoto.zoomable.coil3.ZoomableAsyncImage

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ViewerScreen(
    snapshotToken: Long,
    startId: MediaId,
    onBack: () -> Unit,
) {
    val viewModel: ViewerViewModel = hiltViewModel()
    val state by viewModel.state.collectAsState()
    val context = LocalContext.current
    val activity = LocalActivity.current
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    var chromeVisible by rememberSaveable { mutableStateOf(true) }
    var systemBarsVisible by rememberSaveable { mutableStateOf(true) }
    val darkTheme = isSystemInDarkTheme()

    val shareTitle = stringResource(R.string.viewer_share_title)
    val openWithTitle = stringResource(R.string.viewer_open_with_title)
    val shareUnavailable = stringResource(R.string.viewer_share_unavailable)
    val openWithUnavailable = stringResource(R.string.viewer_open_with_unavailable)
    val findSimilarLabel = stringResource(R.string.viewer_find_similar)
    val findSimilarUnavailable = stringResource(R.string.search_find_similar_unavailable)

    LaunchedEffect(snapshotToken, startId) {
        viewModel.start(snapshotToken, startId)
    }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        viewModel.refreshOnResume()
    }

    LaunchedEffect(activity, systemBarsVisible) {
        val window = activity?.window ?: return@LaunchedEffect
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        controller.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller.isAppearanceLightStatusBars = false
        controller.isAppearanceLightNavigationBars = false
        if (systemBarsVisible) {
            controller.show(WindowInsetsCompat.Type.systemBars())
        } else {
            controller.hide(WindowInsetsCompat.Type.systemBars())
        }
    }
    DisposableEffect(activity, darkTheme) {
        onDispose {
            val window = activity?.window ?: return@onDispose
            val controller = WindowCompat.getInsetsController(window, window.decorView)
            controller.isAppearanceLightStatusBars = !darkTheme
            controller.isAppearanceLightNavigationBars = !darkTheme
            controller.show(WindowInsetsCompat.Type.systemBars())
        }
    }

    fun toggleChrome() {
        chromeVisible = !chromeVisible
        systemBarsVisible = chromeVisible
    }

    fun share(id: MediaId) {
        scope.launch {
            val details = viewModel.mediaDetails(id, ViewerErrorKind.SHARE)
            if (details == null) {
                viewModel.markMissing(id)
                return@launch
            }
            val send =
                Intent(Intent.ACTION_SEND).apply {
                    type = details.mimeType.ifBlank { "image/*" }
                    putExtra(Intent.EXTRA_STREAM, photoUri(details.volume, id))
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
            if (!context.canHandle(send)) {
                snackbarHostState.showSnackbar(shareUnavailable)
                return@launch
            }
            runCatching {
                context.startActivity(Intent.createChooser(send, shareTitle))
            }.onFailure {
                snackbarHostState.showSnackbar(shareUnavailable)
            }
        }
    }

    fun openWith(id: MediaId) {
        scope.launch {
            val details = viewModel.mediaDetails(id, ViewerErrorKind.OPEN_WITH)
            if (details == null) {
                viewModel.markMissing(id)
                return@launch
            }
            val view =
                Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(
                        photoUri(details.volume, id),
                        details.mimeType.ifBlank { "image/*" },
                    )
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
            if (!context.canHandle(view)) {
                snackbarHostState.showSnackbar(openWithUnavailable)
                return@launch
            }
            runCatching {
                context.startActivity(Intent.createChooser(view, openWithTitle))
            }.onFailure {
                snackbarHostState.showSnackbar(openWithUnavailable)
            }
        }
    }

    Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
        val ready = state.routeToken == snapshotToken
        when {
            !ready || !state.initialized -> {
                CircularProgressIndicator(
                    modifier = Modifier.align(Alignment.Center),
                    color = Color.White,
                )
            }

            state.visible.isEmpty() -> {
                AllMissing(onBack = onBack)
            }

            else -> {
                ViewerPager(
                    state = state,
                    viewModel = viewModel,
                    onTap = ::toggleChrome,
                )
            }
        }

        if (chromeVisible) {
            val currentId = state.currentId
            val currentUsable = ready && currentId != null && currentId !in state.missing
            val canFindSimilar = currentUsable && state.currentIndexed == true
            TopAppBar(
                modifier = Modifier.align(Alignment.TopCenter),
                title = {},
                colors =
                    TopAppBarDefaults.topAppBarColors(
                        containerColor = Color.Black.copy(alpha = 0.55f),
                        titleContentColor = Color.White,
                        navigationIconContentColor = Color.White,
                        actionIconContentColor = Color.White,
                    ),
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            painter = painterResource(R.drawable.ic_arrow_back),
                            contentDescription = stringResource(R.string.back_content_description),
                        )
                    }
                },
                actions = {
                    IconButton(
                        onClick = { currentId?.let(::share) },
                        enabled = currentUsable,
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_share),
                            contentDescription = stringResource(R.string.viewer_share),
                        )
                    }
                    IconButton(
                        onClick = { currentId?.let(::openWith) },
                        enabled = currentUsable,
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_open_with),
                            contentDescription = stringResource(R.string.viewer_open_with),
                        )
                    }
                    IconButton(
                        onClick = {
                            currentId?.let { id ->
                                viewModel.startFindSimilar(id)
                                onBack()
                            }
                        },
                        enabled = canFindSimilar,
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_search),
                            contentDescription = if (canFindSimilar) findSimilarLabel else findSimilarUnavailable,
                        )
                    }
                    IconButton(
                        onClick = { currentId?.let(viewModel::openInfo) },
                        enabled = currentUsable,
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_info),
                            contentDescription = stringResource(R.string.viewer_info),
                        )
                    }
                },
            )
        }

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding(),
        )
    }

    if (state.infoOpen && state.routeToken == snapshotToken) {
        ViewerInfoSheet(state = state, onDismiss = viewModel::dismissInfo)
    }
}

@Composable
private fun ViewerPager(
    state: ViewerUiState,
    viewModel: ViewerViewModel,
    onTap: () -> Unit,
) {
    val pagerState =
        rememberPagerState(
            initialPage = state.currentIndex.coerceIn(0, maxOf(0, state.visible.lastIndex)),
            pageCount = { state.visible.size },
        )
    val currentVisible by rememberUpdatedState(state.visible)

    LaunchedEffect(state.visible, state.currentId) {
        val target = state.currentId?.let { state.visible.indexOf(it) } ?: -1
        if (target >= 0 && target != pagerState.currentPage) {
            pagerState.scrollToPage(target)
        }
    }
    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.settledPage }
            .distinctUntilChanged()
            .collect { page ->
                currentVisible.getOrNull(page)?.let(viewModel::onPageSettled)
            }
    }

    HorizontalPager(
        state = pagerState,
        modifier = Modifier.fillMaxSize(),
        // Lazy-layout keys are saved into the SavedStateRegistry, so use the Bundle-safe Long
        // value of the photo id. The pager only composes indices inside the current page count.
        key = { page -> state.visible[page].value },
        beyondViewportPageCount = 1,
    ) { page ->
        val id = state.visible[page]
        if (id in state.missing) {
            MissingPhotoPage(onTap = onTap)
        } else {
            PhotoPage(
                id = id,
                onTap = onTap,
                onError = { throwable -> viewModel.onImageError(id, throwable) },
            )
        }
    }
}

@Composable
private fun PhotoPage(
    id: MediaId,
    onTap: () -> Unit,
    onError: (Throwable) -> Unit,
) {
    val context = LocalContext.current
    val currentOnError = rememberUpdatedState(onError)
    val request =
        remember(id, context) {
            ImageRequest
                .Builder(context)
                .data(photoUri(volume = null, id = id))
                .listener(
                    object : ImageRequest.Listener {
                        override fun onError(
                            request: ImageRequest,
                            result: ErrorResult,
                        ) {
                            currentOnError.value(result.throwable)
                        }
                    },
                ).build()
        }
    ZoomableAsyncImage(
        model = request,
        contentDescription = stringResource(R.string.search_photo_content_description),
        modifier = Modifier.fillMaxSize(),
        contentScale = ContentScale.Fit,
        onClick = { onTap() },
    )
}

@Composable
private fun MissingPhotoPage(onTap: () -> Unit) {
    Box(
        modifier =
            Modifier
                .fillMaxSize()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onTap,
                ),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier.padding(24.dp),
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_broken_image),
                contentDescription = null,
                tint = Color.White.copy(alpha = 0.7f),
            )
            Text(
                text = stringResource(R.string.viewer_missing_photo),
                color = Color.White,
                style = MaterialTheme.typography.bodyLarge,
            )
        }
    }
}

@Composable
private fun AllMissing(onBack: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(
            painter = painterResource(R.drawable.ic_broken_image),
            contentDescription = null,
            tint = Color.White.copy(alpha = 0.7f),
        )
        Text(
            text = stringResource(R.string.viewer_missing_photo),
            color = Color.White,
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.padding(top = 16.dp),
        )
        TextButton(onClick = onBack) {
            Text(stringResource(R.string.back_content_description))
        }
    }
}

private fun Context.canHandle(intent: Intent): Boolean = packageManager.queryIntentActivities(intent, 0).isNotEmpty()
