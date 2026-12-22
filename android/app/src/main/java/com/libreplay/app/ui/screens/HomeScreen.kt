package com.libreplay.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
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
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.libreplay.app.data.model.VodItem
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

    val activeSource = sources.find { it.id == activeSourceId } ?: sources.firstOrNull()
    var dropdownExpanded by remember { mutableStateOf(false) }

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
                            text = "LibrePlay",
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
