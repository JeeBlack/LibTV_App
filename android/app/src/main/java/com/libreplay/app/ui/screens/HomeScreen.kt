package com.libreplay.app.ui.screens

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.libreplay.app.data.model.OfflineDownloadItem
import com.libreplay.app.data.model.OfflineDownloadState
import com.libreplay.app.data.model.VodItem
import com.libreplay.app.data.model.formatByteSize
import com.libreplay.app.data.model.normalizeScore
import com.libreplay.app.ui.components.AdaptiveLayoutSpec
import com.libreplay.app.ui.components.LibrePlayLogo
import com.libreplay.app.ui.components.PosterImage
import com.libreplay.app.ui.components.ScreenWidthClass
import com.libreplay.app.ui.components.rememberAdaptiveLayoutSpec
import com.libreplay.app.ui.theme.*
import com.libreplay.app.ui.viewmodel.MainViewModel

@Composable
fun HomeScreen(
    viewModel: MainViewModel,
    onOpenSearch: () -> Unit,
    onOpenDetail: (VodItem) -> Unit
) {
    val spec = rememberAdaptiveLayoutSpec()
    val sources by viewModel.sources.collectAsState()
    val activeSourceId by viewModel.activeSourceId.collectAsState()
    val categories by viewModel.categories.collectAsState()
    val activeTypeId by viewModel.activeTypeId.collectAsState()
    val items by viewModel.homeItems.collectAsState()
    val isLoading by viewModel.isHomeLoading.collectAsState()
    val isLoadingMore by viewModel.isLoadingMore.collectAsState()
    val hasMore by viewModel.hasMore.collectAsState()
    val error by viewModel.homeError.collectAsState()
    val offlineDownloads by viewModel.offlineDownloads.collectAsState()
    val hasActiveDownloads by viewModel.hasActiveDownloads.collectAsState()

    val activeSource = sources.find { it.id == activeSourceId } ?: sources.firstOrNull()
    var dropdownExpanded by remember { mutableStateOf(false) }
    var offlineSheetVisible by remember { mutableStateOf(false) }
    var confirmClearAll by remember { mutableStateOf(false) }

    val gridState = rememberLazyGridState()
    val gridColumns = spec.homeGridColumns
    val hPad = spec.horizontalPadding

    LaunchedEffect(activeSourceId, activeTypeId) {
        gridState.scrollToItem(0)
    }

    val shouldLoadMore by remember {
        derivedStateOf {
            val total = gridState.layoutInfo.totalItemsCount
            val lastVisible = gridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            total > 0 && lastVisible >= total - (gridColumns + 1) && items.isNotEmpty() && !isLoading
        }
    }
    LaunchedEffect(shouldLoadMore) {
        if (shouldLoadMore) viewModel.loadMoreHome()
    }

    val heroItem = remember(items, activeTypeId) {
        if (activeTypeId.isEmpty() && items.isNotEmpty()) {
            items.find { it.vodName.contains("沙丘") } ?: items.first()
        } else null
    }
    val gridItems = remember(items, heroItem) {
        if (heroItem != null && items.size > 1) {
            items.filterNot { it.sourceId == heroItem.sourceId && it.vodId == heroItem.vodId }
        } else {
            items
        }
    }

    val activeSourceShort = activeSource?.name?.substringBefore("（")?.substringBefore("(")?.trim() ?: "选择源"
    val statusDotColor = when (activeSource?.status) {
        "timeout" -> StatusError
        "slow" -> StatusWarning
        else -> StatusOnline
    }

    val containerModifier = if (spec.contentMaxWidth != Dp.Unspecified) {
        Modifier
            .widthIn(max = spec.contentMaxWidth)
            .fillMaxSize()
    } else {
        Modifier.fillMaxSize()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(BackgroundDark)
            .statusBarsPadding(),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(modifier = containerModifier) {
            // 顶部栏：品牌 Logo + 数据源切换胶囊 + 圆形搜索入口
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = hPad, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(7.dp),
                        modifier = Modifier.clickable { viewModel.selectCategory("") }
                    ) {
                        LibrePlayLogo(size = if (spec.isWideWindow) 30.dp else 28.dp)
                        Text(
                            text = "天天影视",
                            color = TextPrimary,
                            fontSize = if (spec.isWideWindow) 18.sp else 17.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    Box {
                        Surface(
                            shape = CircleShape,
                            color = CardSurfaceDark,
                            border = BorderStroke(1.dp, BorderDark),
                            modifier = Modifier
                                .clip(CircleShape)
                                .clickable { dropdownExpanded = true }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(7.dp)
                                        .clip(CircleShape)
                                        .background(statusDotColor)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = activeSourceShort,
                                    color = TextPrimary,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.widthIn(max = if (spec.isWideWindow) 220.dp else 120.dp)
                                )
                                Icon(
                                    imageVector = Icons.Rounded.ArrowDropDown,
                                    contentDescription = "切换源",
                                    tint = TextMuted,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }

                        DropdownMenu(
                            expanded = dropdownExpanded,
                            onDismissRequest = { dropdownExpanded = false },
                            modifier = Modifier
                                .widthIn(min = 220.dp, max = 300.dp)
                                .background(CardSurfaceHigh)
                        ) {
                            sources.forEach { src ->
                                val selected = src.id == activeSourceId
                                DropdownMenuItem(
                                    text = {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Text(
                                                text = src.name,
                                                color = if (selected) ElectricViolet else TextPrimary,
                                                fontSize = 13.sp,
                                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f)
                                            )
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                                            ) {
                                                src.latencyMs?.let { ms ->
                                                    Text(
                                                        text = "${ms}ms",
                                                        color = if (ms > 1200L) StatusWarning else StatusOnline,
                                                        fontSize = 11.sp,
                                                        fontFamily = FontFamily.Monospace
                                                    )
                                                }
                                                if (selected) {
                                                    Icon(
                                                        Icons.Rounded.Check,
                                                        contentDescription = null,
                                                        tint = ElectricViolet,
                                                        modifier = Modifier.size(15.dp)
                                                    )
                                                }
                                            }
                                        }
                                    },
                                    onClick = {
                                        viewModel.selectSource(src.id)
                                        dropdownExpanded = false
                                    }
                                )
                            }
                        }
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    // 极简离线缓存抽屉入口（存在活跃下载任务时右上角显示紫蓝色呼吸点）
                    OfflineDownloadsTopButton(
                        hasActiveDownloads = hasActiveDownloads,
                        onClick = { offlineSheetVisible = true }
                    )

                    Surface(
                        shape = CircleShape,
                        color = CardSurfaceDark,
                        border = BorderStroke(1.dp, BorderDark),
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .clickable(onClick = onOpenSearch)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                Icons.Rounded.Search,
                                contentDescription = "搜索",
                                tint = TextPrimary,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                    }
                }
            }

            // 分类横向胶囊栏
            LazyRow(
                contentPadding = PaddingValues(horizontal = hPad, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(categories, key = { it.typeId.ifEmpty { "latest" } }) { cat ->
                    val selected = cat.typeId == activeTypeId
                    Surface(
                        shape = CircleShape,
                        color = if (selected) ElectricViolet else CardSurfaceDark,
                        border = if (selected) null else BorderStroke(1.dp, BorderDark),
                        modifier = Modifier
                            .clip(CircleShape)
                            .clickable { viewModel.selectCategory(cat.typeId) }
                    ) {
                        Text(
                            text = cat.typeName,
                            color = if (selected) OnPrimaryDark else TextMuted,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 15.dp, vertical = 7.dp)
                        )
                    }
                }
            }

            Spacer(Modifier.height(6.dp))

            when {
                error != null && items.isEmpty() -> {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 32.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Text(text = "加载失败：$error", color = StatusError, fontSize = 13.sp)
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Button(
                                    onClick = { viewModel.retryHome() },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = ElectricViolet,
                                        contentColor = OnPrimaryDark
                                    ),
                                    shape = CircleShape
                                ) {
                                    Text("重新加载", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                }
                                if (offlineDownloads.isNotEmpty()) {
                                    OutlinedButton(
                                        onClick = { offlineSheetVisible = true },
                                        border = BorderStroke(1.dp, BorderDark),
                                        colors = ButtonDefaults.outlinedButtonColors(contentColor = TextPrimary),
                                        shape = CircleShape
                                    ) {
                                        Icon(
                                            Icons.Rounded.Download,
                                            contentDescription = null,
                                            tint = StatusOnline,
                                            modifier = Modifier.size(15.dp)
                                        )
                                        Spacer(Modifier.width(5.dp))
                                        Text("离线缓存", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                    }
                                }
                            }
                        }
                    }
                }

                isLoading && items.isEmpty() -> {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = ElectricViolet)
                    }
                }

                items.isEmpty() -> {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = hPad),
                        contentAlignment = Alignment.Center
                    ) {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = CardSurfaceDark,
                            border = BorderStroke(1.dp, BorderDark),
                            modifier = Modifier.widthIn(max = 460.dp).fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(vertical = 36.dp, horizontal = 20.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    Icons.Rounded.VideoLibrary,
                                    contentDescription = null,
                                    tint = TextMuted,
                                    modifier = Modifier.size(34.dp)
                                )
                                Text("当前分类暂无影片数据", color = TextMuted, fontSize = 13.sp)
                            }
                        }
                    }
                }

                else -> {
                    val colSpacing = if (spec.isWideWindow) 14.dp else 10.dp
                    val rowSpacing = if (spec.isWideWindow) 18.dp else 14.dp

                    LazyVerticalGrid(
                        columns = GridCells.Fixed(gridColumns),
                        state = gridState,
                        contentPadding = PaddingValues(start = hPad, end = hPad, top = 6.dp, bottom = 108.dp),
                        horizontalArrangement = Arrangement.spacedBy(colSpacing),
                        verticalArrangement = Arrangement.spacedBy(rowSpacing),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        // 焦点推荐横幅（手机 16:9，平板宽屏自动限高保持黄金视口比例）
                        if (heroItem != null) {
                            item(
                                key = "hero_${heroItem.sourceId}_${heroItem.vodId}",
                                span = { GridItemSpan(gridColumns) }
                            ) {
                                HeroBannerCard(
                                    vod = heroItem,
                                    spec = spec,
                                    onClick = { onOpenDetail(heroItem) }
                                )
                            }
                        }

                        // 分区标题
                        item(key = "section_header", span = { GridItemSpan(gridColumns) }) {
                            val sectionTitle = if (activeTypeId.isEmpty()) {
                                "正在热播"
                            } else {
                                categories.find { it.typeId == activeTypeId }?.typeName ?: "影片列表"
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 2.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = sectionTitle,
                                    color = TextPrimary,
                                    fontSize = if (spec.isWideWindow) 17.sp else 16.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = "$activeSourceShort · 共 ${gridItems.size} 部",
                                    color = TextMuted,
                                    fontSize = 12.sp
                                )
                            }
                        }

                        // 自适应列数 2:3 竖版海报网格（手机 3 / 中屏 4 / 13.2 寸竖屏 5 / 13.2 寸横屏 6）
                        items(gridItems, key = { "${it.sourceId}_${it.vodId}" }) { vod ->
                            PosterCard(
                                vod = vod,
                                isWide = spec.isWideWindow,
                                onClick = { onOpenDetail(vod) }
                            )
                        }

                        // 底部分页加载指示
                        item(key = "footer_loader", span = { GridItemSpan(gridColumns) }) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 8.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                when {
                                    isLoadingMore -> Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        CircularProgressIndicator(
                                            color = ElectricViolet,
                                            strokeWidth = 2.dp,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Text("正在加载更多影片...", color = TextMuted, fontSize = 12.sp)
                                    }
                                    !hasMore -> Text("已加载全部内容", color = TextMuted.copy(alpha = 0.7f), fontSize = 12.sp)
                                }
                            }
                        }
                    }
                }
            }
        }

        if (offlineSheetVisible) {
            OfflineCacheBottomSheet(
                items = offlineDownloads,
                onDismiss = { offlineSheetVisible = false },
                onClearAllClick = {
                    if (offlineDownloads.isNotEmpty()) {
                        confirmClearAll = true
                    }
                },
                onItemClick = { item ->
                    when {
                        item.isCompleted -> {
                            offlineSheetVisible = false
                            val offlineVod = viewModel.prepareOfflinePlayback(item)
                            onOpenDetail(offlineVod)
                        }
                        item.isFailed || item.state == OfflineDownloadState.STOPPED -> {
                            viewModel.retryOfflineDownload(item)
                        }
                        item.state == OfflineDownloadState.QUEUED -> {
                            viewModel.showToast("已加入下载队列，等待联网后自动缓存")
                        }
                        else -> {
                            viewModel.showToast("正在缓存中（${item.displayPercent}%）")
                        }
                    }
                },
                onDeleteClick = { item ->
                    viewModel.removeOfflineDownload(
                        contentId = item.contentId,
                        label = "${item.meta.vodName} · ${item.meta.episodeTitle}"
                    )
                }
            )
        }

        if (confirmClearAll) {
            AlertDialog(
                onDismissRequest = { confirmClearAll = false },
                containerColor = CardSurfaceDark,
                titleContentColor = TextPrimary,
                textContentColor = TextMuted,
                title = { Text("清空全部离线缓存？", fontSize = 16.sp, fontWeight = FontWeight.SemiBold) },
                text = { Text("将删除全部已下载及进行中的视频切片文件并释放本地存储空间。", fontSize = 13.sp) },
                confirmButton = {
                    TextButton(
                        onClick = {
                            confirmClearAll = false
                            viewModel.clearAllOfflineDownloads()
                        }
                    ) {
                        Text("确认清空", color = StatusError, fontWeight = FontWeight.SemiBold)
                    }
                },
                dismissButton = {
                    TextButton(onClick = { confirmClearAll = false }) {
                        Text("取消", color = TextMuted)
                    }
                }
            )
        }
    }
}

