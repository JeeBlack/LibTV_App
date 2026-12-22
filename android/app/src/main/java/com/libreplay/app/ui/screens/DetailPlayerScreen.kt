package com.libreplay.app.ui.screens

import android.app.Activity
import android.content.pm.ActivityInfo
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.HttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.PlayerView
import com.libreplay.app.data.model.PlayEpisode
import com.libreplay.app.data.model.PlayRoute
import com.libreplay.app.data.model.VodItem
import com.libreplay.app.data.model.WatchHistoryEntry
import com.libreplay.app.data.model.formatTimeMs
import com.libreplay.app.data.model.normalizeScore
import com.libreplay.app.data.network.PlayerCache
import com.libreplay.app.ui.components.ScreenWidthClass
import com.libreplay.app.ui.components.rememberAdaptiveLayoutSpec
import com.libreplay.app.ui.theme.*
import com.libreplay.app.ui.viewmodel.MainViewModel
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val SPEED_OPTIONS = listOf(0.75f, 1.0f, 1.25f, 1.5f, 2.0f)

private data class VideoQualityOption(
    val label: String,
    val rank: Int,
    val bitrate: Int,
    val group: Tracks.Group,
    val trackIndex: Int
)

private fun resolutionLabel(width: Int, height: Int): String {
    if (width <= 0 || height <= 0) return ""
    return when {
        width >= 3800 || height >= 2100 -> "4K"
        width >= 2500 || height >= 1400 -> "2K"
        width >= 1800 || height >= 1000 -> "1080P"
        width >= 1200 || height >= 680 -> "720P"
        width >= 900 || height >= 520 -> "540P"
        width >= 700 || height >= 440 -> "480P"
        height >= 340 -> "360P"
        else -> "${height}P"
    }
}

private fun extractQualityOptions(tracks: Tracks): List<VideoQualityOption> {
    val bestByLabel = linkedMapOf<String, VideoQualityOption>()
    for (group in tracks.groups) {
        if (group.type != C.TRACK_TYPE_VIDEO) continue
        for (i in 0 until group.length) {
            if (!group.isTrackSupported(i)) continue
            val fmt = group.getTrackFormat(i)
            val label = resolutionLabel(fmt.width, fmt.height)
            if (label.isEmpty()) continue
            val rank = maxOf(fmt.width, fmt.height)
            val bitrate = fmt.bitrate.coerceAtLeast(0)
            val prev = bestByLabel[label]
            if (prev == null || bitrate > prev.bitrate) {
                bestByLabel[label] = VideoQualityOption(
                    label = label,
                    rank = rank,
                    bitrate = bitrate,
                    group = group,
                    trackIndex = i
                )
            }
        }
    }
    return bestByLabel.values.sortedByDescending { it.rank }
}

