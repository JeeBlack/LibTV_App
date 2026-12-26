package com.libreplay.app.ui.screens

import android.os.SystemClock
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.libreplay.app.data.mock.DemoMockSource
import com.libreplay.app.data.model.FavoriteEntry
import com.libreplay.app.data.model.PlayerSettings
import com.libreplay.app.data.model.VideoSource
import com.libreplay.app.data.model.WatchHistoryEntry
import com.libreplay.app.data.model.formatTimeMs
import com.libreplay.app.ui.components.LibrePlayLogo
import com.libreplay.app.ui.components.PosterImage
import com.libreplay.app.ui.components.ScreenWidthClass
import com.libreplay.app.ui.components.rememberAdaptiveLayoutSpec
import com.libreplay.app.ui.theme.*
import com.libreplay.app.ui.viewmodel.MainViewModel
import com.libreplay.app.util.PlayerControlHelper

@Composable
fun SourceHubScreen(
    viewModel: MainViewModel,
    onOpenDetail: (sourceId: String, vodId: String) -> Unit
) {
    val spec = rememberAdaptiveLayoutSpec()
    val sources by viewModel.sources.collectAsState()
    val activeSourceId by viewModel.activeSourceId.collectAsState()
    val history by viewModel.history.collectAsState()
    val favorites by viewModel.favorites.collectAsState()
    val settings by viewModel.settings.collectAsState()
    val isPingingAll by viewModel.isPingingAll.collectAsState()

    // 隐藏资源管理入口状态（默认彻底隐藏，需在顶部品牌区 1.5s 内连续点击 5 次解锁；关闭抽屉即重新隐藏）
    var showHiddenSourceSheet by remember { mutableStateOf(false) }
    var hiddenTapCount by remember { mutableIntStateOf(0) }
    var lastHiddenTapMs by remember { mutableLongStateOf(0L) }
    var confirmResetSources by remember { mutableStateOf(false) }

    var showAddDialog by remember { mutableStateOf(false) }
    var showImportDialog by remember { mutableStateOf(false) }
    var showSettingsDialog by remember { mutableStateOf(false) }

    var newName by remember { mutableStateOf("") }
    var newUrl by remember { mutableStateOf("") }
    var addError by remember { mutableStateOf<String?>(null) }

    var importJson by remember { mutableStateOf("") }
    var importError by remember { mutableStateOf<String?>(null) }

    val hPad = spec.horizontalPadding
    val historyCardWidth = if (spec.isWideWindow) 248.dp else 204.dp
    val favoriteColumns = when (spec.widthClass) {
        ScreenWidthClass.Compact -> 3
        ScreenWidthClass.Medium -> 4
        ScreenWidthClass.Expanded -> 5
        ScreenWidthClass.Large -> 6
    }

    fun handleBrandHeaderTap() {
        val now = SystemClock.elapsedRealtime()
        val result = PlayerControlHelper.registerHiddenEntryTap(
            previousCount = hiddenTapCount,
            lastTapMs = lastHiddenTapMs,
            nowMs = now
        )
        hiddenTapCount = result.nextCount
        lastHiddenTapMs = if (result.unlocked) 0L else now
        when {
            result.unlocked -> {
                showHiddenSourceSheet = true
                viewModel.showToast("已解锁隐藏资源管理")
            }
            result.remainingForHint != null -> {
                viewModel.showToast("再连续点击 ${result.remainingForHint} 次进入隐藏管理")
            }
        }
    }

    fun dismissAddDialog() {
        showAddDialog = false
        newName = ""
        newUrl = ""
        addError = null
    }

    fun dismissImportDialog() {
        showImportDialog = false
        importJson = ""
        importError = null
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(BackgroundDark)
            .statusBarsPadding(),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .widthIn(max = 1280.dp)
                .fillMaxSize(),
            contentPadding = PaddingValues(start = hPad, end = hPad, top = 14.dp, bottom = 112.dp),
            verticalArrangement = Arrangement.spacedBy(22.dp)
        ) {
            // 顶部栏（左侧品牌区支持无水波纹连续点击 5 次解锁隐藏资源管理，普通用户无感知）
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = { handleBrandHeaderTap() }
                        )
                    ) {
                        LibrePlayLogo(size = 38.dp, shape = CircleShape)
                        Column {
                            Text("我的 · 天天影视", color = TextPrimary, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                            Text("本地隐私 · 极简观影", color = TextMuted, fontSize = 12.sp)
                        }
                    }

                    Surface(
                        shape = CircleShape,
                        color = CardSurfaceDark,
                        border = BorderStroke(1.dp, BorderDark),
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .clickable { showSettingsDialog = true }
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                Icons.Rounded.Settings,
                                contentDescription = "播放器设置",
                                tint = TextPrimary,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                    }
                }
            }

            // 继续观看
            item {
                WatchHistorySection(
                    history = history,
                    cardWidth = historyCardWidth,
                    onClear = { viewModel.clearHistory() },
                    onOpenDetail = onOpenDetail
                )
            }

            // 我的收藏（隐藏开放源管理后，手机与平板统一呈现饱满海报墙）
            item {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    FavoritesGridSection(
                        favorites = favorites,
                        columns = favoriteColumns,
                        onOpenDetail = onOpenDetail,
                        onRemoveFavorite = { s, v -> viewModel.removeFavorite(s, v) }
                    )
                }
            }
        }
    }

    // 隐藏抽屉：仅连续点击顶部品牌区 5 次后呼出，关闭即重新隐藏
    if (showHiddenSourceSheet) {
        HiddenSourceManagerSheet(
            sources = sources,
            activeSourceId = activeSourceId,
            isPingingAll = isPingingAll,
            onDismiss = { showHiddenSourceSheet = false },
            onOpenAdd = { showAddDialog = true },
            onOpenImport = { showImportDialog = true },
            onPingAll = { viewModel.pingAllSources() },
            onRequestResetDefaults = { confirmResetSources = true },
            onSelectActive = { viewModel.selectSource(it) },
            onToggleSource = { id, enabled -> viewModel.toggleSourceEnabled(id, enabled) },
            onPingSource = { viewModel.pingSource(it) },
            onDeleteSource = { viewModel.deleteSource(it) }
        )
    }

    if (confirmResetSources) {
        AlertDialog(
            onDismissRequest = { confirmResetSources = false },
            containerColor = CardSurfaceDark,
            title = { Text("恢复默认内置资源？", color = TextPrimary, fontSize = 16.sp, fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    "将重置为默认的 ${DemoMockSource.defaultSources.size} 个内置视频资源并清除自定义项。",
                    color = TextMuted,
                    fontSize = 13.sp
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmResetSources = false
                    viewModel.resetDefaultSources()
                }) { Text("确认恢复", color = ElectricViolet, fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                TextButton(onClick = { confirmResetSources = false }) { Text("取消", color = TextMuted) }
            }
        )
    }

    // 弹窗 1：手动新增源
    if (showAddDialog) {
        AlertDialog(
            onDismissRequest = { dismissAddDialog() },
            containerColor = CardSurfaceDark,
            title = { Text("新增 CMS 数据源", color = TextPrimary, fontSize = 16.sp, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = newName,
                        onValueChange = { newName = it; addError = null },
                        label = { Text("站点名称") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = newUrl,
                        onValueChange = { newUrl = it; addError = null },
                        label = { Text("API URL (api.php/provide/vod/)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (addError != null) {
                        Text(addError!!, color = StatusError, fontSize = 12.sp)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.addSource(newName, newUrl)
                        .onSuccess { dismissAddDialog() }
                        .onFailure { addError = it.message }
                }) { Text("保存", color = ElectricViolet, fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                TextButton(onClick = { dismissAddDialog() }) { Text("取消", color = TextMuted) }
            }
        )
    }

    // 弹窗 2：批量 JSON 导入
    if (showImportDialog) {
        AlertDialog(
            onDismissRequest = { dismissImportDialog() },
            containerColor = CardSurfaceDark,
            title = { Text("批量导入 JSON 订阅源", color = TextPrimary, fontSize = 16.sp, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("支持 [{name, api/url}] 或 sites", color = TextMuted, fontSize = 11.sp)
                        Text(
                            text = "填入示例",
                            color = AuroraCyan,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.clickable {
                                importJson = DemoMockSource.SAMPLE_IMPORT_JSON
                                importError = null
                            }
                        )
                    }
                    OutlinedTextField(
                        value = importJson,
                        onValueChange = { importJson = it; importError = null },
                        placeholder = {
                            Text(
                                "[{\"name\":\"站点A\",\"api\":\"https://...\"}]",
                                fontSize = 11.sp
                            )
                        },
                        minLines = 5,
                        maxLines = 8,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (importError != null) {
                        Text(importError!!, color = StatusError, fontSize = 12.sp)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.importSourcesJson(importJson)
                        .onSuccess { dismissImportDialog() }
                        .onFailure { importError = it.message }
                }) { Text("解析导入", color = ElectricViolet, fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                TextButton(onClick = { dismissImportDialog() }) { Text("取消", color = TextMuted) }
            }
        )
    }

    // 弹窗 3：播放器设置
    if (showSettingsDialog) {
        val focusManager = LocalFocusManager.current
        var skipIntroInput by remember(showSettingsDialog) {
            mutableStateOf(settings.skipIntroSec.toString())
        }
        var skipOutroInput by remember(showSettingsDialog) {
            mutableStateOf(settings.skipOutroSec.toString())
        }

        val (parsedIntro, introError) = PlayerControlHelper.validateSkipSeconds(skipIntroInput)
        val (parsedOutro, outroError) = PlayerControlHelper.validateSkipSeconds(skipOutroInput)
        val canSaveSettings = parsedIntro != null && parsedOutro != null
        val skipRangeLabel = "${PlayerControlHelper.MIN_SKIP_SEC}-${PlayerControlHelper.MAX_SKIP_SEC} 秒（0 为关闭）"

        AlertDialog(
            onDismissRequest = { showSettingsDialog = false },
            containerColor = CardSurfaceDark,
            title = { Text("播放器设置", color = TextPrimary, fontSize = 16.sp, fontWeight = FontWeight.Bold) },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("自动连播下一集", color = TextPrimary, fontSize = 14.sp)
                            Text("剧集播放结束自动切至下一集", color = TextMuted, fontSize = 11.sp)
                        }
                        Switch(
                            checked = settings.autoPlayNext,
                            onCheckedChange = { v -> viewModel.updateSettings { it.copy(autoPlayNext = v) } },
                            colors = SwitchDefaults.colors(
                                checkedTrackColor = ElectricViolet,
                                checkedThumbColor = OnPrimaryDark
                            )
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("智能过滤插播广告", color = TextPrimary, fontSize = 14.sp)
                            Text("自动识别并剔除 M3U8 短插播广告段", color = TextMuted, fontSize = 11.sp)
                        }
                        Switch(
                            checked = settings.adFilterEnabled,
                            onCheckedChange = { enabled ->
                                viewModel.updateSettings { it.copy(adFilterEnabled = enabled) }
                                viewModel.showToast(if (enabled) "已开启插播广告过滤" else "已关闭插播广告过滤")
                            },
                            colors = SwitchDefaults.colors(
                                checkedTrackColor = ElectricViolet,
                                checkedThumbColor = OnPrimaryDark
                            )
                        )
                    }

                    HorizontalDivider(color = BorderDark)

                    // 自定义跳过片头时长（0-180 秒输入框 + 严格范围校验）
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("跳过片头", color = TextPrimary, fontSize = 14.sp)
                            Text(skipRangeLabel, color = TextMuted, fontSize = 11.sp)
                        }
                        OutlinedTextField(
                            value = skipIntroInput,
                            onValueChange = { raw ->
                                skipIntroInput = sanitizeSkipSecondsInput(raw)
                            },
                            singleLine = true,
                            isError = introError != null,
                            placeholder = {
                                Text(
                                    "输入 ${PlayerControlHelper.MIN_SKIP_SEC}-${PlayerControlHelper.MAX_SKIP_SEC}",
                                    fontSize = 13.sp,
                                    color = TextMuted
                                )
                            },
                            suffix = { Text("秒", color = TextMuted, fontSize = 13.sp) },
                            trailingIcon = if (skipIntroInput.isNotEmpty()) {
                                {
                                    IconButton(onClick = { skipIntroInput = "" }) {
                                        Icon(
                                            Icons.Rounded.Close,
                                            contentDescription = "清空跳过片头秒数",
                                            tint = TextMuted,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                            } else null,
                            supportingText = {
                                val hintText = when {
                                    introError != null -> introError
                                    parsedIntro == 0 -> "已关闭自动跳过片头（范围 ${PlayerControlHelper.MIN_SKIP_SEC}-${PlayerControlHelper.MAX_SKIP_SEC} 秒）"
                                    else -> "开播将自动跳过前 ${parsedIntro} 秒片头"
                                }
                                Text(
                                    text = hintText,
                                    color = if (introError != null) StatusError else TextMuted,
                                    fontSize = 11.sp
                                )
                            },
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Number,
                                imeAction = ImeAction.Next
                            ),
                            keyboardActions = KeyboardActions(
                                onNext = { focusManager.moveFocus(FocusDirection.Down) }
                            ),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    // 新增：自定义跳过片尾时长（0-180 秒输入框 + 严格范围校验）
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("跳过片尾", color = TextPrimary, fontSize = 14.sp)
                            Text(skipRangeLabel, color = TextMuted, fontSize = 11.sp)
                        }
                        OutlinedTextField(
                            value = skipOutroInput,
                            onValueChange = { raw ->
                                skipOutroInput = sanitizeSkipSecondsInput(raw)
                            },
                            singleLine = true,
                            isError = outroError != null,
                            placeholder = {
                                Text(
                                    "输入 ${PlayerControlHelper.MIN_SKIP_SEC}-${PlayerControlHelper.MAX_SKIP_SEC}",
                                    fontSize = 13.sp,
                                    color = TextMuted
                                )
                            },
                            suffix = { Text("秒", color = TextMuted, fontSize = 13.sp) },
                            trailingIcon = if (skipOutroInput.isNotEmpty()) {
                                {
                                    IconButton(onClick = { skipOutroInput = "" }) {
                                        Icon(
                                            Icons.Rounded.Close,
                                            contentDescription = "清空跳过片尾秒数",
                                            tint = TextMuted,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                            } else null,
                            supportingText = {
                                val hintText = when {
                                    outroError != null -> outroError
                                    parsedOutro == 0 -> "已关闭自动跳过片尾（范围 ${PlayerControlHelper.MIN_SKIP_SEC}-${PlayerControlHelper.MAX_SKIP_SEC} 秒）"
                                    else -> "距结尾 ${parsedOutro} 秒时自动连播下一集或结束"
                                }
                                Text(
                                    text = hintText,
                                    color = if (outroError != null) StatusError else TextMuted,
                                    fontSize = 11.sp
                                )
                            },
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Number,
                                imeAction = ImeAction.Done
                            ),
                            keyboardActions = KeyboardActions(
                                onDone = { focusManager.clearFocus() }
                            ),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    HorizontalDivider(color = BorderDark)

                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("默认播放倍速", color = TextPrimary, fontSize = 14.sp)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(1.0f, 1.25f, 1.5f, 2.0f).forEach { sp ->
                                val active = settings.defaultSpeed == sp
                                Surface(
                                    shape = CircleShape,
                                    color = if (active) ElectricViolet else CardSurfaceHigh,
                                    border = if (active) null else BorderStroke(1.dp, BorderDark),
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .clickable { viewModel.updateSettings { it.copy(defaultSpeed = sp) } }
                                ) {
                                    Text(
                                        text = "${if (sp % 1f == 0f) "%.1f".format(sp) else sp}x",
                                        color = if (active) OnPrimaryDark else TextPrimary,
                                        fontSize = 12.sp,
                                        fontFamily = FontFamily.Monospace,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = { showSettingsDialog = false }) {
                    Text("取消", color = TextMuted)
                }
            },
            confirmButton = {
                TextButton(
                    enabled = canSaveSettings,
                    onClick = {
                        if (parsedIntro != null && parsedOutro != null) {
                            viewModel.updateSettings {
                                it.copy(
                                    skipIntroSec = parsedIntro,
                                    skipOutroSec = parsedOutro
                                )
                            }
                            viewModel.showToast("已保存：跳过片头 ${parsedIntro}s / 片尾 ${parsedOutro}s")
                            showSettingsDialog = false
                        }
                    }
                ) {
                    Text(
                        text = "保存",
                        color = if (canSaveSettings) ElectricViolet else TextMuted.copy(alpha = 0.5f),
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        )
    }
}

private fun sanitizeSkipSecondsInput(raw: String): String {
    val digits = raw.filter { it.isDigit() }
    if (digits.isEmpty()) return ""
    val trimmedZeros = digits.trimStart('0')
    return (if (trimmedZeros.isEmpty()) "0" else trimmedZeros).take(4)
}

@Composable
private fun WatchHistorySection(
    history: List<WatchHistoryEntry>,
    cardWidth: Dp,
    onClear: () -> Unit,
    onOpenDetail: (String, String) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("继续观看", color = TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            if (history.isNotEmpty()) {
                Text(
                    text = "清空记录",
                    color = TextMuted,
                    fontSize = 12.sp,
                    modifier = Modifier.clickable(onClick = onClear)
                )
            }
        }
        if (history.isEmpty()) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = CardSurfaceDark,
                border = BorderStroke(1.dp, BorderDark),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "暂无观看记录，播放任意影片后将自动记录断点进度。",
                    color = TextMuted,
                    fontSize = 12.sp,
                    modifier = Modifier.padding(16.dp)
                )
            }
        } else {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                items(history, key = { "${it.sourceId}_${it.vodId}" }) { item ->
                    val ratio = if (item.durationMs > 0L) {
                        (item.positionMs.toFloat() / item.durationMs.toFloat()).coerceIn(0.04f, 1f)
                    } else if (item.positionMs > 0L) {
                        0.15f
                    } else 0.04f

                    Column(
                        modifier = Modifier
                            .width(cardWidth)
                            .clickable { onOpenDetail(item.sourceId, item.vodId) },
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = CardSurfaceDark,
                            border = BorderStroke(1.dp, BorderDark),
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(16f / 9f)
                        ) {
                            Box(modifier = Modifier.fillMaxSize()) {
                                PosterImage(
                                    url = item.vodPic,
                                    title = item.vodName,
                                    alignment = Alignment.TopCenter,
                                    showFallbackTitle = false,
                                    modifier = Modifier.fillMaxSize()
                                )
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .background(
                                            Brush.verticalGradient(
                                                listOf(Color.Transparent, BackgroundDark.copy(alpha = 0.78f))
                                            )
                                        )
                                )
                                Surface(
                                    shape = CircleShape,
                                    color = BackgroundDark.copy(alpha = 0.78f),
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .padding(8.dp)
                                        .size(28.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            Icons.Rounded.PlayArrow,
                                            contentDescription = null,
                                            tint = TextPrimary,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(3.dp)
                                        .align(Alignment.BottomCenter)
                                        .background(SurfaceHighestDark)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth(ratio)
                                            .fillMaxHeight()
                                            .background(ElectricViolet)
                                    )
                                }
                            }
                        }

                        val timeSuffix = if (item.positionMs > 0L) " ${formatTimeMs(item.positionMs)}" else ""
                        Text(
                            text = "《${item.vodName}》· ${item.episodeTitle}$timeSuffix",
                            color = TextPrimary,
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FavoritesGridSection(
    favorites: List<FavoriteEntry>,
    columns: Int,
    onOpenDetail: (String, String) -> Unit,
    onRemoveFavorite: (String, String) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text("我的收藏", color = TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
        Text(
            text = "${favorites.size} 部",
            color = TextMuted,
            fontSize = 12.sp,
            fontFamily = FontFamily.Monospace
        )
    }
    if (favorites.isEmpty()) {
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = CardSurfaceDark,
            border = BorderStroke(1.dp, BorderDark),
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                text = "暂无收藏影片，在详情页点击星标即可加入收藏。",
                color = TextMuted,
                fontSize = 12.sp,
                modifier = Modifier.padding(20.dp)
            )
        }
    } else {
        val rows = favorites.chunked(columns)
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            rows.forEach { rowItems ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    for (c in 0 until columns) {
                        val fav = rowItems.getOrNull(c)
                        if (fav != null) {
                            FavoriteCard(
                                fav = fav,
                                onOpen = { onOpenDetail(fav.sourceId, fav.vodId) },
                                onRemove = { onRemoveFavorite(fav.sourceId, fav.vodId) },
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

@Composable
private fun FavoriteCard(
    fav: FavoriteEntry,
    onOpen: () -> Unit,
    onRemove: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = CardSurfaceDark,
            border = BorderStroke(1.dp, BorderDark),
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f)
                .clip(RoundedCornerShape(12.dp))
                .clickable(onClick = onOpen)
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                PosterImage(
                    url = fav.vodPic,
                    title = fav.vodName,
                    modifier = Modifier.fillMaxSize()
                )
                if (fav.vodRemarks.isNotBlank()) {
                    Text(
                        text = fav.vodRemarks,
                        color = TextPrimary,
                        fontSize = 9.sp,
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

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = fav.vodName,
                color = TextPrimary,
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .weight(1f)
                    .clickable(onClick = onOpen)
            )
            Icon(
                imageVector = Icons.Rounded.Close,
                contentDescription = "取消收藏 ${fav.vodName}",
                tint = TextMuted,
                modifier = Modifier
                    .size(16.dp)
                    .clickable(onClick = onRemove)
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun HiddenSourceManagerSheet(
    sources: List<VideoSource>,
    activeSourceId: String,
    isPingingAll: Boolean,
    onDismiss: () -> Unit,
    onOpenAdd: () -> Unit,
    onOpenImport: () -> Unit,
    onPingAll: () -> Unit,
    onRequestResetDefaults: () -> Unit,
    onSelectActive: (String) -> Unit,
    onToggleSource: (String, Boolean) -> Unit,
    onPingSource: (String) -> Unit,
    onDeleteSource: (String) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = BackgroundDark,
        contentColor = TextPrimary,
        scrimColor = Color.Black.copy(alpha = 0.68f),
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
        dragHandle = {
            Box(
                modifier = Modifier
                    .padding(top = 12.dp, bottom = 6.dp)
                    .width(40.dp)
                    .height(4.dp)
                    .clip(CircleShape)
                    .background(TextMuted.copy(alpha = 0.4f))
            )
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 380.dp, max = 640.dp)
                .padding(horizontal = 20.dp)
                .navigationBarsPadding()
                .padding(bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // 顶部标题与隐藏收起按钮
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "隐藏资源管理",
                        color = TextPrimary,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "${sources.count { it.enabled }}/${sources.size} 已启用 · 关闭即重新隐藏",
                        color = TextMuted,
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "恢复默认",
                        color = TextMuted,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable(onClick = onRequestResetDefaults)
                            .padding(horizontal = 6.dp, vertical = 4.dp)
                    )
                    Surface(
                        shape = CircleShape,
                        color = CardSurfaceHigh,
                        modifier = Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .clickable(onClick = onDismiss)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                Icons.Rounded.Close,
                                contentDescription = "关闭并隐藏",
                                tint = TextMuted,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }

            // 快捷操作栏：新增源 / 导入 JSON / 全部测速
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Surface(
                    shape = CircleShape,
                    color = CardSurfaceHigh,
                    border = BorderStroke(1.dp, BorderDark),
                    modifier = Modifier
                        .weight(1f)
                        .clip(CircleShape)
                        .clickable(onClick = onOpenAdd)
                ) {
                    Row(
                        modifier = Modifier.padding(vertical = 10.dp, horizontal = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            Icons.Rounded.Add,
                            contentDescription = null,
                            tint = TextPrimary,
                            modifier = Modifier.size(15.dp)
                        )
                        Spacer(Modifier.width(3.dp))
                        Text("新增源", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary)
                    }
                }

                Surface(
                    shape = CircleShape,
                    color = ElectricViolet,
                    modifier = Modifier
                        .weight(1f)
                        .clip(CircleShape)
                        .clickable(onClick = onOpenImport)
                ) {
                    Box(
                        modifier = Modifier.padding(vertical = 10.dp, horizontal = 8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("导入 JSON", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = OnPrimaryDark)
                    }
                }

                Surface(
                    shape = CircleShape,
                    color = CardSurfaceHigh,
                    border = BorderStroke(1.dp, BorderDark),
                    modifier = Modifier
                        .weight(1f)
                        .clip(CircleShape)
                        .clickable(enabled = !isPingingAll, onClick = onPingAll)
                ) {
                    Row(
                        modifier = Modifier.padding(vertical = 10.dp, horizontal = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            Icons.Rounded.Speed,
                            contentDescription = null,
                            tint = AuroraCyan,
                            modifier = Modifier.size(15.dp)
                        )
                        Spacer(Modifier.width(3.dp))
                        Text(
                            text = if (isPingingAll) "测速中" else "全部测速",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = TextPrimary
                        )
                    }
                }
            }

            // 已配置资源列表（仅在隐藏抽屉内展示）
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.weight(1f)
            ) {
                items(sources, key = { it.id }) { source ->
                    SourceRow(
                        source = source,
                        isActiveHome = source.id == activeSourceId,
                        onSetHome = { onSelectActive(source.id) },
                        onToggle = { onToggleSource(source.id, it) },
                        onPing = { onPingSource(source.id) },
                        onDelete = { onDeleteSource(source.id) }
                    )
                }
            }
        }
    }
}

@Composable
private fun SourceRow(
    source: VideoSource,
    isActiveHome: Boolean,
    onSetHome: () -> Unit,
    onToggle: (Boolean) -> Unit,
    onPing: () -> Unit,
    onDelete: () -> Unit
) {
    val (badgeText, badgeBg, badgeFg) = when {
        source.status == "testing" -> Triple("测速中...", SurfaceHighestDark, TextMuted)
        source.status == "timeout" -> Triple("超时失效", ErrorContainerDark, OnErrorContainerDark)
        source.status == "slow" -> Triple("${source.latencyMs ?: 1500}ms 较慢", StatusWarning.copy(alpha = 0.16f), StatusWarning)
        source.latencyMs != null -> Triple("${source.latencyMs}ms 正常", StatusOnline.copy(alpha = 0.16f), StatusOnline)
        else -> Triple("点击测速", SurfaceHighestDark, TextMuted)
    }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = CardSurfaceDark,
        border = BorderStroke(1.dp, if (isActiveHome) ElectricViolet.copy(alpha = 0.65f) else BorderDark),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 8.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = source.name,
                        color = if (source.enabled) TextPrimary else TextMuted,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (isActiveHome) {
                        Surface(
                            shape = RoundedCornerShape(4.dp),
                            color = ElectricViolet.copy(alpha = 0.2f)
                        ) {
                            Text(
                                text = "当前首页",
                                color = ElectricViolet,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                            )
                        }
                    }
                }
                Text(
                    text = source.apiUrl,
                    color = TextMuted,
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(2.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = badgeBg,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .clickable(onClick = onPing)
                    ) {
                        Text(
                            text = badgeText,
                            color = badgeFg,
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                        )
                    }
                    if (!isActiveHome && source.enabled) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = CardSurfaceHigh,
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .clickable(onClick = onSetHome)
                        ) {
                            Text(
                                text = "设为首页",
                                color = TextMuted,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                            )
                        }
                    }
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Switch(
                    checked = source.enabled,
                    onCheckedChange = onToggle,
                    colors = SwitchDefaults.colors(
                        checkedTrackColor = ElectricViolet,
                        checkedThumbColor = OnPrimaryDark
                    )
                )
                IconButton(onClick = onDelete) {
                    Icon(
                        Icons.Rounded.Delete,
                        contentDescription = "删除",
                        tint = TextMuted,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}
