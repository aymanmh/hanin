/*
 * Hanin
 * Copyright (C) 2026 aymanmh
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.aymanmh.semanticphotosearch.app.viewer

import android.content.Context
import android.content.Intent
import android.net.Uri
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
import androidx.compose.foundation.layout.size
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
import androidx.compose.runtime.mutableLongStateOf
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
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.SeekParameters
import androidx.media3.ui.PlayerView
import coil3.compose.AsyncImage
import coil3.request.ErrorResult
import coil3.request.ImageRequest
import io.github.aymanmh.semanticphotosearch.R
import io.github.aymanmh.semanticphotosearch.app.search.findSimilarInput
import io.github.aymanmh.semanticphotosearch.app.ui.VideoThumbnail
import io.github.aymanmh.semanticphotosearch.app.ui.photoUri
import io.github.aymanmh.semanticphotosearch.app.ui.videoUri
import io.github.aymanmh.semanticphotosearch.data.media.MediaDetails
import io.github.aymanmh.semanticphotosearch.domain.MediaId
import io.github.aymanmh.semanticphotosearch.domain.MediaKind
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import me.saket.telephoto.zoomable.coil3.ZoomableAsyncImage

@OptIn(ExperimentalMaterial3Api::class)
@androidx.annotation.OptIn(UnstableApi::class)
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

    // One player for the whole Viewer, attached to the settled video page only (decisions table,
    // slice 13). It is never given an EventLogger: its errors go through viewerErrorLine only.
    var player by remember { mutableStateOf<ExoPlayer?>(null) }
    var resumePositionMs by rememberSaveable { mutableLongStateOf(0L) }
    var resumeId by rememberSaveable { mutableLongStateOf(-1L) }
    // B7: the thumbnail covers the PlayerView until the current preparation renders a frame.
    var firstFrameRendered by remember { mutableStateOf(false) }
    var firstFrameWaitMs by remember { mutableLongStateOf(0L) }
    val latestItem by rememberUpdatedState(state.currentItem)

    fun createPlayer(): ExoPlayer =
        ExoPlayer
            .Builder(context)
            .build()
            .apply {
                setAudioAttributes(
                    AudioAttributes
                        .Builder()
                        .setUsage(C.USAGE_MEDIA)
                        .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
                        .build(),
                    // handleAudioFocus =
                    true,
                )
                setSeekParameters(SeekParameters.CLOSEST_SYNC)
                playWhenReady = false
                addListener(
                    object : Player.Listener {
                        override fun onPlayerError(error: PlaybackException) {
                            latestItem?.id?.let { id -> viewModel.onPlayerError(id, error) }
                        }

                        override fun onRenderedFirstFrame() {
                            firstFrameRendered = true
                        }
                    },
                )
            }

    DisposableEffect(Unit) {
        if (player == null) player = createPlayer()
        onDispose {
            player?.release()
            player = null
        }
    }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) {
        val active = player
        val item = state.currentItem
        if (active != null && item?.kind == MediaKind.VIDEO && active.currentMediaItem != null) {
            resumeId = item.id.value
            resumePositionMs = active.currentPosition
        }
        active?.pause()
        active?.release()
        player = null
        // Never carry a stale frame or thumbnail into another page or the next preparation.
        firstFrameRendered = false
        firstFrameWaitMs = 0L
    }
    LifecycleEventEffect(Lifecycle.Event.ON_START) {
        if (player == null) player = createPlayer()
    }
    LaunchedEffect(player, state.currentItem, state.loadFailed, state.missing, state.unplayable) {
        // A new page, a re-prepare or a release resets the overlay (B7).
        firstFrameRendered = false
        firstFrameWaitMs = 0L
        val active = player ?: return@LaunchedEffect
        active.pause()
        active.clearMediaItems()
        val item = state.currentItem
        if (item != null &&
            item.kind == MediaKind.VIDEO &&
            item.id !in state.loadFailed &&
            item.id !in state.missing &&
            item.id !in state.unplayable
        ) {
            val startMs = if (resumeId == item.id.value) resumePositionMs else (item.frameMs ?: 0L)
            active.setMediaItem(MediaItem.fromUri(videoUri(volume = null, id = item.id)))
            // The seek parameters are CLOSEST_SYNC from createPlayer; opening is paused.
            active.seekTo(startMs)
            active.prepare()
            active.playWhenReady = false
        }
    }
    LaunchedEffect(player, state.currentItem, firstFrameRendered) {
        if (player != null && state.currentItem?.kind == MediaKind.VIDEO && !firstFrameRendered) {
            kotlinx.coroutines.delay(FIRST_FRAME_SPINNER_MS)
            firstFrameWaitMs = FIRST_FRAME_SPINNER_MS
        }
    }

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
                    type = details.shareMimeType()
                    putExtra(Intent.EXTRA_STREAM, details.contentUri())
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
                    setDataAndType(details.contentUri(), details.shareMimeType())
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
                AllMissing(
                    isVideo = viewerMissingKind(state.snapshot.map { it.kind }) == MediaKind.VIDEO,
                    onBack = onBack,
                )
            }

            else -> {
                ViewerPager(
                    state = state,
                    viewModel = viewModel,
                    player = player,
                    firstFrameRendered = firstFrameRendered,
                    firstFrameWaitMs = firstFrameWaitMs,
                    onTap = ::toggleChrome,
                )
            }
        }

        if (chromeVisible) {
            val currentItem = state.currentItem
            val currentUsable = ready && currentItem != null && currentItem.id !in state.missing
            // An unplayable video still exists: Info and Open with stay available, while actions
            // that assume a working player (Find similar) are disabled (13.4 C).
            val currentPlayable = currentUsable && currentItem.id !in state.unplayable
            val findSimilarAllowed =
                currentItem != null &&
                    findSimilarInput(
                        kind = currentItem.kind,
                        id = currentItem.id,
                        frameMs = currentItem.frameMs,
                        indexed = state.currentIndexed == true,
                        firstFrameMs = state.currentFirstFrameMs,
                    ) != null
            val canFindSimilar = currentPlayable && findSimilarAllowed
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
                        onClick = { currentItem?.let { share(it.id) } },
                        enabled = currentPlayable,
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_share),
                            contentDescription = stringResource(R.string.viewer_share),
                        )
                    }
                    IconButton(
                        onClick = { currentItem?.let { openWith(it.id) } },
                        enabled = currentUsable,
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_open_with),
                            contentDescription = stringResource(R.string.viewer_open_with),
                        )
                    }
                    IconButton(
                        onClick = {
                            currentItem?.let { item ->
                                viewModel.startFindSimilar(item)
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
                        onClick = { currentItem?.let { viewModel.openInfo(it.id) } },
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
    player: ExoPlayer?,
    firstFrameRendered: Boolean,
    firstFrameWaitMs: Long,
    onTap: () -> Unit,
) {
    val pagerState =
        rememberPagerState(
            initialPage = state.currentIndex.coerceIn(0, maxOf(0, state.visible.lastIndex)),
            pageCount = { state.visible.size },
        )
    val currentVisible by rememberUpdatedState(state.visible)

    LaunchedEffect(state.visible, state.currentId) {
        val target = state.currentId?.let { id -> state.visible.indexOfFirst { it.id == id } } ?: -1
        if (target >= 0 && target != pagerState.currentPage) {
            pagerState.scrollToPage(target)
        }
    }
    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.settledPage }
            .distinctUntilChanged()
            .collect { page ->
                currentVisible.getOrNull(page)?.let { viewModel.onPageSettled(it.id) }
            }
    }

    HorizontalPager(
        state = pagerState,
        modifier = Modifier.fillMaxSize(),
        // Lazy-layout keys are saved into the SavedStateRegistry, so use the Bundle-safe String
        // form of the item ID (unique across photos and videos, since both are Files _IDs).
        key = { page -> "media-${state.visible[page].id.value}" },
        beyondViewportPageCount = 1,
    ) { page ->
        val item = state.visible[page]
        when {
            viewerPageState(
                kind = item.kind,
                missing = item.id in state.missing || item.id in state.loadFailed,
                unplayable = item.id in state.unplayable,
            ) == ViewerPageState.MISSING -> {
                MissingMediaPage(kind = item.kind, onTap = onTap)
            }

            viewerPageState(
                kind = item.kind,
                missing = item.id in state.missing || item.id in state.loadFailed,
                unplayable = item.id in state.unplayable,
            ) == ViewerPageState.UNPLAYABLE -> {
                UnplayableVideoPage(onTap = onTap)
            }

            item.kind == MediaKind.VIDEO -> {
                // The system thumbnail until the page settles; then the one shared player.
                if (pagerState.settledPage == page && player != null) {
                    VideoPlayerPage(
                        player = player,
                        item = item,
                        firstFrameRendered = firstFrameRendered,
                        firstFrameWaitMs = firstFrameWaitMs,
                        onTap = onTap,
                    )
                } else {
                    VideoThumbnailPage(item = item, onTap = onTap)
                }
            }

            else -> {
                PhotoPage(
                    id = item.id,
                    onTap = onTap,
                    onError = { throwable -> viewModel.onImageError(item.id, throwable) },
                )
            }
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
private fun VideoThumbnailPage(
    item: ViewerItem,
    onTap: () -> Unit,
) {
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
        AsyncImage(
            model = VideoThumbnail(id = item.id),
            contentDescription = stringResource(R.string.search_video_content_description),
            contentScale = ContentScale.Fit,
            modifier = Modifier.fillMaxSize(),
        )
        Icon(
            painter = painterResource(R.drawable.ic_play),
            contentDescription = stringResource(R.string.search_video_play_content_description),
            tint = Color.White,
            modifier = Modifier.size(56.dp),
        )
    }
}

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
private fun VideoPlayerPage(
    player: ExoPlayer,
    item: ViewerItem,
    firstFrameRendered: Boolean,
    firstFrameWaitMs: Long,
    onTap: () -> Unit,
) {
    val overlay = firstFrameOverlay(firstFrameRendered, firstFrameWaitMs)
    Box(modifier = Modifier.fillMaxSize()) {
        AndroidView(
            factory = { context ->
                PlayerView(context).apply {
                    useController = true
                    setShowBuffering(PlayerView.SHOW_BUFFERING_NEVER)
                }
            },
            update = { view ->
                view.player = player
                view.useController = true
            },
            onRelease = { view -> view.player = null },
            modifier = Modifier.fillMaxSize(),
        )
        if (overlay.showThumbnail) {
            // The thumbnail covers the still-black PlayerView; a tap still toggles the chrome.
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
                AsyncImage(
                    model = VideoThumbnail(id = item.id),
                    contentDescription = stringResource(R.string.search_video_content_description),
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize(),
                )
                if (overlay.showSpinner) {
                    CircularProgressIndicator(color = Color.White)
                }
            }
        }
    }
}

@Composable
private fun MissingMediaPage(
    kind: MediaKind,
    onTap: () -> Unit,
) {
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
                text =
                    stringResource(
                        if (kind == MediaKind.VIDEO) R.string.viewer_missing_video else R.string.viewer_missing_photo,
                    ),
                color = Color.White,
                style = MaterialTheme.typography.bodyLarge,
            )
        }
    }
}

@Composable
private fun UnplayableVideoPage(onTap: () -> Unit) {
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
                text = stringResource(R.string.viewer_unplayable_video),
                color = Color.White,
                style = MaterialTheme.typography.bodyLarge,
            )
        }
    }
}

@Composable
private fun AllMissing(
    isVideo: Boolean,
    onBack: () -> Unit,
) {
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
            text =
                stringResource(
                    if (isVideo) R.string.viewer_missing_video else R.string.viewer_missing_photo,
                ),
            color = Color.White,
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.padding(top = 16.dp),
        )
        TextButton(onClick = onBack) {
            Text(stringResource(R.string.back_content_description))
        }
    }
}

/** Share/Open with use the video's own MIME type; the fallback follows the kind. */
private fun MediaDetails.shareMimeType(): String =
    mimeType.ifBlank {
        when (kind) {
            MediaKind.PHOTO -> "image/*"
            MediaKind.VIDEO -> "video/*"
        }
    }

private fun MediaDetails.contentUri(): Uri =
    when (kind) {
        MediaKind.PHOTO -> photoUri(volume, id)
        MediaKind.VIDEO -> videoUri(volume, id)
    }

private fun Context.canHandle(intent: Intent): Boolean = packageManager.queryIntentActivities(intent, 0).isNotEmpty()
