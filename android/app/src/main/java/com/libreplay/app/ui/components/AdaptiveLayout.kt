package com.libreplay.app.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

enum class ScreenWidthClass {
    Compact,   // < 600dp（手机 / 平板浮窗）
    Medium,    // 600..839dp（折叠屏 / 平板二分屏）
    Expanded,  // 840..1199dp（13.2 寸平板竖屏 / 常规横屏平板）
    Large      // >= 1200dp（OPPO Pad 4 Pro 13.2 寸横屏等大平板）
}

@Immutable
data class AdaptiveLayoutSpec(
    val widthDp: Int,
    val heightDp: Int,
    val smallestWidthDp: Int,
    val widthClass: ScreenWidthClass
) {
    /** 设备物理形态为平板（smallestScreenWidthDp >= 600），用于决定是否解除强制竖屏 */
    val isTabletDevice: Boolean get() = smallestWidthDp >= 600

    /** 当前窗口处于宽屏态（横屏平板 / 13.2 寸竖屏平板） */
    val isWideWindow: Boolean get() = widthClass == ScreenWidthClass.Expanded || widthClass == ScreenWidthClass.Large

    /** 当前窗口处于横屏形态 */
    val isLandscape: Boolean get() = widthDp > heightDp

    /** 详情页左右双栏：横屏且宽度充足（适配 13.2 寸横屏及常规横屏平板） */
    val useDetailTwoPane: Boolean get() = widthDp >= 900 && isLandscape

    /** Source Hub 双栏：宽度 >= 900dp（OPPO Pad 4 Pro 横竖屏均可优雅分栏） */
    val useHubTwoPane: Boolean get() = widthDp >= 900

    /** 搜索结果双列网格 */
    val useSearchTwoColumn: Boolean get() = widthDp >= 720

    /** 首页海报网格列数：手机 3 / 中屏分屏 4 / 13.2 寸竖屏 5 / 13.2 寸横屏 6 */
    val homeGridColumns: Int
        get() = when (widthClass) {
            ScreenWidthClass.Compact -> 3
            ScreenWidthClass.Medium -> 4
            ScreenWidthClass.Expanded -> 5
            ScreenWidthClass.Large -> 6
        }

    /** 内容区左右安全边距 */
    val horizontalPadding: Dp
        get() = when (widthClass) {
            ScreenWidthClass.Compact -> 16.dp
            ScreenWidthClass.Medium -> 24.dp
            ScreenWidthClass.Expanded -> 28.dp
            ScreenWidthClass.Large -> 32.dp
        }

    /** 宽屏内容最大宽度，避免 13.2 寸大屏内容过度拉宽 */
    val contentMaxWidth: Dp
        get() = when (widthClass) {
            ScreenWidthClass.Compact -> Dp.Unspecified
            ScreenWidthClass.Medium -> 840.dp
            ScreenWidthClass.Expanded -> 1120.dp
            ScreenWidthClass.Large -> 1320.dp
        }
}

@Composable
fun rememberAdaptiveLayoutSpec(): AdaptiveLayoutSpec {
    val config = LocalConfiguration.current
    val widthDp = config.screenWidthDp
    val heightDp = config.screenHeightDp
    val smallestWidthDp = config.smallestScreenWidthDp

    return remember(widthDp, heightDp, smallestWidthDp) {
        val widthClass = when {
            widthDp < 600 -> ScreenWidthClass.Compact
            widthDp < 840 -> ScreenWidthClass.Medium
            widthDp < 1200 -> ScreenWidthClass.Expanded
            else -> ScreenWidthClass.Large
        }
        AdaptiveLayoutSpec(
            widthDp = widthDp,
            heightDp = heightDp,
            smallestWidthDp = smallestWidthDp,
            widthClass = widthClass
        )
    }
}