@Composable
private fun OfflineDownloadsTopButton(
    hasActiveDownloads: Boolean,
    onClick: () -> Unit
) {
    val pulseAlpha = if (hasActiveDownloads) {
        val transition = rememberInfiniteTransition(label = "offline_dot_pulse")
        transition.animateFloat(
            initialValue = 0.35f,
            targetValue = 1.0f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 900),
                repeatMode = RepeatMode.Reverse
            ),
            label = "offline_dot_alpha"
        ).value
    } else {
        0f
    }

    Box(modifier = Modifier.size(40.dp)) {
        Surface(
            shape = CircleShape,
            color = CardSurfaceDark,
            border = BorderStroke(1.dp, BorderDark),
            modifier = Modifier
                .fillMaxSize()
                .clip(CircleShape)
                .clickable(onClick = onClick)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Rounded.Download,
                    contentDescription = "离线缓存",
                    tint = TextPrimary,
                    modifier = Modifier.size(19.dp)
                )
            }
        }
        if (hasActiveDownloads) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 7.dp, end = 7.dp)
                    .size(8.dp)
                    .alpha(pulseAlpha)
                    .clip(CircleShape)
                    .background(ElectricViolet)
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun OfflineCacheBottomSheet(
    items: List<OfflineDownloadItem>,
    onDismiss: () -> Unit,
    onClearAllClick: () -> Unit,
    onItemClick: (OfflineDownloadItem) -> Unit,
    onDeleteClick: (OfflineDownloadItem) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val warmTertiary = Color(0xFFFFB780)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = CardSurfaceDark,
        contentColor = TextPrimary,
        scrimColor = Color.Black.copy(alpha = 0.60f),
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
        dragHandle = {
            Box(
                modifier = Modifier
                    .padding(top = 12.dp, bottom = 6.dp)
                    .width(40.dp)
                    .height(4.dp)
                    .clip(CircleShape)
                    .background(TextMuted.copy(alpha = 0.40f))
            )
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 320.dp, max = 560.dp)
                .padding(horizontal = 20.dp)
                .navigationBarsPadding()
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // 抽屉头部：标题 + 右侧「清空全部」
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "离线缓存",
                    color = TextPrimary,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold
                )
                if (items.isNotEmpty()) {
                    Text(
                        text = "清空全部",
                        color = TextMuted,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable(onClick = onClearAllClick)
                            .padding(horizontal = 6.dp, vertical = 4.dp)
                    )
                }
            }

            if (items.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Download,
                            contentDescription = null,
                            tint = TextMuted.copy(alpha = 0.6f),
                            modifier = Modifier.size(34.dp)
                        )
                        Text(
                            text = "暂无离线缓存",
                            color = TextPrimary,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "在播放页选集区点亮「缓存」即可离线下载剧集",
                            color = TextMuted,
                            fontSize = 12.sp
                        )
                    }
                }
            } else {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    items(items, key = { it.contentId }) { item ->
                        OfflineCacheRowCard(
                            item = item,
                            failedColor = warmTertiary,
                            onClick = { onItemClick(item) },
                            onDelete = { onDeleteClick(item) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun OfflineCacheRowCard(
    item: OfflineDownloadItem,
    failedColor: Color,
    onClick: () -> Unit,
    onDelete: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // 左侧 96dp 宽 16:9 圆角缩略图
        Surface(
            shape = RoundedCornerShape(10.dp),
            color = CardSurfaceHigh,
            modifier = Modifier
                .width(96.dp)
                .aspectRatio(16f / 9f)
        ) {
            PosterImage(
                url = item.meta.vodPic,
                title = item.meta.vodName,
                showFallbackTitle = false,
                modifier = Modifier.fillMaxSize()
            )
        }

        // 中间片名·集数 + 状态副文本/进度条
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Text(
                text = "${item.meta.vodName} · ${item.meta.episodeTitle}",
                color = TextPrimary,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            when (item.state) {
                OfflineDownloadState.COMPLETED -> {
                    val sizeText = formatByteSize(item.bytesDownloaded)
                    val subtitle = if (sizeText.isNotBlank()) {
                        "已缓存 · $sizeText · 点击离线秒播"
                    } else {
                        "已缓存 · 点击离线秒播"
                    }
                    Text(
                        text = subtitle,
                        color = StatusOnline,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                OfflineDownloadState.DOWNLOADING, OfflineDownloadState.QUEUED -> {
                    val sizeText = formatByteSize(item.bytesDownloaded)
                    val statusLabel = when {
                        item.state == OfflineDownloadState.QUEUED -> "排队等待中..."
                        item.displayPercent > 0 -> {
                            if (sizeText.isNotBlank()) "下载中 ${item.displayPercent}% · $sizeText"
                            else "下载中 ${item.displayPercent}%"
                        }
                        sizeText.isNotBlank() -> "下载中 · $sizeText"
                        else -> "下载中 0%"
                    }
                    val fraction = if (item.state == OfflineDownloadState.QUEUED) {
                        0.06f
                    } else {
                        (item.displayPercent / 100f).coerceIn(0.03f, 1f)
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = statusLabel,
                            color = TextMuted,
                            fontSize = 12.sp,
                            fontFamily = FontFamily.Monospace,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(2.5.dp)
                                .clip(CircleShape)
                                .background(SurfaceHighestDark)
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(fraction)
                                    .fillMaxHeight()
                                    .clip(CircleShape)
                                    .background(ElectricViolet)
                            )
                        }
                    }
                }

                OfflineDownloadState.FAILED -> {
                    Text(
                        text = "连接中断 · 点击重试",
                        color = failedColor,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                else -> {
                    Text(
                        text = "已暂停 · 点击继续",
                        color = TextMuted,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        // 右侧删除图标按钮
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(CircleShape)
                .clickable(onClick = onDelete),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Rounded.DeleteOutline,
                contentDescription = "删除缓存",
                tint = TextMuted,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@Composable
private fun HeroBannerCard(
    vod: VodItem,
    spec: AdaptiveLayoutSpec,
    onClick: () -> Unit
) {
    val score = normalizeScore(vod.vodScore)
    val subtitle = listOfNotNull(
        vod.vodYear.takeIf { it.isNotBlank() },
        vod.typeName.takeIf { it.isNotBlank() },
        vod.vodArea.takeIf { it.isNotBlank() },
        score.takeIf { it.isNotBlank() }?.let { "$it 分" }
    ).joinToString(" · ")

    if (!spec.isWideWindow) {
        // 手机端保持原 16:9 满幅焦点横幅（顶部对齐，避免人物裁切）
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = CardSurfaceDark,
            border = BorderStroke(1.dp, BorderDark),
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .clip(RoundedCornerShape(16.dp))
                .clickable(onClick = onClick)
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                PosterImage(
                    url = vod.vodPic,
                    title = vod.vodName,
                    alignment = Alignment.TopCenter,
                    showFallbackTitle = false,
                    modifier = Modifier.fillMaxSize()
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                0.0f to Color.Transparent,
                                0.45f to BackgroundDark.copy(alpha = 0.42f),
                                1.0f to BackgroundDark.copy(alpha = 0.94f)
                            )
                        )
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.BottomCenter)
                        .padding(14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Bottom
                ) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = vod.vodName,
                            color = TextPrimary,
                            fontSize = 19.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (subtitle.isNotBlank()) {
                            Text(
                                text = subtitle,
                                color = TextMuted,
                                fontSize = 12.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    HeroPlayPill(isWide = false)
                }
            }
        }
        return
    }

    // 平板宽屏（含 13.2" 7:5）：氛围暗背景 + 左侧完整 2:3 清晰海报 + 右侧极简片名/简介/播放，
    // 彻底避免竖版海报在宽幅容器中被过度放大裁切，同时让首屏海报墙露出更多内容。
    val bannerHeight = when (spec.widthClass) {
        ScreenWidthClass.Medium -> 216.dp
        ScreenWidthClass.Expanded -> 232.dp
        ScreenWidthClass.Large -> 244.dp
        ScreenWidthClass.Compact -> 216.dp
    }
    val cleanedSummary = remember(vod.vodContent) {
        vod.vodContent
            .replace(Regex("<[^>]*>"), " ")
            .replace("&nbsp;", " ")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = CardSurfaceDark,
        border = BorderStroke(1.dp, BorderDark),
        modifier = Modifier
            .fillMaxWidth()
            .height(bannerHeight)
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            // 暗色氛围底图 + 渐变遮罩，保证高可读性与同源暗紫质感
            PosterImage(
                url = vod.vodPic,
                title = vod.vodName,
                alignment = Alignment.TopCenter,
                showFallbackTitle = false,
                modifier = Modifier.fillMaxSize()
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.horizontalGradient(
                            0.0f to BackgroundDark.copy(alpha = 0.88f),
                            0.42f to CardSurfaceDark.copy(alpha = 0.84f),
                            1.0f to BackgroundDark.copy(alpha = 0.94f)
                        )
                    )
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0.0f to ElectricViolet.copy(alpha = 0.08f),
                            1.0f to BackgroundDark.copy(alpha = 0.55f)
                        )
                    )
            )

            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 24.dp, vertical = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(22.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // 左侧完整 2:3 清晰海报，彻底无拉伸与头像裁切
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = CardSurfaceHigh,
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f)),
                    shadowElevation = 10.dp,
                    modifier = Modifier
                        .fillMaxHeight()
                        .aspectRatio(2f / 3f)
                ) {
                    PosterImage(
                        url = vod.vodPic,
                        title = vod.vodName,
                        alignment = Alignment.TopCenter,
                        modifier = Modifier.fillMaxSize()
                    )
                }

                // 中间片名、元信息与简介
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                    verticalArrangement = Arrangement.Center
                ) {
                    val badgeText = vod.vodRemarks.takeIf { it.isNotBlank() } ?: "焦点推荐"
                    Surface(
                        shape = CircleShape,
                        color = ElectricViolet.copy(alpha = 0.2f),
                        border = BorderStroke(1.dp, ElectricViolet.copy(alpha = 0.45f))
                    ) {
                        Text(
                            text = badgeText,
                            color = AuroraCyan,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp)
                        )
                    }

                    Spacer(Modifier.height(10.dp))

                    Text(
                        text = vod.vodName,
                        color = TextPrimary,
                        fontSize = if (spec.widthClass == ScreenWidthClass.Large) 26.sp else 22.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        lineHeight = if (spec.widthClass == ScreenWidthClass.Large) 32.sp else 28.sp
                    )

                    if (subtitle.isNotBlank()) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = subtitle,
                            color = TextMuted,
                            fontSize = 13.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    if (cleanedSummary.isNotBlank()) {
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = cleanedSummary,
                            color = TextPrimary.copy(alpha = 0.76f),
                            fontSize = 13.sp,
                            lineHeight = 19.sp,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                // 右下角保持同款极简「立即播放」胶囊按钮
                Box(
                    modifier = Modifier.fillMaxHeight(),
                    contentAlignment = Alignment.BottomEnd
                ) {
                    HeroPlayPill(isWide = true)
                }
            }
        }
    }
}

@Composable
private fun HeroPlayPill(isWide: Boolean) {
    Surface(
        shape = CircleShape,
        color = CardSurfaceDark.copy(alpha = 0.88f),
        border = BorderStroke(1.dp, BorderDark)
    ) {
        Row(
            modifier = Modifier.padding(
                horizontal = if (isWide) 18.dp else 13.dp,
                vertical = if (isWide) 10.dp else 7.dp
            ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Icon(
                Icons.Rounded.PlayArrow,
                contentDescription = null,
                tint = ElectricViolet,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = "立即播放",
                color = TextPrimary,
                fontSize = if (isWide) 13.sp else 12.sp,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

@Composable
private fun PosterCard(
    vod: VodItem,
    isWide: Boolean,
    onClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = CardSurfaceDark,
            border = BorderStroke(1.dp, BorderDark),
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f)
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                PosterImage(
                    url = vod.vodPic,
                    title = vod.vodName,
                    modifier = Modifier.fillMaxSize()
                )
                if (vod.vodRemarks.isNotBlank()) {
                    Text(
                        text = vod.vodRemarks,
                        color = TextPrimary,
                        fontSize = if (isWide) 11.sp else 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(6.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(BackgroundDark.copy(alpha = 0.82f))
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
                val validScore = normalizeScore(vod.vodScore)
                if (validScore.isNotBlank()) {
                    Text(
                        text = validScore,
                        color = StatusWarning,
                        fontSize = if (isWide) 11.sp else 10.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(6.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(BackgroundDark.copy(alpha = 0.78f))
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
            }
        }

        Text(
            text = vod.vodName,
            color = TextPrimary,
            fontSize = if (isWide) 13.sp else 12.sp,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            lineHeight = if (isWide) 18.sp else 16.sp
        )
    }
}
