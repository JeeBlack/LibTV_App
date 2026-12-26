import SwiftUI
import UIKit

public enum ScreenWidthClass: Equatable {
    case compact   // < 600pt（iPhone 17 / 17 Air / 17 Pro / 17 Pro Max 竖屏及 iPad 窄浮窗）
    case medium    // 600..839pt（iPad 二分屏 / iPad Mini 竖屏）
    case expanded  // 840..1199pt（iPad 11" 横屏 / iPad 13" 竖屏）
    case large     // >= 1200pt（iPad Pro 13" 横屏）
}

public struct AdaptiveLayoutSpec: Equatable {
    public let width: CGFloat
    public let height: CGFloat
    public let isIPadDevice: Bool
    public let widthClass: ScreenWidthClass

    public init(size: CGSize, isIPadDevice: Bool = UIDevice.current.userInterfaceIdiom == .pad) {
        self.width = size.width
        self.height = size.height
        self.isIPadDevice = isIPadDevice
        if size.width < 600 {
            self.widthClass = .compact
        } else if size.width < 840 {
            self.widthClass = .medium
        } else if size.width < 1200 {
            self.widthClass = .expanded
        } else {
            self.widthClass = .large
        }
    }

    /// iPhone 17 / 17 Air / 17 Pro / 17 Pro Max 属于 6.3"~6.9" 大屏（逻辑宽 402~440pt）
    public var isModernLargePhone: Bool {
        !isIPadDevice && width >= 395 && width < 600
    }

    public var isWideWindow: Bool {
        widthClass == .expanded || widthClass == .large
    }

    public var isLandscape: Bool {
        width > height
    }

    /// 详情页左右双栏：iPad 横屏宽窗（>= 900pt 且横屏）
    public var useDetailTwoPane: Bool {
        isIPadDevice && width >= 900 && isLandscape
    }

    /// 我的 · Source Hub 双栏：宽度 >= 900pt
    public var useHubTwoPane: Bool {
        width >= 900
    }

    /// 搜索结果双列网格
    public var useSearchTwoColumn: Bool {
        width >= 720
    }

    /// 首页海报墙列数：iPhone 17 系列 3 列 / 中屏分屏 4 列 / iPad 竖屏 5 列 / iPad 13" 横屏 6 列
    public var homeGridColumns: Int {
        switch widthClass {
        case .compact: return 3
        case .medium: return 4
        case .expanded: return 5
        case .large: return 6
        }
    }

    /// 竖屏/单栏详情页选集列数：iPhone 17 系列 402~440pt 适配 5 列更舒展，小屏 4 列，iPad 6~8 列
    public var singlePaneEpisodeColumns: Int {
        switch widthClass {
        case .compact: return isModernLargePhone ? 5 : 4
        case .medium: return 6
        case .expanded, .large: return 8
        }
    }

    public var horizontalPadding: CGFloat {
        switch widthClass {
        case .compact: return isModernLargePhone ? 16 : 14
        case .medium: return 24
        case .expanded: return 28
        case .large: return 32
        }
    }

    public var contentMaxWidth: CGFloat {
        switch widthClass {
        case .compact: return .infinity
        case .medium: return 840
        case .expanded: return 1120
        case .large: return 1320
        }
    }
}
