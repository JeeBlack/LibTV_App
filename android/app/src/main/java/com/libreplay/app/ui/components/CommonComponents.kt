package com.libreplay.app.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.libreplay.app.ui.theme.*

/**
 * 与设计稿一致的 LibrePlay 品牌图标（深色圆角底座 + 紫罗兰/极光青双层播放三角）
 */
@Composable
fun LibrePlayLogo(
    size: Dp = 28.dp,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val r = w * (9f / 32f)
        drawRoundRect(
            color = CardSurfaceDark,
            cornerRadius = CornerRadius(r, r)
        )
        val primaryTriangle = Path().apply {
            moveTo(w * (11f / 32f), h * (9.5f / 32f))
            lineTo(w * (23f / 32f), h * (16f / 32f))
            lineTo(w * (11f / 32f), h * (22.5f / 32f))
            close()
        }
        drawPath(primaryTriangle, color = ElectricViolet)

        val accentTriangle = Path().apply {
            moveTo(w * (11f / 32f), h * (9.5f / 32f))
            lineTo(w * (17f / 32f), h * (16f / 32f))
            lineTo(w * (11f / 32f), h * (22.5f / 32f))
            close()
        }
        drawPath(accentTriangle, color = AuroraCyan.copy(alpha = 0.85f))
    }
}

/**
 * 统一海报图片组件：支持失败优雅降级（深紫渐变占位卡片 + 片名），避免空白灰块
 */
@Composable
fun PosterImage(
    url: String,
    title: String,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop,
    alignment: Alignment = Alignment.Center,
    showFallbackTitle: Boolean = true
) {
    var loadFailed by remember(url) { mutableStateOf(url.isBlank()) }
    val context = LocalContext.current

    Box(
        modifier = modifier.background(
            Brush.linearGradient(
                listOf(Color(0xFF231B3B), CardSurfaceDark, BackgroundDark)
            )
        ),
        contentAlignment = Alignment.Center
    ) {
        if (!loadFailed) {
            AsyncImage(
                model = remember(url) {
                    ImageRequest.Builder(context)
                        .data(url)
                        .crossfade(true)
                        .addHeader(
                            "User-Agent",
                            "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0 Mobile Safari/537.36"
                        )
                        .build()
                },
                contentDescription = title,
                contentScale = contentScale,
                alignment = alignment,
                onError = { loadFailed = true },
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(10.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.Movie,
                    contentDescription = null,
                    tint = ElectricViolet.copy(alpha = 0.78f),
                    modifier = Modifier.size(24.dp)
                )
                if (showFallbackTitle && title.isNotBlank()) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = title,
                        color = TextMuted,
                        fontSize = 11.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center,
                        lineHeight = 14.sp
                    )
                }
            }
        }
    }
}

/**
 * 贴合设计稿的底部悬浮胶囊导航栏（探索 / 搜索 / 我的）
 */
@Composable
fun FloatingBottomNav(
    activeRoute: String?,
    onNavigate: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val spec = rememberAdaptiveLayoutSpec()
    val itemHorizontalPadding = if (spec.isWideWindow) 22.dp else 16.dp

    Box(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(bottom = if (spec.isWideWindow) 18.dp else 14.dp),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            shape = CircleShape,
            color = CardSurfaceDark.copy(alpha = 0.94f),
            border = BorderStroke(1.dp, BorderDark),
            shadowElevation = 12.dp
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(if (spec.isWideWindow) 6.dp else 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FloatingNavItem(
                    label = "探索",
                    icon = Icons.Rounded.Home,
                    selected = activeRoute == "home",
                    horizontalPadding = itemHorizontalPadding,
                    onClick = { onNavigate("home") }
                )
                FloatingNavItem(
                    label = "搜索",
                    icon = Icons.Rounded.Search,
                    selected = activeRoute == "search",
                    horizontalPadding = itemHorizontalPadding,
                    onClick = { onNavigate("search") }
                )
                FloatingNavItem(
                    label = "我的",
                    icon = Icons.Rounded.Person,
                    selected = activeRoute == "source_hub",
                    horizontalPadding = itemHorizontalPadding,
                    onClick = { onNavigate("source_hub") }
                )
            }
        }
    }
}

@Composable
private fun FloatingNavItem(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    horizontalPadding: Dp = 16.dp,
    onClick: () -> Unit
) {
    Surface(
        shape = CircleShape,
        color = if (selected) ElectricViolet else Color.Transparent,
        modifier = Modifier
            .clip(CircleShape)
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = horizontalPadding, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (selected) OnPrimaryDark else TextMuted,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = label,
                color = if (selected) OnPrimaryDark else TextMuted,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

@Composable
fun ToastOverlay(
    message: String?,
    modifier: Modifier = Modifier
) {
    AnimatedVisibility(
        visible = !message.isNullOrBlank(),
        enter = fadeIn(),
        exit = fadeOut(),
        modifier = modifier
    ) {
        Surface(
            shape = CircleShape,
            color = CardSurfaceHigh.copy(alpha = 0.96f),
            border = BorderStroke(1.dp, BorderDark),
            shadowElevation = 8.dp
        ) {
            Text(
                text = message.orEmpty(),
                color = TextPrimary,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
            )
        }
    }
}
