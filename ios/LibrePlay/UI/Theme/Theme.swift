import SwiftUI
import UIKit

/// 严格对齐设计稿与 Android v1.0.1 的暗黑紫罗兰/极光青色板
public enum LibreTheme {
    public static let backgroundDark = Color(hex: 0x0F1115)
    public static let surfaceLowestDark = Color(hex: 0x0A0C0F)
    public static let cardSurfaceDark = Color(hex: 0x1A1D24)
    public static let cardSurfaceHigh = Color(hex: 0x22262F)
    public static let surfaceHighestDark = Color(hex: 0x2C313C)
    public static let borderDark = Color(hex: 0x2C313C)

    public static let electricViolet = Color(hex: 0x7C5CFF)
    public static let onPrimaryDark = Color(hex: 0x0B0035)
    public static let primaryContainerDark = Color(hex: 0x31009A)
    public static let onPrimaryContainerDark = Color(hex: 0xE6DEFF)
    public static let auroraCyan = Color(hex: 0x00E5FF)

    public static let statusOnline = Color(hex: 0x22C55E)
    public static let statusWarning = Color(hex: 0xF59E0B)
    public static let statusError = Color(hex: 0xFF5449)

    public static let textPrimary = Color(hex: 0xF0F2F7)
    public static let textMuted = Color(hex: 0xA8ADB8)
    public static let outlineMuted = Color(hex: 0x6E7485)
}

public extension Color {
    init(hex: UInt32, alpha: Double = 1.0) {
        let r = Double((hex >> 16) & 0xFF) / 255.0
        let g = Double((hex >> 8) & 0xFF) / 255.0
        let b = Double(hex & 0xFF) / 255.0
        self.init(.sRGB, red: r, green: g, blue: b, opacity: alpha)
    }
}

public enum Haptics {
    public static func light() {
        UIImpactFeedbackGenerator(style: .light).impactOccurred()
    }

    public static func medium() {
        UIImpactFeedbackGenerator(style: .medium).impactOccurred()
    }

    public static func selection() {
        UISelectionFeedbackGenerator().selectionChanged()
    }
}
