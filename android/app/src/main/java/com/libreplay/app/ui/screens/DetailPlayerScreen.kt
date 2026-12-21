package com.libreplay.app.ui.screens

import android.app.Activity
import android.content.pm.ActivityInfo
import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.PlayerView
import com.libreplay.app.data.model.WatchHistoryEntry
import com.libreplay.app.ui.theme.*
import com.libreplay.app.ui.viewmodel.MainViewModel
import kotlinx.coroutines.delay

@OptIn(UnstableApi::class)
@Composable
fun DetailPlayerScreen(
    viewModel: MainViewModel,
    sourceId: String,
    vodId: String,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val activity = context as? Activity
    val lifecycleOwner = LocalLifecycleOwner.current

    LaunchedEffect(sourceId, vodId) {
        viewModel.loadDetail(sourceId, vodId)
    }

    val vod by viewModel.detailVod.collectAsState()
    val isLoading by viewModel.isDetailLoading.collectAsState()
    val savedHistory = remember(sourceId, vodId) { viewModel.getSavedProgress(sourceId, vodId) }

    var routeIndex by remember { mutableIntStateOf(savedHistory?.routeIndex ?: 0) }
    var episodeIndex by remember { mutableIntStateOf(savedHistory?.episodeIndex ?: 0) }
    var reverseOrder by remember { mutableStateOf(false) }
    var synopsisExpanded by remember { mutableStateOf(false) }
    var isFullscreen by remember { mutableStateOf(false) }
    var selectedSpeed by remember { mutableFloatStateOf(1.0f) }
    var isBoosted by remember { mutableStateOf(false) }
    var speedMenuExpanded by remember { mutableStateOf(false) }

    val currentRoutes = vod?.routes.orEmpty()
    val currentRoute = currentRoutes.getOrNull(routeIndex) ?: currentRoutes.firstOrNull()
    val episodes = currentRoute?.episodes.orEmpty()
    val currentEpisode = episodes.getOrNull(episodeIndex) ?: episodes.firstOrNull()

    // 初始化 Media3 ExoPlayer（自定义 Mobile UA 与 allowCrossProtocolRedirects = true）
    val exoPlayer = remember {
        val dataSourceFactory = DefaultHttpDataSource.Factory()
            .setAllowCrossProtocolRedirects(true)
            .setUserAgent(
                "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0 Mobile Safari/537.36"
            )
            .setConnectTimeoutMs(10_000)
            .setReadTimeoutMs(10_000)

        ExoPlayer.Builder(context)
            .setMediaSourceFactory(DefaultMediaSourceFactory(dataSourceFactory))
            .build()
    }

    // 切换集数 / 播放地址并恢复断点进度
    LaunchedEffect(currentEpisode?.url) {
        val ep = currentEpisode ?: return@LaunchedEffect
        exoPlayer.setMediaItem(MediaItem.fromUri(ep.url))
        exoPlayer.prepare()
        if (savedHistory != null &&
            savedHistory.episodeIndex == episodeIndex &&
            savedHistory.positionMs > 2_000L
        ) {
            exoPlayer.seekTo(savedHistory.positionMs)
        }
        exoPlayer.playWhenReady = true
    }

    // 监听播放完成 -> 自动连播下一集
    DisposableEffect(exoPlayer, episodes.size, episodeIndex) {
        val listener = object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_ENDED && episodeIndex + 1 < episodes.size) {
                    episodeIndex += 1
                }
            }
        }
        exoPlayer.addListener(listener)
        onDispose { exoPlayer.removeListener(listener) }
    }

    // 倍速同步（支持长按临时 2.5x）
    LaunchedEffect(selectedSpeed, isBoosted) {
        exoPlayer.setPlaybackSpeed(if (isBoosted) 2.5f else selectedSpeed)
    }

    // 每隔 5 秒自动保存播放进度
    LaunchedEffect(vod?.vodId, episodeIndex, routeIndex) {
        while (true) {
            delay(5_000L)
            val currentVod = vod ?: continue
            val ep = currentEpisode ?: continue
            val pos = exoPlayer.currentPosition.coerceAtLeast(0L)
            val dur = exoPlayer.duration.coerceAtLeast(0L)
            viewModel.saveWatchProgress(
                WatchHistoryEntry(
                    sourceId = currentVod.sourceId,
                    sourceName = currentVod.sourceName,
                    vodId = currentVod.vodId,
                    vodName = currentVod.vodName,
                    vodPic = currentVod.vodPic,
                    episodeIndex = episodeIndex,
                    episodeTitle = ep.title,
                    routeIndex = routeIndex,
                    positionMs = pos,
                    durationMs = dur
                )
            )
        }
    }

    // 生命周期安全：退后台暂停，退出释放 ExoPlayer 并恢复竖屏
    DisposableEffect(lifecycleOwner, exoPlayer) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE) {
                exoPlayer.pause()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            val currentVod = vod
            val ep = currentEpisode
            if (currentVod != null && ep != null) {
                viewModel.saveWatchProgress(
                    WatchHistoryEntry(
                        sourceId = currentVod.sourceId,
                        sourceName = currentVod.sourceName,
                        vodId = currentVod.vodId,
                        vodName = currentVod.vodName,
                        vodPic = currentVod.vodPic,
                        episodeIndex = episodeIndex,
                        episodeTitle = ep.title,
                        routeIndex = routeIndex,
                        positionMs = exoPlayer.currentPosition.coerceAtLeast(0L),
                        durationMs = exoPlayer.duration.coerceAtLeast(0L)
                    )
                )
            }
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            exoPlayer.release()
        }
    }

    // 切换横屏全屏
    LaunchedEffect(isFullscreen) {
        activity?.requestedOrientation = if (isFullscreen) {
            ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        } else {
            ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        }
    }

    if (isLoading || vod == null) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(BackgroundDark),
            contentAlignment = Alignment.Center
        ) {
            CircularProgressIndicator(color = ElectricViolet)
        }
        return
    }

    val currentVod = vod!!
    val isFav = viewModel.isFavorite(currentVod.sourceId, currentVod.vodId)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(BackgroundDark)
            .statusBarsPadding()
    ) {
        // 16:9 Media3 PlayerView 区域（支持长按 2.5x 倍速快进）
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .then(if (isFullscreen) Modifier.fillMaxHeight() else Modifier.aspectRatio(16f / 9f))
                .background(Color.Black)
                .pointerInput(Unit) {
                    detectTapGestures(
                        onLongPress = { isBoosted = true },
                        onPress = {
                            tryAwaitRelease()
                            isBoosted = false
                        }
                    )
                }
        ) {
            AndroidView(
                factory = { ctx ->
                    PlayerView(ctx).apply {
                        player = exoPlayer
                        useController = true
                    }
                },
                modifier = Modifier.fillMaxSize()
            )

            // 长按 2.5x 提示胶囊
            if (isBoosted) {
                Surface(
                    shape = CircleShape,
                    color = CardSurfaceDark.copy(alpha = 0.85f),
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = 12.dp)
                ) {
                    Text(
                        text = "2.5x 倍速快进中",
                        color = ElectricViolet,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                    )
                }
            }

            // 顶部悬浮返回与全屏/倍速按钮
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = {
                        if (isFullscreen) isFullscreen = false else onBack()
                    },
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(BackgroundDark.copy(alpha = 0.65f))
                ) {
                    Icon(
                        Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "返回",
                        tint = TextPrimary
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box {
                        Surface(
                            shape = CircleShape,
                            color = BackgroundDark.copy(alpha = 0.65f),
                            modifier = Modifier.clickable { speedMenuExpanded = true }
                        ) {
                            Text(
                                text = "${selectedSpeed}x",
                                color = TextPrimary,
                                fontSize = 12.sp,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                            )
                        }
                        DropdownMenu(
                            expanded = speedMenuExpanded,
                            onDismissRequest = { speedMenuExpanded = false },
                            modifier = Modifier.background(CardSurfaceHigh)
                        ) {
                            listOf(1.0f, 1.25f, 1.5f, 2.0f).forEach { sp ->
                                DropdownMenuItem(
                                    text = { Text("${sp}x", color = if (sp == selectedSpeed) ElectricViolet else TextPrimary) },
                                    onClick = {
                                        selectedSpeed = sp
                                        speedMenuExpanded = false
                                    }
                                )
                            }
                        }
                    }

                    IconButton(
                        onClick = { isFullscreen = !isFullscreen },
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(BackgroundDark.copy(alpha = 0.65f))
                    ) {
                        Icon(
                            if (isFullscreen) Icons.Rounded.FullscreenExit else Icons.Rounded.Fullscreen,
                            contentDescription = "全屏切换",
                            tint = TextPrimary
                        )
                    }
                }
            }
        }

        if (!isFullscreen) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp)
            ) {
                // 影片信息与收藏
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Top
                ) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = currentVod.vodName,
                            color = TextPrimary,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = listOf(currentVod.vodScore.takeIf { it.isNotBlank() }?.let { "${it}分" }, currentVod.vodYear, currentVod.vodArea, currentVod.typeName)
                                .filterNotNull()
                                .filter { it.isNotBlank() }
                                .joinToString(" · "),
                            color = TextMuted,
                            fontSize = 12.sp
                        )
                    }
                    IconButton(
                        onClick = { viewModel.toggleFavorite(currentVod) },
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(CardSurfaceDark)
                    ) {
                        Icon(
                            imageVector = if (isFav) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                            contentDescription = "收藏",
                            tint = if (isFav) StatusWarning else TextMuted
                        )
                    }
                }

                // 可折叠简介（已清洗 HTML 标签）
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = CardSurfaceDark,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { synopsisExpanded = !synopsisExpanded }
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = currentVod.vodContent.ifBlank { "暂无简介" },
                            color = TextMuted,
                            fontSize = 13.sp,
                            maxLines = if (synopsisExpanded) Int.MAX_VALUE else 2,
                            overflow = TextOverflow.Ellipsis,
                            lineHeight = 19.sp
                        )
                        Text(
                            text = if (synopsisExpanded) "收起简介" else "展开更多",
                            color = ElectricViolet,
                            fontSize = 11.sp
                        )
                    }
                }

                // 播放线路切换 Tab
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("切换线路", color = TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        itemsIndexed(currentRoutes) { idx, route ->
                            val selected = idx == routeIndex
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = if (selected) ElectricViolet.copy(alpha = 0.22f) else CardSurfaceDark,
                                modifier = Modifier.clickable {
                                    routeIndex = idx
                                    if (episodeIndex >= route.episodes.size) episodeIndex = 0
                                }
                            ) {
                                Text(
                                    text = route.name + if (route.isDirectStream) " · 直链" else " · 网页",
                                    color = if (selected) TextPrimary else TextMuted,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp)
                                )
                            }
                        }
                    }
                }

                // 选集网格（正序/倒序切换）
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "选集（共 ${episodes.size} 集）",
                            color = TextPrimary,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        TextButton(onClick = { reverseOrder = !reverseOrder }) {
                            Text(if (reverseOrder) "倒序" else "正序", color = TextMuted, fontSize = 12.sp)
                        }
                    }

                    val displayList = if (reverseOrder) episodes.indices.reversed().toList() else episodes.indices.toList()
                    val rows = (displayList.size + 4) / 5
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        for (r in 0 until rows) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                for (c in 0 until 5) {
                                    val pos = r * 5 + c
                                    if (pos < displayList.size) {
                                        val realIdx = displayList[pos]
                                        val ep = episodes[realIdx]
                                        val active = realIdx == episodeIndex
                                        Surface(
                                            shape = RoundedCornerShape(10.dp),
                                            color = if (active) ElectricViolet else CardSurfaceDark,
                                            modifier = Modifier
                                                .weight(1f)
                                                .height(42.dp)
                                                .clickable { episodeIndex = realIdx }
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                Text(
                                                    text = ep.title,
                                                    color = if (active) Color(0xFF0B0035) else TextPrimary,
                                                    fontSize = 11.sp,
                                                    fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                    modifier = Modifier.padding(horizontal = 4.dp)
                                                )
                                            }
                                        }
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
