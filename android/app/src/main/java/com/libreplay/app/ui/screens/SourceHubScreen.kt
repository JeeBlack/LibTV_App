package com.libreplay.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.libreplay.app.data.model.VideoSource
import com.libreplay.app.ui.theme.*
import com.libreplay.app.ui.viewmodel.MainViewModel

@Composable
fun SourceHubScreen(
    viewModel: MainViewModel,
    onOpenDetail: (sourceId: String, vodId: String) -> Unit
) {
    val sources by viewModel.sources.collectAsState()
    val history by viewModel.history.collectAsState()
    val favorites by viewModel.favorites.collectAsState()

    var showAddDialog by remember { mutableStateOf(false) }
    var showImportDialog by remember { mutableStateOf(false) }
    var newName by remember { mutableStateOf("") }
    var newUrl by remember { mutableStateOf("") }
    var importJson by remember { mutableStateOf("") }
    var importError by remember { mutableStateOf<String?>(null) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(BackgroundDark)
            .statusBarsPadding(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 100.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        // 顶部标题
        item {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(ElectricViolet.copy(alpha = 0.25f)),
                    contentAlignment = Alignment.Center
                ) {
                    Text("L", color = ElectricViolet, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                }
                Column {
                    Text("我的 · Source Hub", color = TextPrimary, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                    Text("本地配置 · 无需登录", color = TextMuted, fontSize = 12.sp)
                }
            }
        }

        // 继续观看
        item {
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
                            modifier = Modifier.clickable { viewModel.clearHistory() }
                        )
                    }
                }
                if (history.isEmpty()) {
                    Text("暂无观看记录", color = TextMuted, fontSize = 12.sp)
                } else {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        items(history, key = { "${it.sourceId}_${it.vodId}" }) { item ->
                            Column(
                                modifier = Modifier
                                    .width(180.dp)
                                    .clickable { onOpenDetail(item.sourceId, item.vodId) },
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                AsyncImage(
                                    model = item.vodPic,
                                    contentDescription = item.vodName,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .aspectRatio(16f / 9f)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(CardSurfaceDark)
                                )
                                Text(
                                    text = "《${item.vodName}》· ${item.episodeTitle}",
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

        // 我的收藏
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("我的收藏（${favorites.size}）", color = TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                if (favorites.isEmpty()) {
                    Text("暂无收藏影片", color = TextMuted, fontSize = 12.sp)
                } else {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(favorites, key = { "${it.sourceId}_${it.vodId}" }) { fav ->
                            Column(
                                modifier = Modifier
                                    .width(96.dp)
                                    .clickable { onOpenDetail(fav.sourceId, fav.vodId) },
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                AsyncImage(
                                    model = fav.vodPic,
                                    contentDescription = fav.vodName,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .aspectRatio(2f / 3f)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(CardSurfaceDark)
                                )
                                Text(
                                    text = fav.vodName,
                                    color = TextPrimary,
                                    fontSize = 11.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }

        // 视频源管理中心操作按钮
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("视频源管理", color = TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                    Text(
                        text = "${sources.count { it.enabled }}/${sources.size} 已启用",
                        color = TextMuted,
                        fontSize = 12.sp
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(
                        onClick = { showAddDialog = true },
                        colors = ButtonDefaults.buttonColors(containerColor = CardSurfaceHigh),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("新增源", fontSize = 12.sp, color = TextPrimary)
                    }
                    Button(
                        onClick = { showImportDialog = true },
                        colors = ButtonDefaults.buttonColors(containerColor = ElectricViolet),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("导入 JSON 源", fontSize = 12.sp, color = Color(0xFF0B0035), fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        // 数据源列表
        items(sources, key = { it.id }) { source ->
            SourceRow(
                source = source,
                onToggle = { viewModel.toggleSourceEnabled(source.id, it) },
                onPing = { viewModel.pingSource(source.id) },
                onDelete = { viewModel.deleteSource(source.id) }
            )
        }
    }

    // 手动新增源弹窗
    if (showAddDialog) {
        AlertDialog(
            onDismissRequest = { showAddDialog = false },
            containerColor = CardSurfaceDark,
            title = { Text("新增 CMS 数据源", color = TextPrimary) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = newName,
                        onValueChange = { newName = it },
                        label = { Text("站点名称") },
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = newUrl,
                        onValueChange = { newUrl = it },
                        label = { Text("API URL (api.php/provide/vod/)") },
                        singleLine = true
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.addSource(newName, newUrl)
                    newName = ""
                    newUrl = ""
                    showAddDialog = false
                }) { Text("保存", color = ElectricViolet) }
            },
            dismissButton = {
                TextButton(onClick = { showAddDialog = false }) { Text("取消", color = TextMuted) }
            }
        )
    }

    // 批量 JSON 导入弹窗
    if (showImportDialog) {
        AlertDialog(
            onDismissRequest = { showImportDialog = false },
            containerColor = CardSurfaceDark,
            title = { Text("批量导入 JSON 订阅源", color = TextPrimary) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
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
                        .onSuccess {
                            importJson = ""
                            importError = null
                            showImportDialog = false
                        }
                        .onFailure { importError = it.message }
                }) { Text("解析导入", color = ElectricViolet) }
            },
            dismissButton = {
                TextButton(onClick = { showImportDialog = false }) { Text("取消", color = TextMuted) }
            }
        )
    }
}

@Composable
private fun SourceRow(
    source: VideoSource,
    onToggle: (Boolean) -> Unit,
    onPing: () -> Unit,
    onDelete: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = CardSurfaceDark,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(source.name, color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(source.apiUrl, color = TextMuted, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(4.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.clickable(onClick = onPing)
                ) {
                    Icon(Icons.Rounded.Speed, contentDescription = "测速", tint = StatusOnline, modifier = Modifier.size(14.dp))
                    Text(
                        text = when {
                            source.status == "testing" -> "测速中..."
                            source.status == "timeout" -> "超时失效"
                            source.latencyMs != null -> "${source.latencyMs}ms"
                            else -> "点击测速"
                        },
                        color = when (source.status) {
                            "timeout" -> StatusError
                            "online" -> StatusOnline
                            else -> TextMuted
                        },
                        fontSize = 11.sp
                    )
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Switch(
                    checked = source.enabled,
                    onCheckedChange = onToggle,
                    colors = SwitchDefaults.colors(checkedTrackColor = ElectricViolet)
                )
                IconButton(onClick = onDelete) {
                    Icon(Icons.Rounded.Delete, contentDescription = "删除", tint = TextMuted, modifier = Modifier.size(18.dp))
                }
            }
        }
    }
}