@OptIn(UnstableApi::class)
@Composable
fun DetailPlayerScreen(
    viewModel: MainViewModel,
    sourceId: String,
    vodId: String,
    isInPipMode: Boolean,
    onEnterPip: () -> Unit,
    onBack: () -> Unit
) {
    val spec = rememberAdaptiveLayoutSpec()
    val context = LocalContext.current
    val activity = context as? Activity
    val view = LocalView.current
    val lifecycleOwner = LocalLifecycleOwner.current

    LaunchedEffect(sourceId, vodId) {
        viewModel.loadDetail(sourceId, vodId)
    }

    val vod by viewModel.detailVod.collectAsState()
    val isLoading by viewModel.isDetailLoading.collectAsState()
    val detailError by viewModel.detailError.collectAsState()
    val favorites by viewModel.favorites.collectAsState()
    val settings by viewModel.settings.collectAsState()

    val savedHistory = remember(sourceId, vodId) { viewModel.getSavedProgress(sourceId, vodId) }

    var routeIndex by remember(sourceId, vodId) { mutableIntStateOf(savedHistory?.routeIndex ?: 0) }
    var episodeIndex by remember(sourceId, vodId) { mutableIntStateOf(savedHistory?.episodeIndex ?: 0) }
    var pendingSeekMs by remember(sourceId, vodId) { mutableLongStateOf(savedHistory?.positionMs ?: 0L) }
    var reverseOrder by remember(sourceId, vodId) { mutableStateOf(false) }
    var synopsisExpanded by remember(sourceId, vodId) { mutableStateOf(false) }

    var isFullscreen by remember { mutableStateOf(false) }
    var isLocked by remember { mutableStateOf(false) }
    var hudVisible by remember { mutableStateOf(true) }
    var episodeDrawerOpen by remember { mutableStateOf(false) }
    var routeDrawerOpen by remember { mutableStateOf(false) }
    var speedMenuExpanded by remember { mutableStateOf(false) }
    var qualityMenuExpanded by remember { mutableStateOf(false) }
    var moreMenuExpanded by remember { mutableStateOf(false) }

    var selectedSpeed by remember { mutableFloatStateOf(settings.defaultSpeed) }
    var isBoosted by remember { mutableStateOf(false) }
    var isPlaying by remember { mutableStateOf(false) }
    var isBuffering by remember { mutableStateOf(true) }
    var playbackError by remember { mutableStateOf<String?>(null) }
    var retryCounter by remember { mutableIntStateOf(0) }
    var currentPositionMs by remember { mutableLongStateOf(0L) }
    var durationMs by remember { mutableLongStateOf(0L) }
    var isDraggingSlider by remember { mutableStateOf(false) }
    var sliderDragPositionMs by remember { mutableLongStateOf(0L) }
    var currentResolutionLabel by remember(sourceId, vodId) { mutableStateOf("") }
    var qualityOptions by remember(sourceId, vodId) { mutableStateOf<List<VideoQualityOption>>(emptyList()) }
    var selectedQualityLabel by remember(sourceId, vodId) { mutableStateOf<String?>(null) }

    var clockText by remember {
        mutableStateOf(SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date()))
    }
    LaunchedEffect(Unit) {
        while (true) {
            clockText = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())
            delay(30_000L)
        }
    }

    val currentRoutes = vod?.routes.orEmpty()
    val safeRouteIndex = routeIndex.coerceIn(0, (currentRoutes.size - 1).coerceAtLeast(0))
    val currentRoute = currentRoutes.getOrNull(safeRouteIndex)
    val episodes = currentRoute?.episodes.orEmpty()
    val safeEpisodeIndex = episodeIndex.coerceIn(0, (episodes.size - 1).coerceAtLeast(0))
    val currentEpisode = episodes.getOrNull(safeEpisodeIndex)

    val latestVod by rememberUpdatedState(vod)
    val latestRoutes by rememberUpdatedState(currentRoutes)
    val latestEpisode by rememberUpdatedState(currentEpisode)
    val latestEpisodeIndex by rememberUpdatedState(safeEpisodeIndex)
    val latestRouteIndex by rememberUpdatedState(safeRouteIndex)
    val latestEpisodesSize by rememberUpdatedState(episodes.size)
    val latestSettings by rememberUpdatedState(settings)
    val autoFailedRoutes = remember(sourceId, vodId, safeEpisodeIndex) { mutableStateListOf<Int>() }
    val latestAutoFailedRoutes by rememberUpdatedState(autoFailedRoutes)

    val mediaDataSourceFactory = remember(context) {
        PlayerCache.buildDataSourceFactory(context)
    }
    val hlsMediaSourceFactory = remember(mediaDataSourceFactory) {
        HlsMediaSource.Factory(mediaDataSourceFactory)
            .setAllowChunklessPreparation(true)
    }
    val defaultMediaSourceFactory = remember(mediaDataSourceFactory) {
        DefaultMediaSourceFactory(mediaDataSourceFactory)
    }

    val exoPlayer = remember {
        // 优化起播与弱网抗抖动：1s 极速出首帧、2s 快速恢复卡顿、15s 内存回溯、大内存平板 90s 预缓冲
        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(
                /* minBufferMs = */ 20_000,
                /* maxBufferMs = */ if (spec.isTabletDevice) 90_000 else 60_000,
                /* bufferForPlaybackMs = */ 1_000,
                /* bufferForPlaybackAfterRebufferMs = */ 2_000
            )
            .setBackBuffer(15_000, true)
            .setPrioritizeTimeOverSizeThresholds(true)
            .build()

        ExoPlayer.Builder(context)
            .setLoadControl(loadControl)
            .setMediaSourceFactory(defaultMediaSourceFactory)
            .build()
    }

    fun persistNow() {
        val v = latestVod ?: return
        val ep = latestEpisode ?: return
        val pos = exoPlayer.currentPosition.coerceAtLeast(0L)
        val dur = exoPlayer.duration.coerceAtLeast(0L)
        viewModel.saveWatchProgress(
            WatchHistoryEntry(
                sourceId = v.sourceId,
                sourceName = v.sourceName,
                vodId = v.vodId,
                vodName = v.vodName,
                vodPic = v.vodPic,
                episodeIndex = latestEpisodeIndex,
                episodeTitle = ep.title,
                routeIndex = latestRouteIndex,
                positionMs = pos,
                durationMs = dur
            )
        )
    }

    fun selectRoute(idx: Int) {
        val pos = exoPlayer.currentPosition.coerceAtLeast(0L)
        pendingSeekMs = pos
        routeIndex = idx
        val nextSize = currentRoutes.getOrNull(idx)?.episodes?.size ?: 0
        if (episodeIndex >= nextSize) {
            episodeIndex = (nextSize - 1).coerceAtLeast(0)
        }
        routeDrawerOpen = false
        currentRoutes.getOrNull(idx)?.let {
            viewModel.showToast("已切换线路：${it.name}")
        }
    }

    fun selectEpisode(idx: Int, seekMs: Long = 0L) {
        pendingSeekMs = seekMs
        episodeIndex = idx
        currentPositionMs = seekMs
        episodeDrawerOpen = false
    }

    fun skipIntro() {
        val skipMs = latestSettings.skipIntroSec * 1000L
        val dur = exoPlayer.duration.coerceAtLeast(0L)
        val target = if (dur > 0L) {
            (exoPlayer.currentPosition + skipMs).coerceAtMost((dur - 3_000L).coerceAtLeast(0L))
        } else {
            exoPlayer.currentPosition + skipMs
        }
        exoPlayer.seekTo(target)
        currentPositionMs = target
        viewModel.showToast("已跳过 ${latestSettings.skipIntroSec} 秒片头")
    }

    BackHandler(enabled = isFullscreen) {
        isFullscreen = false
        isLocked = false
        episodeDrawerOpen = false
        routeDrawerOpen = false
    }

    LaunchedEffect(currentEpisode?.url, retryCounter) {
        val ep = currentEpisode ?: return@LaunchedEffect
        playbackError = null
        currentResolutionLabel = ""
        qualityOptions = emptyList()
        selectedQualityLabel = null
        qualityMenuExpanded = false
        exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
            .buildUpon()
            .clearOverridesOfType(C.TRACK_TYPE_VIDEO)
            .build()
        if (!ep.isDirectStream) {
            exoPlayer.stop()
            exoPlayer.clearMediaItems()
            isPlaying = false
            isBuffering = false
            playbackError = "当前线路为网页解析链接（非 .m3u8 / .mp4 直链），请切换其他直链线路播放。"
            return@LaunchedEffect
        }

        isBuffering = true
        val mediaItem = MediaItem.fromUri(ep.url)
        val mediaSource = if (ep.url.contains(".m3u8", ignoreCase = true)) {
            hlsMediaSourceFactory.createMediaSource(mediaItem)
        } else {
            defaultMediaSourceFactory.createMediaSource(mediaItem)
        }
        exoPlayer.setMediaSource(mediaSource)
        exoPlayer.prepare()
        if (pendingSeekMs > 2_000L) {
            exoPlayer.seekTo(pendingSeekMs)
        }
        pendingSeekMs = 0L
        exoPlayer.playWhenReady = true
    }

    // 下一集静默预热：当前集稳定起播 3 秒后，后台将下一集首段切片预写入 256MB 本地缓存，实现切集/连播秒开
    val nextEpisode = episodes.getOrNull(safeEpisodeIndex + 1)
    LaunchedEffect(isPlaying, isBuffering, playbackError, nextEpisode?.url) {
        val next = nextEpisode ?: return@LaunchedEffect
        if (!isPlaying || isBuffering || playbackError != null || !next.isDirectStream) {
            return@LaunchedEffect
        }
        delay(3_000L)
        PlayerCache.prefetchEpisode(context, next.url)
    }

    DisposableEffect(exoPlayer) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                when (playbackState) {
                    Player.STATE_BUFFERING -> isBuffering = true
                    Player.STATE_READY -> {
                        isBuffering = false
                        playbackError = null
                        durationMs = exoPlayer.duration.coerceAtLeast(0L)
                    }
                    Player.STATE_ENDED -> {
                        isBuffering = false
                        persistNow()
                        if (latestSettings.autoPlayNext && latestEpisodeIndex + 1 < latestEpisodesSize) {
                            episodeIndex = latestEpisodeIndex + 1
                            pendingSeekMs = 0L
                            viewModel.showToast("播放完毕，自动连播下一集")
                        }
                    }
                    Player.STATE_IDLE -> isBuffering = false
                }
            }

            override fun onVideoSizeChanged(videoSize: VideoSize) {
                val label = resolutionLabel(videoSize.width, videoSize.height)
                if (label.isNotEmpty()) {
                    currentResolutionLabel = label
                }
            }

            override fun onTracksChanged(tracks: Tracks) {
                qualityOptions = extractQualityOptions(tracks)
            }

            override fun onPlayerError(error: PlaybackException) {
                isBuffering = false
                isPlaying = false

                // 遇到直链节点超时/失效时，若存在尚未尝试的备用直链线路则自动无缝切换
                val failedIdx = latestRouteIndex
                val failedList = latestAutoFailedRoutes
                if (failedIdx !in failedList) {
                    failedList.add(failedIdx)
                }
                val routesNow = latestRoutes
                val fallbackIdx = routesNow.indices.firstOrNull { idx ->
                    val r = routesNow[idx]
                    idx != failedIdx && idx !in failedList && r.isDirectStream && r.episodes.isNotEmpty()
                } ?: -1
                if (fallbackIdx >= 0) {
                    val fallbackRoute = routesNow[fallbackIdx]
                    pendingSeekMs = exoPlayer.currentPosition.coerceAtLeast(0L)
                    routeIndex = fallbackIdx
                    if (episodeIndex >= fallbackRoute.episodes.size) {
                        episodeIndex = (fallbackRoute.episodes.size - 1).coerceAtLeast(0)
                    }
                    viewModel.showToast("当前线路异常，已自动切换至 ${fallbackRoute.name}")
                    return
                }

                val cause = error.cause
                playbackError = when (cause) {
                    is HttpDataSource.InvalidResponseCodeException ->
                        "视频源返回 HTTP ${cause.responseCode}（可能链接已失效或防盗链拦截），建议切换其他线路。"
                    is HttpDataSource.HttpDataSourceException ->
                        "视频流网络连接异常，请点击重试或切换其他线路。"
                    else ->
                        "播放失败（${error.errorCodeName}），请尝试切换线路或稍后重试。"
                }
            }
        }
        exoPlayer.addListener(listener)
        onDispose { exoPlayer.removeListener(listener) }
    }

    LaunchedEffect(selectedSpeed, isBoosted) {
        exoPlayer.setPlaybackSpeed(if (isBoosted) 2.5f else selectedSpeed)
    }

    LaunchedEffect(exoPlayer) {
        var tick = 0
        while (true) {
            delay(500L)
            if (!isDraggingSlider) {
                currentPositionMs = exoPlayer.currentPosition.coerceAtLeast(0L)
            }
            val dur = exoPlayer.duration
            if (dur > 0L) durationMs = dur

            tick++
            if (tick >= 10) {
                tick = 0
                if (latestVod != null && latestEpisode != null && playbackError == null) {
                    persistNow()
                }
            }
        }
    }

    LaunchedEffect(
        hudVisible,
        isPlaying,
        isLocked,
        episodeDrawerOpen,
        routeDrawerOpen,
        speedMenuExpanded,
        qualityMenuExpanded,
        moreMenuExpanded,
        playbackError
    ) {
        if (hudVisible && isPlaying && !isLocked &&
            !episodeDrawerOpen && !routeDrawerOpen &&
            !speedMenuExpanded && !qualityMenuExpanded &&
            !moreMenuExpanded && playbackError == null
        ) {
            delay(4_000L)
            hudVisible = false
        }
    }

    // 手机端：全屏切横屏，退出回竖屏；
    // 平板端（如 OPPO Pad 4 Pro 13.2 寸）：解除强制竖屏限制，自然跟随握持/支架/分屏方向，全屏仅切换沉浸式系统栏
    val isTabletDevice = spec.isTabletDevice
    LaunchedEffect(isFullscreen, isInPipMode, isTabletDevice) {
        if (isInPipMode) return@LaunchedEffect
        val window = activity?.window
        if (window != null) {
            val insetsController = WindowCompat.getInsetsController(window, view)
            insetsController.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            if (isFullscreen) {
                insetsController.hide(WindowInsetsCompat.Type.systemBars())
            } else {
                insetsController.show(WindowInsetsCompat.Type.systemBars())
            }
        }
        activity?.requestedOrientation = when {
            isTabletDevice -> ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            isFullscreen -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            else -> ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        }
    }

    DisposableEffect(lifecycleOwner, exoPlayer) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE) {
                persistNow()
                if (activity?.isInPictureInPictureMode != true) {
                    exoPlayer.pause()
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            persistNow()
            activity?.window?.let { win ->
                WindowCompat.getInsetsController(win, view)
                    .show(WindowInsetsCompat.Type.systemBars())
            }
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            exoPlayer.release()
        }
    }

    // 加载态 / 失败态
    if (isLoading && vod == null) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(BackgroundDark)
                .statusBarsPadding()
        ) {
            IconButton(
                onClick = onBack,
                modifier = Modifier
                    .padding(16.dp)
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(CardSurfaceDark)
            ) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "返回", tint = TextPrimary)
            }
            Column(
                modifier = Modifier.align(Alignment.Center),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                CircularProgressIndicator(color = ElectricViolet)
                Text("正在解析影片详情与直链线路...", color = TextMuted, fontSize = 13.sp)
            }
        }
        return
    }

    if (vod == null) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(BackgroundDark)
                .statusBarsPadding()
        ) {
            IconButton(
                onClick = onBack,
                modifier = Modifier
                    .padding(16.dp)
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(CardSurfaceDark)
            ) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "返回", tint = TextPrimary)
            }
            Column(
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(horizontal = 32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Icon(Icons.Rounded.ErrorOutline, contentDescription = null, tint = StatusError, modifier = Modifier.size(36.dp))
                Text(
                    text = detailError ?: "未能获取到影片详情",
                    color = TextPrimary,
                    fontSize = 14.sp,
                    textAlign = TextAlign.Center
                )
                Button(
                    onClick = { viewModel.loadDetail(sourceId, vodId, forceRefresh = true) },
                    colors = ButtonDefaults.buttonColors(containerColor = ElectricViolet, contentColor = OnPrimaryDark),
                    shape = CircleShape
                ) {
                    Text("重新加载", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
        return
    }

    val currentVod = vod!!
    val isFav = remember(favorites, currentVod.sourceId, currentVod.vodId) {
        favorites.any { it.sourceId == currentVod.sourceId && it.vodId == currentVod.vodId }
    }

    val displayPosMs = if (isDraggingSlider) sliderDragPositionMs else currentPositionMs
    val showControls = !isInPipMode && hudVisible && !isLocked && !isBoosted
    val showTopBar = !isInPipMode && !isLocked && !isBoosted && (hudVisible || playbackError != null || isBuffering)
    val streamBadge = remember(currentEpisode?.url) {
        val lower = currentEpisode?.url?.lowercase().orEmpty()
        when {
            lower.contains(".m3u8") -> "HLS"
            lower.contains(".mp4") -> "MP4"
            else -> null
        }
    }

    // 复用同一份播放器视口（保证切换双栏 / 竖屏 / 全屏时统一体验，且 release 安全解绑 Surface）
    val playerViewportContent: @Composable (Modifier) -> Unit = { viewportMod ->
        Box(modifier = viewportMod.background(Color.Black)) {
            AndroidView(
                factory = { ctx ->
                    PlayerView(ctx).apply {
                        player = exoPlayer
                        useController = false
                        keepScreenOn = true
                    }
                },
                update = { pv ->
                    if (pv.player !== exoPlayer) pv.player = exoPlayer
                },
                onRelease = { pv ->
                    pv.player = null
                },
                modifier = Modifier.fillMaxSize()
            )

            // 手势层：单击显隐 HUD，长按触发 2.5x 倍速快进
            if (!isInPipMode) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(isLocked, currentEpisode?.url, playbackError) {
                            detectTapGestures(
                                onTap = {
                                    if (isLocked) {
                                        hudVisible = !hudVisible
                                    } else {
                                        hudVisible = !hudVisible
                                        speedMenuExpanded = false
                                        qualityMenuExpanded = false
                                        moreMenuExpanded = false
                                    }
                                },
                                onLongPress = {
                                    if (!isLocked && currentEpisode?.isDirectStream == true && playbackError == null) {
                                        isBoosted = true
                                    }
                                },
                                onPress = {
                                    tryAwaitRelease()
                                    isBoosted = false
                                }
                            )
                        }
                )
            }

            if (!isInPipMode && (showTopBar || isBoosted)) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(if (isFullscreen) 112.dp else 68.dp)
                        .align(Alignment.TopCenter)
                        .background(
                            Brush.verticalGradient(
                                listOf(BackgroundDark.copy(alpha = 0.88f), Color.Transparent)
                            )
                        )
                )
            }
            if (!isInPipMode && showControls) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(if (isFullscreen) 144.dp else 80.dp)
                        .align(Alignment.BottomCenter)
                        .background(
                            Brush.verticalGradient(
                                listOf(Color.Transparent, BackgroundDark.copy(alpha = 0.92f))
                            )
                        )
                )
            }

            // 长按 2.5x 倍速快进胶囊
            if (!isInPipMode && isBoosted) {
                Surface(
                    shape = CircleShape,
                    color = CardSurfaceDark.copy(alpha = 0.84f),
                    border = BorderStroke(1.dp, ElectricViolet.copy(alpha = 0.65f)),
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = if (isFullscreen) 42.dp else 14.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(Icons.Rounded.Bolt, contentDescription = null, tint = AuroraCyan, modifier = Modifier.size(16.dp))
                        Icon(Icons.Rounded.FastForward, contentDescription = null, tint = ElectricViolet, modifier = Modifier.size(16.dp))
                        Text(
                            text = "2.5x 倍速快进中",
                            color = TextPrimary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }

            // 全屏左侧防误触锁屏按钮
            if (!isInPipMode && isFullscreen && (hudVisible || isLocked)) {
                Surface(
                    shape = CircleShape,
                    color = if (isLocked) ElectricViolet.copy(alpha = 0.92f) else CardSurfaceDark.copy(alpha = 0.78f),
                    border = BorderStroke(1.dp, if (isLocked) ElectricViolet else BorderDark),
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .padding(start = if (spec.isWideWindow) 32.dp else 24.dp)
                        .size(46.dp)
                        .clip(CircleShape)
                        .clickable {
                            isLocked = !isLocked
                            if (isLocked) {
                                episodeDrawerOpen = false
                                routeDrawerOpen = false
                                speedMenuExpanded = false
                                qualityMenuExpanded = false
                                moreMenuExpanded = false
                            } else {
                                hudVisible = true
                            }
                        }
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = if (isLocked) Icons.Rounded.Lock else Icons.Rounded.LockOpen,
                            contentDescription = if (isLocked) "解锁屏幕" else "锁定屏幕",
                            tint = if (isLocked) OnPrimaryDark else TextPrimary,
                            modifier = Modifier.size(21.dp)
                        )
                    }
                }
            }

            // 顶部 HUD 控制栏
            if (showTopBar) {
                val hudHPad = when {
                    isFullscreen && spec.isWideWindow -> 32.dp
                    isFullscreen -> 24.dp
                    else -> 12.dp
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.TopCenter)
                        .padding(
                            horizontal = hudHPad,
                            vertical = if (isFullscreen) 18.dp else 10.dp
                        ),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = CardSurfaceDark.copy(alpha = 0.72f),
                            border = BorderStroke(1.dp, BorderDark.copy(alpha = 0.8f)),
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .clickable {
                                    if (isFullscreen) {
                                        isFullscreen = false
                                        episodeDrawerOpen = false
                                        routeDrawerOpen = false
                                        isLocked = false
                                    } else {
                                        persistNow()
                                        onBack()
                                    }
                                }
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    Icons.AutoMirrored.Rounded.ArrowBack,
                                    contentDescription = if (isFullscreen) "退出全屏" else "返回",
                                    tint = TextPrimary,
                                    modifier = Modifier.size(19.dp)
                                )
                            }
                        }

                        if (isFullscreen) {
                            val titleText = buildString {
                                append(currentVod.vodName)
                                currentEpisode?.let { append(" · ${it.title}") }
                                currentRoute?.let { append("（${it.name}）") }
                            }
                            Text(
                                text = titleText,
                                color = TextPrimary,
                                fontSize = if (spec.isWideWindow) 17.sp else 16.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (isFullscreen) {
                            Surface(
                                shape = CircleShape,
                                color = CardSurfaceDark.copy(alpha = 0.65f),
                                border = BorderStroke(1.dp, BorderDark.copy(alpha = 0.8f))
                            ) {
                                Text(
                                    text = clockText,
                                    color = TextPrimary,
                                    fontSize = 12.sp,
                                    fontFamily = FontFamily.Monospace,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                )
                            }
                        }

                        val qualityBadgeText = selectedQualityLabel
                            ?: currentResolutionLabel.ifBlank { streamBadge.orEmpty() }
                        val hasMultiQuality = qualityOptions.size >= 2
                        if (qualityBadgeText.isNotBlank()) {
                            Box {
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = CardSurfaceDark.copy(alpha = 0.75f),
                                    border = BorderStroke(
                                        1.dp,
                                        if (hasMultiQuality) AuroraCyan.copy(alpha = 0.45f)
                                        else BorderDark.copy(alpha = 0.7f)
                                    ),
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .then(
                                            if (hasMultiQuality) {
                                                Modifier.clickable { qualityMenuExpanded = true }
                                            } else Modifier
                                        )
                                ) {
                                    Row(
                                        modifier = Modifier.padding(
                                            start = 7.dp,
                                            end = if (hasMultiQuality) 4.dp else 7.dp,
                                            top = 3.dp,
                                            bottom = 3.dp
                                        ),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = qualityBadgeText,
                                            color = AuroraCyan,
                                            fontSize = 11.sp,
                                            fontFamily = FontFamily.Monospace,
                                            fontWeight = FontWeight.Medium
                                        )
                                        if (hasMultiQuality) {
                                            Icon(
                                                imageVector = Icons.Rounded.ArrowDropDown,
                                                contentDescription = "切换清晰度",
                                                tint = AuroraCyan,
                                                modifier = Modifier.size(14.dp)
                                            )
                                        }
                                    }
                                }

                                if (hasMultiQuality) {
                                    QualityDropdown(
                                        expanded = qualityMenuExpanded,
                                        options = qualityOptions,
                                        selectedLabel = selectedQualityLabel,
                                        currentActiveLabel = currentResolutionLabel,
                                        onDismiss = { qualityMenuExpanded = false },
                                        onSelectAuto = {
                                            selectedQualityLabel = null
                                            exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                                                .buildUpon()
                                                .clearOverridesOfType(C.TRACK_TYPE_VIDEO)
                                                .build()
                                            qualityMenuExpanded = false
                                            viewModel.showToast("已切换清晰度：自动")
                                        },
                                        onSelectOption = { opt ->
                                            selectedQualityLabel = opt.label
                                            exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                                                .buildUpon()
                                                .setOverrideForType(
                                                    TrackSelectionOverride(
                                                        opt.group.mediaTrackGroup,
                                                        listOf(opt.trackIndex)
                                                    )
                                                )
                                                .build()
                                            qualityMenuExpanded = false
                                            viewModel.showToast("已切换清晰度：${opt.label}")
                                        }
                                    )
                                }
                            }
                        }

                        if (!isFullscreen) {
                            Box {
                                Surface(
                                    shape = CircleShape,
                                    color = CardSurfaceDark.copy(alpha = 0.72f),
                                    border = BorderStroke(1.dp, BorderDark.copy(alpha = 0.8f)),
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .clickable { speedMenuExpanded = true }
                                ) {
                                    Text(
                                        text = "${formatSpeed(selectedSpeed)}x",
                                        color = TextPrimary,
                                        fontSize = 12.sp,
                                        fontFamily = FontFamily.Monospace,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                    )
                                }
                                SpeedDropdown(
                                    expanded = speedMenuExpanded,
                                    selectedSpeed = selectedSpeed,
                                    onDismiss = { speedMenuExpanded = false },
                                    onSelect = { sp ->
                                        selectedSpeed = sp
                                        speedMenuExpanded = false
                                        viewModel.showToast("已切换倍速：${formatSpeed(sp)}x")
                                    }
                                )
                            }
                        }

                        if (isFullscreen) {
                            Surface(
                                shape = CircleShape,
                                color = CardSurfaceDark.copy(alpha = 0.72f),
                                border = BorderStroke(1.dp, BorderDark.copy(alpha = 0.8f)),
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(CircleShape)
                                    .clickable { onEnterPip() }
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        Icons.Rounded.PictureInPictureAlt,
                                        contentDescription = "画中画模式",
                                        tint = TextPrimary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }

                            Box {
                                Surface(
                                    shape = CircleShape,
                                    color = CardSurfaceDark.copy(alpha = 0.72f),
                                    border = BorderStroke(1.dp, BorderDark.copy(alpha = 0.8f)),
                                    modifier = Modifier
                                        .size(38.dp)
                                        .clip(CircleShape)
                                        .clickable { moreMenuExpanded = !moreMenuExpanded }
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            Icons.Rounded.MoreVert,
                                            contentDescription = "更多设置",
                                            tint = TextPrimary,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }

                                DropdownMenu(
                                    expanded = moreMenuExpanded,
                                    onDismissRequest = { moreMenuExpanded = false },
                                    modifier = Modifier.background(CardSurfaceHigh)
                                ) {
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                text = "M3U8 广告过滤：${if (settings.adFilterEnabled) "已开启" else "已关闭"}",
                                                color = if (settings.adFilterEnabled) StatusOnline else TextMuted,
                                                fontSize = 12.sp
                                            )
                                        },
                                        onClick = {
                                            viewModel.updateSettings { it.copy(adFilterEnabled = !it.adFilterEnabled) }
                                            moreMenuExpanded = false
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                text = "自动连播下一集：${if (settings.autoPlayNext) "已开启" else "已关闭"}",
                                                color = if (settings.autoPlayNext) AuroraCyan else TextMuted,
                                                fontSize = 12.sp
                                            )
                                        },
                                        onClick = {
                                            viewModel.updateSettings { it.copy(autoPlayNext = !it.autoPlayNext) }
                                            moreMenuExpanded = false
                                        }
                                    )
                                }
                            }
                        } else {
                            Surface(
                                shape = CircleShape,
                                color = CardSurfaceDark.copy(alpha = 0.72f),
                                border = BorderStroke(1.dp, BorderDark.copy(alpha = 0.8f)),
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(CircleShape)
                                    .clickable { isFullscreen = true }
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        Icons.Rounded.Fullscreen,
                                        contentDescription = "全屏切换",
                                        tint = TextPrimary,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // 中央状态层
            if (!isInPipMode) {
                Box(modifier = Modifier.align(Alignment.Center)) {
                    when {
                        playbackError != null -> {
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = CardSurfaceDark.copy(alpha = 0.92f),
                                border = BorderStroke(1.dp, StatusError.copy(alpha = 0.45f)),
                                modifier = Modifier
                                    .widthIn(max = 320.dp)
                                    .padding(horizontal = 16.dp)
                            ) {
                                Column(
                                    modifier = Modifier.padding(14.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        Icons.Rounded.ErrorOutline,
                                        contentDescription = null,
                                        tint = StatusError,
                                        modifier = Modifier.size(24.dp)
                                    )
                                    Text(
                                        text = playbackError.orEmpty(),
                                        color = TextPrimary,
                                        fontSize = 12.sp,
                                        textAlign = TextAlign.Center,
                                        lineHeight = 17.sp
                                    )
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        if (currentEpisode?.isDirectStream == true) {
                                            Surface(
                                                shape = CircleShape,
                                                color = CardSurfaceHigh,
                                                border = BorderStroke(1.dp, BorderDark),
                                                modifier = Modifier
                                                    .clip(CircleShape)
                                                    .clickable { retryCounter++ }
                                            ) {
                                                Text(
                                                    text = "重试",
                                                    color = TextPrimary,
                                                    fontSize = 12.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                                                )
                                            }
                                        }
                                        if (currentRoutes.size > 1) {
                                            Surface(
                                                shape = CircleShape,
                                                color = ElectricViolet,
                                                modifier = Modifier
                                                    .clip(CircleShape)
                                                    .clickable {
                                                        selectRoute((safeRouteIndex + 1) % currentRoutes.size)
                                                    }
                                            ) {
                                                Text(
                                                    text = "切换下一线路",
                                                    color = OnPrimaryDark,
                                                    fontSize = 12.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        isBuffering -> {
                            CircularProgressIndicator(
                                color = ElectricViolet,
                                strokeWidth = 3.dp,
                                modifier = Modifier.size(38.dp)
                            )
                        }

                        showControls && !isFullscreen -> {
                            Surface(
                                shape = CircleShape,
                                color = BackgroundDark.copy(alpha = 0.72f),
                                border = BorderStroke(1.dp, BorderDark),
                                modifier = Modifier
                                    .size(50.dp)
                                    .clip(CircleShape)
                                    .clickable {
                                        if (exoPlayer.isPlaying) exoPlayer.pause() else exoPlayer.play()
                                    }
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                        contentDescription = if (isPlaying) "暂停" else "播放",
                                        tint = TextPrimary,
                                        modifier = Modifier.size(28.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // 底部控制栏
            if (showControls && playbackError == null) {
                val bottomHPad = when {
                    isFullscreen && spec.isWideWindow -> 32.dp
                    isFullscreen -> 24.dp
                    else -> 12.dp
                }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.BottomCenter)
                        .padding(
                            horizontal = bottomHPad,
                            vertical = if (isFullscreen) 18.dp else 8.dp
                        ),
                    verticalArrangement = Arrangement.spacedBy(if (isFullscreen) 8.dp else 2.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = formatTimeMs(displayPosMs, forceHours = isFullscreen),
                            color = TextPrimary,
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace
                        )
                        val sliderFraction = if (durationMs > 0L) {
                            (displayPosMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
                        } else 0f
                        SlimVideoSeekBar(
                            fraction = sliderFraction,
                            onScrubChange = { frac ->
                                isDraggingSlider = true
                                sliderDragPositionMs = (frac * durationMs).toLong()
                            },
                            onScrubEnd = { frac ->
                                if (durationMs > 0L) {
                                    val target = (frac * durationMs).toLong()
                                    exoPlayer.seekTo(target)
                                    currentPositionMs = target
                                }
                                isDraggingSlider = false
                            },
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = if (durationMs > 0L) formatTimeMs(durationMs, forceHours = isFullscreen) else "--:--",
                            color = TextMuted,
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace
                        )
                    }

                    if (isFullscreen) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Surface(
                                    shape = CircleShape,
                                    color = CardSurfaceDark.copy(alpha = 0.78f),
                                    border = BorderStroke(1.dp, BorderDark),
                                    modifier = Modifier
                                        .size(42.dp)
                                        .clip(CircleShape)
                                        .clickable {
                                            if (exoPlayer.isPlaying) exoPlayer.pause() else exoPlayer.play()
                                        }
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                            contentDescription = if (isPlaying) "暂停" else "播放",
                                            tint = TextPrimary,
                                            modifier = Modifier.size(22.dp)
                                        )
                                    }
                                }

                                if (episodes.size > 1) {
                                    Surface(
                                        shape = CircleShape,
                                        color = CardSurfaceDark.copy(alpha = 0.75f),
                                        border = BorderStroke(1.dp, BorderDark),
                                        modifier = Modifier
                                            .size(42.dp)
                                            .clip(CircleShape)
                                            .clickable {
                                                if (safeEpisodeIndex + 1 < episodes.size) {
                                                    selectEpisode(safeEpisodeIndex + 1, 0L)
                                                    viewModel.showToast("即将播放：${episodes[safeEpisodeIndex + 1].title}")
                                                } else {
                                                    viewModel.showToast("已经是最后一集了")
                                                }
                                            }
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(
                                                Icons.Rounded.SkipNext,
                                                contentDescription = "下一集",
                                                tint = TextPrimary,
                                                modifier = Modifier.size(22.dp)
                                            )
                                        }
                                    }
                                }
                            }

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                HudPillButton(text = "跳过片头", onClick = { skipIntro() })

                                if (currentRoutes.isNotEmpty()) {
                                    HudPillButton(
                                        text = "线路(${currentRoutes.size})",
                                        onClick = {
                                            routeDrawerOpen = !routeDrawerOpen
                                            episodeDrawerOpen = false
                                        }
                                    )
                                }

                                Box {
                                    HudPillButton(
                                        text = "倍速 ${formatSpeed(selectedSpeed)}x",
                                        onClick = { speedMenuExpanded = true }
                                    )
                                    SpeedDropdown(
                                        expanded = speedMenuExpanded,
                                        selectedSpeed = selectedSpeed,
                                        onDismiss = { speedMenuExpanded = false },
                                        onSelect = { sp ->
                                            selectedSpeed = sp
                                            speedMenuExpanded = false
                                            viewModel.showToast("已切换倍速：${formatSpeed(sp)}x")
                                        }
                                    )
                                }

                                if (episodes.isNotEmpty()) {
                                    HudPillButton(
                                        text = "选集",
                                        onClick = {
                                            episodeDrawerOpen = !episodeDrawerOpen
                                            routeDrawerOpen = false
                                        }
                                    )
                                }

                                Surface(
                                    shape = CircleShape,
                                    color = CardSurfaceDark.copy(alpha = 0.78f),
                                    border = BorderStroke(1.dp, BorderDark),
                                    modifier = Modifier
                                        .size(38.dp)
                                        .clip(CircleShape)
                                        .clickable {
                                            isFullscreen = false
                                            episodeDrawerOpen = false
                                            routeDrawerOpen = false
                                            isLocked = false
                                        }
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            Icons.Rounded.FullscreenExit,
                                            contentDescription = "全屏切换",
                                            tint = TextPrimary,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 全屏右侧半透明选集抽屉（大平板自动拓宽为 4 列）
            if (!isInPipMode && isFullscreen && episodeDrawerOpen) {
                val drawerCols = if (spec.isWideWindow) 4 else 3
                val drawerWidth = if (spec.isWideWindow) 360.dp else 290.dp
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = CardSurfaceDark.copy(alpha = 0.92f),
                    border = BorderStroke(1.dp, BorderDark),
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .padding(16.dp)
                        .width(drawerWidth)
                        .fillMaxHeight()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "选集 · ${currentVod.vodName}",
                                color = TextPrimary,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Surface(
                                shape = CircleShape,
                                color = CardSurfaceHigh,
                                modifier = Modifier
                                    .size(30.dp)
                                    .clip(CircleShape)
                                    .clickable { episodeDrawerOpen = false }
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(Icons.Rounded.Close, contentDescription = "关闭选集抽屉", tint = TextMuted, modifier = Modifier.size(16.dp))
                                }
                            }
                        }

                        val orderedIndices = if (reverseOrder) episodes.indices.reversed().toList() else episodes.indices.toList()
                        LazyVerticalGrid(
                            columns = GridCells.Fixed(drawerCols),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            items(orderedIndices, key = { "drawer_ep_$it" }) { realIdx ->
                                val ep = episodes[realIdx]
                                val active = realIdx == safeEpisodeIndex
                                EpisodeChip(
                                    title = ep.title,
                                    active = active,
                                    showPlayingIcon = false,
                                    onClick = { selectEpisode(realIdx, 0L) }
                                )
                            }
                        }
                    }
                }
            }

            // 全屏右侧半透明线路抽屉
            if (!isInPipMode && isFullscreen && routeDrawerOpen) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = CardSurfaceDark.copy(alpha = 0.92f),
                    border = BorderStroke(1.dp, BorderDark),
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .padding(16.dp)
                        .width(if (spec.isWideWindow) 320.dp else 270.dp)
                        .fillMaxHeight()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "切换播放线路",
                                color = TextPrimary,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            Surface(
                                shape = CircleShape,
                                color = CardSurfaceHigh,
                                modifier = Modifier
                                    .size(30.dp)
                                    .clip(CircleShape)
                                    .clickable { routeDrawerOpen = false }
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(Icons.Rounded.Close, contentDescription = "关闭线路抽屉", tint = TextMuted, modifier = Modifier.size(16.dp))
                                }
                            }
                        }

                        LazyColumn(
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            itemsIndexed(currentRoutes) { idx, route ->
                                RouteDrawerItem(
                                    route = route,
                                    selected = idx == safeRouteIndex,
                                    onClick = { selectRoute(idx) }
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    // 根据全屏 / 画中画 / 平板横屏双栏 / 手机与竖屏单栏自适应排版
    when {
        isFullscreen || isInPipMode -> {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black)
            ) {
                playerViewportContent(Modifier.fillMaxSize())
            }
        }

        spec.useDetailTwoPane -> {
            // OPPO Pad 4 Pro 13.2 寸横屏等宽屏平板：左 62% 播放器+片名简介 | 右 38% 线路+独立可滚选集网格
            val sideEpisodeCols = if (spec.widthClass == ScreenWidthClass.Large) 4 else 3
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(BackgroundDark)
                    .statusBarsPadding()
                    .navigationBarsPadding(),
                contentAlignment = Alignment.TopCenter
            ) {
                Row(
                    modifier = Modifier
                        .widthIn(max = 1440.dp)
                        .fillMaxSize()
                        .padding(horizontal = spec.horizontalPadding, vertical = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(24.dp)
                ) {
                    // 左栏：16:9 圆角内嵌播放器 + 影片信息 + 简介
                    Column(
                        modifier = Modifier
                            .weight(1.62f)
                            .fillMaxHeight()
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = Color.Black,
                            border = BorderStroke(1.dp, BorderDark),
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(16f / 9f)
                        ) {
                            playerViewportContent(Modifier.fillMaxSize())
                        }

                        VodInfoAndSynopsis(
                            vod = currentVod,
                            isFav = isFav,
                            synopsisExpanded = synopsisExpanded,
                            onToggleSynopsis = { synopsisExpanded = !synopsisExpanded },
                            onToggleFavorite = { viewModel.toggleFavorite(currentVod) },
                            onSkipIntro = { skipIntro() }
                        )
                    }

                    // 右栏：线路切换 + 独立滚动选集面板（边看边选集，播放器始终停驻视野内）
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = CardSurfaceDark.copy(alpha = 0.6f),
                        border = BorderStroke(1.dp, BorderDark),
                        modifier = Modifier
                            .weight(1.0f)
                            .fillMaxHeight()
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(16.dp)
                        ) {
                            RouteSelectorSection(
                                routes = currentRoutes,
                                activeRouteIndex = safeRouteIndex,
                                onSelectRoute = { selectRoute(it) }
                            )

                            HorizontalDivider(color = BorderDark.copy(alpha = 0.8f))

                            EpisodeHeaderRow(
                                episodeCount = episodes.size,
                                reverseOrder = reverseOrder,
                                onToggleOrder = { reverseOrder = !reverseOrder }
                            )

                            val displayIndices = remember(episodes.size, reverseOrder) {
                                if (reverseOrder) episodes.indices.reversed().toList()
                                else episodes.indices.toList()
                            }
                            LazyVerticalGrid(
                                columns = GridCells.Fixed(sideEpisodeCols),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                items(displayIndices, key = { "side_ep_$it" }) { realIdx ->
                                    val ep = episodes[realIdx]
                                    EpisodeChip(
                                        title = ep.title,
                                        active = realIdx == safeEpisodeIndex,
                                        showPlayingIcon = true,
                                        onClick = { selectEpisode(realIdx, 0L) }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        else -> {
            // 手机竖屏 & 13.2 寸平板竖屏单栏：平板竖屏自动居中限宽并扩展选集列数至 6~8 列
            val isMediumOrWider = spec.widthClass != ScreenWidthClass.Compact
            val episodeColumns = when (spec.widthClass) {
                ScreenWidthClass.Compact -> 5
                ScreenWidthClass.Medium -> 6
                ScreenWidthClass.Expanded, ScreenWidthClass.Large -> 8
            }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(BackgroundDark)
                    .statusBarsPadding(),
                contentAlignment = Alignment.TopCenter
            ) {
                Column(
                    modifier = if (isMediumOrWider) {
                        Modifier.widthIn(max = 940.dp).fillMaxSize()
                    } else {
                        Modifier.fillMaxSize()
                    }
                ) {
                    if (isMediumOrWider) {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = Color.Black,
                            border = BorderStroke(1.dp, BorderDark),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = spec.horizontalPadding, vertical = 12.dp)
                                .aspectRatio(16f / 9f)
                        ) {
                            playerViewportContent(Modifier.fillMaxSize())
                        }
                    } else {
                        playerViewportContent(
                            Modifier
                                .fillMaxWidth()
                                .aspectRatio(16f / 9f)
                        )
                    }

                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(
                                horizontal = if (isMediumOrWider) spec.horizontalPadding else 16.dp,
                                vertical = 16.dp
                            )
                            .navigationBarsPadding(),
                        verticalArrangement = Arrangement.spacedBy(18.dp)
                    ) {
                        VodInfoAndSynopsis(
                            vod = currentVod,
                            isFav = isFav,
                            synopsisExpanded = synopsisExpanded,
                            onToggleSynopsis = { synopsisExpanded = !synopsisExpanded },
                            onToggleFavorite = { viewModel.toggleFavorite(currentVod) },
                            onSkipIntro = { skipIntro() }
                        )

                        RouteSelectorSection(
                            routes = currentRoutes,
                            activeRouteIndex = safeRouteIndex,
                            onSelectRoute = { selectRoute(it) }
                        )

                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            EpisodeHeaderRow(
                                episodeCount = episodes.size,
                                reverseOrder = reverseOrder,
                                onToggleOrder = { reverseOrder = !reverseOrder }
                            )

                            val displayList = if (reverseOrder) {
                                episodes.indices.reversed().toList()
                            } else {
                                episodes.indices.toList()
                            }
                            val rows = (displayList.size + episodeColumns - 1) / episodeColumns
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                for (r in 0 until rows) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        for (c in 0 until episodeColumns) {
                                            val pos = r * episodeColumns + c
                                            if (pos < displayList.size) {
                                                val realIdx = displayList[pos]
                                                val ep = episodes[realIdx]
                                                EpisodeChip(
                                                    title = ep.title,
                                                    active = realIdx == safeEpisodeIndex,
                                                    showPlayingIcon = true,
                                                    onClick = { selectEpisode(realIdx, 0L) },
                                                    modifier = Modifier.weight(1f)
                                                )
                                            } else {
                                                Spacer(Modifier.weight(1f))
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun VodInfoAndSynopsis(
    vod: VodItem,
    isFav: Boolean,
    synopsisExpanded: Boolean,
    onToggleSynopsis: () -> Unit,
    onToggleFavorite: () -> Unit,
    onSkipIntro: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 10.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = vod.vodName,
                    color = TextPrimary,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold
                )
                val validScore = normalizeScore(vod.vodScore)
                val meta = listOfNotNull(
                    validScore.takeIf { it.isNotBlank() }?.let { "$it 分" },
                    vod.vodYear.takeIf { it.isNotBlank() },
                    vod.vodArea.takeIf { it.isNotBlank() },
                    vod.typeName.takeIf { it.isNotBlank() },
                    "来源：${vod.sourceName}"
                ).joinToString(" · ")
                if (meta.isNotBlank()) {
                    Text(text = meta, color = TextMuted, fontSize = 12.sp)
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Surface(
                    shape = CircleShape,
                    color = if (isFav) StatusWarning.copy(alpha = 0.16f) else CardSurfaceDark,
                    border = BorderStroke(
                        1.dp,
                        if (isFav) StatusWarning.copy(alpha = 0.45f) else BorderDark
                    ),
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .clickable(onClick = onToggleFavorite)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = if (isFav) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                            contentDescription = if (isFav) "已收藏" else "收藏",
                            tint = if (isFav) StatusWarning else TextMuted,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                }

                Surface(
                    shape = CircleShape,
                    color = CardSurfaceDark,
                    border = BorderStroke(1.dp, BorderDark),
                    modifier = Modifier
                        .clip(CircleShape)
                        .clickable(onClick = onSkipIntro)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 11.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            Icons.Rounded.FastForward,
                            contentDescription = null,
                            tint = AuroraCyan,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = "跳过片头",
                            color = TextPrimary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }

        val hasCast = vod.vodDirector.isNotBlank() || vod.vodActor.isNotBlank()
        val synopsisText = vod.vodContent.ifBlank { "暂无简介信息。" }
        val canExpand = synopsisText.length > 52 || hasCast
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = CardSurfaceDark,
            border = BorderStroke(1.dp, BorderDark),
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .clickable(enabled = canExpand, onClick = onToggleSynopsis)
        ) {
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("剧情简介", color = TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    if (canExpand) {
                        Text(
                            text = if (synopsisExpanded) "收起简介" else "展开更多",
                            color = ElectricViolet,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
                Text(
                    text = synopsisText,
                    color = TextMuted,
                    fontSize = 13.sp,
                    maxLines = if (synopsisExpanded) Int.MAX_VALUE else 2,
                    overflow = TextOverflow.Ellipsis,
                    lineHeight = 19.sp
                )
                if (synopsisExpanded && hasCast) {
                    HorizontalDivider(color = BorderDark.copy(alpha = 0.7f))
                    if (vod.vodDirector.isNotBlank()) {
                        Text("导演：${vod.vodDirector}", color = TextMuted, fontSize = 12.sp)
                    }
                    if (vod.vodActor.isNotBlank()) {
                        Text("主演：${vod.vodActor}", color = TextMuted, fontSize = 12.sp)
                    }
                }
            }
        }
    }
}

@Composable
private fun RouteSelectorSection(
    routes: List<PlayRoute>,
    activeRouteIndex: Int,
    onSelectRoute: (Int) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("切换线路", color = TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            Text("已优先排列直链节点", color = TextMuted, fontSize = 11.sp)
        }
        if (routes.isEmpty()) {
            Text("未解析到可用播放线路", color = TextMuted, fontSize = 12.sp)
        } else {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                itemsIndexed(routes) { idx, route ->
                    val selected = idx == activeRouteIndex
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = if (selected) ElectricViolet.copy(alpha = 0.2f) else CardSurfaceDark,
                        border = BorderStroke(1.dp, if (selected) ElectricViolet else BorderDark),
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { onSelectRoute(idx) }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(if (route.isDirectStream) StatusOnline else StatusWarning)
                            )
                            Text(
                                text = route.name + if (route.isDirectStream) " · 直链" else " · 网页",
                                color = if (selected) TextPrimary else TextMuted,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EpisodeHeaderRow(
    episodeCount: Int,
    reverseOrder: Boolean,
    onToggleOrder: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = "选集（共 $episodeCount 集）",
            color = TextPrimary,
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold
        )
        Surface(
            shape = CircleShape,
            color = CardSurfaceDark,
            border = BorderStroke(1.dp, BorderDark),
            modifier = Modifier
                .clip(CircleShape)
                .clickable(onClick = onToggleOrder)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Icon(Icons.Rounded.SwapVert, contentDescription = null, tint = TextMuted, modifier = Modifier.size(14.dp))
                Text(
                    text = if (reverseOrder) "倒序" else "正序",
                    color = TextMuted,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}

@Composable
private fun EpisodeChip(
    title: String,
    active: Boolean,
    showPlayingIcon: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = if (active) ElectricViolet else CardSurfaceHigh.copy(alpha = 0.72f),
        border = if (active) null else BorderStroke(1.dp, BorderDark),
        modifier = modifier
            .height(42.dp)
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            if (active && showPlayingIcon) {
                Icon(
                    Icons.Rounded.GraphicEq,
                    contentDescription = null,
                    tint = OnPrimaryDark,
                    modifier = Modifier.size(13.dp)
                )
                Spacer(Modifier.width(2.dp))
            }
            Text(
                text = title,
                color = if (active) OnPrimaryDark else TextPrimary,
                fontSize = 11.sp,
                fontFamily = FontFamily.Monospace,
                fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun HudPillButton(text: String, onClick: () -> Unit) {
    Surface(
        shape = CircleShape,
        color = CardSurfaceDark.copy(alpha = 0.78f),
        border = BorderStroke(1.dp, BorderDark),
        modifier = Modifier
            .clip(CircleShape)
            .clickable(onClick = onClick)
    ) {
        Text(
            text = text,
            color = TextPrimary,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 13.dp, vertical = 8.dp)
        )
    }
}

@Composable
private fun QualityDropdown(
    expanded: Boolean,
    options: List<VideoQualityOption>,
    selectedLabel: String?,
    currentActiveLabel: String,
    onDismiss: () -> Unit,
    onSelectAuto: () -> Unit,
    onSelectOption: (VideoQualityOption) -> Unit
) {
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismiss,
        modifier = Modifier.background(CardSurfaceHigh)
    ) {
        val autoLabel = if (currentActiveLabel.isNotBlank()) "自动（$currentActiveLabel）" else "自动"
        DropdownMenuItem(
            text = {
                Text(
                    text = autoLabel,
                    color = if (selectedLabel == null) ElectricViolet else TextPrimary,
                    fontSize = 12.sp,
                    fontWeight = if (selectedLabel == null) FontWeight.Bold else FontWeight.Normal
                )
            },
            onClick = onSelectAuto
        )
        options.forEach { opt ->
            val active = selectedLabel == opt.label
            DropdownMenuItem(
                text = {
                    Text(
                        text = opt.label,
                        color = if (active) ElectricViolet else TextPrimary,
                        fontSize = 12.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = if (active) FontWeight.Bold else FontWeight.Normal
                    )
                },
                onClick = { onSelectOption(opt) }
            )
        }
    }
}

@Composable
private fun SpeedDropdown(
    expanded: Boolean,
    selectedSpeed: Float,
    onDismiss: () -> Unit,
    onSelect: (Float) -> Unit
) {
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismiss,
        modifier = Modifier.background(CardSurfaceHigh)
    ) {
        SPEED_OPTIONS.forEach { sp ->
            DropdownMenuItem(
                text = {
                    Text(
                        text = "${formatSpeed(sp)}x",
                        color = if (sp == selectedSpeed) ElectricViolet else TextPrimary,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = if (sp == selectedSpeed) FontWeight.Bold else FontWeight.Normal
                    )
                },
                onClick = { onSelect(sp) }
            )
        }
    }
}

@Composable
private fun RouteDrawerItem(
    route: PlayRoute,
    selected: Boolean,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = if (selected) ElectricViolet.copy(alpha = 0.2f) else CardSurfaceHigh,
        border = BorderStroke(1.dp, if (selected) ElectricViolet else BorderDark),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = route.name,
                    color = TextPrimary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${route.episodes.size} 集 · ${if (route.isDirectStream) "直链优先" else "网页解析"}",
                    color = TextMuted,
                    fontSize = 11.sp
                )
            }
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(if (route.isDirectStream) StatusOnline else StatusWarning)
            )
        }
    }
}

private fun formatSpeed(speed: Float): String {
    return if (speed % 1.0f == 0f) "%.1f".format(speed) else speed.toString()
}

@Composable
private fun SlimVideoSeekBar(
    fraction: Float,
    onScrubChange: (Float) -> Unit,
    onScrubEnd: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    val clamped = fraction.coerceIn(0f, 1f)
    var latestFrac by remember { mutableFloatStateOf(clamped) }
    LaunchedEffect(clamped) { latestFrac = clamped }

    BoxWithConstraints(
        modifier = modifier
            .height(24.dp)
            .pointerInput(Unit) {
                detectTapGestures { offset ->
                    val f = (offset.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                    onScrubEnd(f)
                }
            }
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragStart = { offset ->
                        val f = (offset.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                        latestFrac = f
                        onScrubChange(f)
                    },
                    onHorizontalDrag = { change, _ ->
                        change.consume()
                        val f = (change.position.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                        latestFrac = f
                        onScrubChange(f)
                    },
                    onDragEnd = { onScrubEnd(latestFrac) },
                    onDragCancel = { onScrubEnd(latestFrac) }
                )
            },
        contentAlignment = Alignment.CenterStart
    ) {
        val trackHeight = 4.dp
        val thumbSize = 12.dp
        val maxOffset = (maxWidth - thumbSize).coerceAtLeast(0.dp)

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(trackHeight)
                .clip(CircleShape)
                .background(SurfaceHighestDark.copy(alpha = 0.85f))
        )
        Box(
            modifier = Modifier
                .fillMaxWidth(clamped)
                .height(trackHeight)
                .clip(CircleShape)
                .background(ElectricViolet)
        )
        Box(
            modifier = Modifier
                .offset(x = maxOffset * clamped)
                .size(thumbSize)
                .clip(CircleShape)
                .background(ElectricViolet)
        )
    }
}
