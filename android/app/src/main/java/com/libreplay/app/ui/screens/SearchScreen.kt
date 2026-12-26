package com.libreplay.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.libreplay.app.data.model.VodItem
import com.libreplay.app.data.model.normalizeScore
import com.libreplay.app.ui.components.PosterImage
import com.libreplay.app.ui.components.rememberAdaptiveLayoutSpec
import com.libreplay.app.ui.theme.*
import com.libreplay.app.ui.viewmodel.MainViewModel

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SearchScreen(
    viewModel: MainViewModel,
    onBack: () -> Unit,
    onOpenDetail: (VodItem) -> Unit
) {
    val spec = rememberAdaptiveLayoutSpec()
    val sources by viewModel.sources.collectAsState()
    val results by viewModel.searchResults.collectAsState()
    val isSearching by viewModel.isSearching.collectAsState()
    val progress by viewModel.searchProgress.collectAsState()
    val searchHistory by viewModel.searchHistory.collectAsState()

    val keyboardController = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current

    var query by remember { mutableStateOf("") }
    var submittedQuery by remember { mutableStateOf("") }

    val enabledCount = remember(sources) { sources.count { it.enabled } }
    val hPad = spec.horizontalPadding
    val resultColumns = if (spec.useSearchTwoColumn) 2 else 1

    fun submitSearch(raw: String) {
        val q = raw.trim()
        if (q.isEmpty()) return
        query = q
        submittedQuery = q
        keyboardController?.hide()
        focusManager.clearFocus()
        viewModel.search(q)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(BackgroundDark)
            .statusBarsPadding()
            .navigationBarsPadding(),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 1160.dp)
                .fillMaxSize()
        ) {
            // 顶部激活态圆角搜索栏
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = if (spec.isWideWindow) hPad else 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                IconButton(onClick = {
                    keyboardController?.hide()
                    onBack()
                }) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "返回", tint = TextPrimary)
                }

                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text("输入片名聚合所有启用源...", color = TextMuted, fontSize = 13.sp) },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, tint = ElectricViolet) },
                    trailingIcon = {
                        if (query.isNotEmpty()) {
                            IconButton(onClick = {
                                query = ""
                                submittedQuery = ""
                                viewModel.clearSearchResults()
                            }) {
                                Icon(Icons.Rounded.Close, contentDescription = "清除", tint = TextMuted)
                            }
                        }
                    },
                    singleLine = true,
                    shape = CircleShape,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = CardSurfaceDark,
                        unfocusedContainerColor = CardSurfaceDark,
                        focusedBorderColor = ElectricViolet,
                        unfocusedBorderColor = ElectricViolet.copy(alpha = 0.65f),
                        focusedTextColor = TextPrimary,
                        unfocusedTextColor = TextPrimary
                    ),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { submitSearch(query) }),
                    modifier = Modifier.weight(1f)
                )

                TextButton(onClick = { submitSearch(query) }) {
                    Text("搜索", color = ElectricViolet, fontWeight = FontWeight.SemiBold)
                }
            }

            if (submittedQuery.isEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = hPad, vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("搜索历史", color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                            if (searchHistory.isNotEmpty()) {
                                Text(
                                    text = "清空",
                                    color = TextMuted,
                                    fontSize = 12.sp,
                                    modifier = Modifier.clickable { viewModel.clearSearchHistory() }
                                )
                            }
                        }

                        if (searchHistory.isEmpty()) {
                            Text("暂无搜索记录，输入关键词开始多源聚合搜索。", color = TextMuted, fontSize = 12.sp)
                        } else {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                searchHistory.forEach { term ->
                                    Surface(
                                        shape = CircleShape,
                                        color = CardSurfaceDark,
                                        border = BorderStroke(1.dp, BorderDark),
                                        modifier = Modifier
                                            .clip(CircleShape)
                                            .clickable { submitSearch(term) }
                                    ) {
                                        Text(
                                            text = term,
                                            color = TextPrimary,
                                            fontSize = 12.sp,
                                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }

                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = CardSurfaceDark,
                        border = BorderStroke(1.dp, BorderDark),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            Icon(
                                Icons.Rounded.Bolt,
                                contentDescription = null,
                                tint = AuroraCyan,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = "当前已启用 $enabledCount 个数据源。搜索时将并发请求所有启用源（互不阻塞），自动过滤无关返回并按相关性与响应延迟排序。",
                                color = TextMuted,
                                fontSize = 12.sp,
                                lineHeight = 18.sp
                            )
                        }
                    }
                }
            } else {
                // 聚合搜索统计条
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = hPad, vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val statsText = buildAnnotatedString {
                        if (isSearching) {
                            append("正在搜索 ")
                            withStyle(SpanStyle(color = TextPrimary, fontWeight = FontWeight.SemiBold)) {
                                append("${progress.completed + progress.failed}/${progress.total}")
                            }
                            append(" 源 · 已出 ")
                            withStyle(SpanStyle(color = AuroraCyan, fontWeight = FontWeight.SemiBold)) {
                                append("${results.size}")
                            }
                            append(" 条")
                        } else {
                            append("已从 ")
                            withStyle(SpanStyle(color = TextPrimary, fontWeight = FontWeight.SemiBold)) {
                                append("$enabledCount")
                            }
                            append(" 个启用源聚合出 ")
                            withStyle(SpanStyle(color = AuroraCyan, fontWeight = FontWeight.SemiBold)) {
                                append("${results.size}")
                            }
                            append(" 条结果")
                            if (progress.failed > 0) {
                                withStyle(SpanStyle(color = StatusWarning)) {
                                    append("（${progress.failed} 源跳过）")
                                }
                            }
                        }
                    }
                    Text(
                        text = statsText,
                        color = TextMuted,
                        fontSize = 12.sp,
                        modifier = Modifier.weight(1f)
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Icon(Icons.Rounded.Bolt, contentDescription = null, tint = StatusOnline, modifier = Modifier.size(14.dp))
                        Text("按延迟排序", color = TextMuted, fontSize = 11.sp)
                    }
                }

                if (isSearching && results.isEmpty()) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            CircularProgressIndicator(color = ElectricViolet)
                            Text("正在并发聚合 ${progress.total} 个数据源...", color = TextMuted, fontSize = 12.sp)
                        }
                    }
                } else if (results.isEmpty()) {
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
                                Icon(Icons.Rounded.SearchOff, contentDescription = null, tint = TextMuted, modifier = Modifier.size(34.dp))
                                Text(
                                    text = "未在当前启用源中找到「$submittedQuery」相关影片",
                                    color = TextMuted,
                                    fontSize = 13.sp
                                )
                            }
                        }
                    }
                } else {
                    // 手机单列，平板 (>=720dp) 自动切为 2 列高密度横向卡片网格
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(resultColumns),
                        contentPadding = PaddingValues(horizontal = hPad, vertical = 14.dp),
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        items(results, key = { "${it.sourceId}_${it.vodId}" }) { item ->
                            SearchResultCard(
                                item = item,
                                isWide = spec.isWideWindow,
                                onClick = { onOpenDetail(item) }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SearchResultCard(
    item: VodItem,
    isWide: Boolean,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = CardSurfaceDark,
        border = BorderStroke(1.dp, BorderDark),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = CardSurfaceHigh,
                border = BorderStroke(1.dp, BorderDark),
                modifier = Modifier
                    .width(if (isWide) 92.dp else 84.dp)
                    .aspectRatio(2f / 3f)
            ) {
                Box(modifier = Modifier.fillMaxSize()) {
                    PosterImage(
                        url = item.vodPic,
                        title = item.vodName,
                        modifier = Modifier.fillMaxSize()
                    )
                    if (item.vodRemarks.isNotBlank()) {
                        Text(
                            text = item.vodRemarks,
                            color = TextPrimary,
                            fontSize = 9.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(4.dp)
                                .clip(RoundedCornerShape(4.dp))
                                .background(BackgroundDark.copy(alpha = 0.8f))
                                .padding(horizontal = 4.dp, vertical = 1.dp)
                        )
                    }
                }
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = if (isWide) 138.dp else 126.dp),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = item.vodName,
                            color = TextPrimary,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        val validScore = normalizeScore(item.vodScore)
                        if (validScore.isNotBlank()) {
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = validScore,
                                color = StatusWarning,
                                fontSize = 12.sp,
                                fontFamily = FontFamily.Monospace
                            )
                        }
                    }

                    val meta = listOf(item.vodYear, item.vodArea, item.typeName)
                        .filter { it.isNotBlank() }
                        .joinToString(" · ")
                    if (meta.isNotBlank()) {
                        Text(text = meta, color = TextMuted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }

                    Text(
                        text = item.vodContent.ifBlank { "点击进入详情页选集播放" },
                        color = TextMuted,
                        fontSize = 12.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        lineHeight = 17.sp
                    )
                }

                Spacer(Modifier.height(6.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val routeCount = item.routes.size.coerceAtLeast(1)
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = PrimaryContainerDark,
                        modifier = Modifier.weight(1f, fill = false)
                    ) {
                        Text(
                            text = "${item.sourceName} · ${routeCount}线路" +
                                (item.latencyMs?.let { " · ${it}ms" } ?: ""),
                            color = OnPrimaryContainerDark,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    Surface(
                        shape = CircleShape,
                        color = ElectricViolet,
                        modifier = Modifier
                            .clip(CircleShape)
                            .clickable(onClick = onClick)
                    ) {
                        Text(
                            text = "立即播放",
                            color = OnPrimaryDark,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                        )
                    }
                }
            }
        }
    }
}
