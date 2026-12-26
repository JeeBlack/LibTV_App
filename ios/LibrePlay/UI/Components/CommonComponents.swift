import AVKit
import SwiftUI
import UIKit

/// 与设计稿一致的 LibrePlay 双层播放三角品牌图标
public struct LibrePlayLogo: View {
    public var size: CGFloat = 28

    public init(size: CGFloat = 28) {
        self.size = size
    }

    public var body: some View {
        Canvas { context, canvasSize in
            let w = canvasSize.width
            let h = canvasSize.height
            let r = w * (9.0 / 32.0)

            let bgRect = CGRect(origin: .zero, size: canvasSize)
            context.fill(
                Path(roundedRect: bgRect, cornerRadius: r),
                with: .color(LibreTheme.cardSurfaceDark)
            )

            var primaryTriangle = Path()
            primaryTriangle.move(to: CGPoint(x: w * (11.0 / 32.0), y: h * (9.5 / 32.0)))
            primaryTriangle.addLine(to: CGPoint(x: w * (23.0 / 32.0), y: h * (16.0 / 32.0)))
            primaryTriangle.addLine(to: CGPoint(x: w * (11.0 / 32.0), y: h * (22.5 / 32.0)))
            primaryTriangle.closeSubpath()
            context.fill(primaryTriangle, with: .color(LibreTheme.electricViolet))

            var accentTriangle = Path()
            accentTriangle.move(to: CGPoint(x: w * (11.0 / 32.0), y: h * (9.5 / 32.0)))
            accentTriangle.addLine(to: CGPoint(x: w * (17.0 / 32.0), y: h * (16.0 / 32.0)))
            accentTriangle.addLine(to: CGPoint(x: w * (11.0 / 32.0), y: h * (22.5 / 32.0)))
            accentTriangle.closeSubpath()
            context.fill(accentTriangle, with: .color(LibreTheme.auroraCyan.opacity(0.85)))
        }
        .frame(width: size, height: size)
    }
}

/// 零第三方依赖的异步海报加载器（内存 NSCache + 100MB 磁盘 URLCache + Mobile UA）
private final class PosterImageLoader {
    static let shared = PosterImageLoader()

    private let memoryCache: NSCache<NSString, UIImage> = {
        let c = NSCache<NSString, UIImage>()
        c.countLimit = 180
        c.totalCostLimit = 64 * 1024 * 1024
        return c
    }()

    private let session: URLSession = {
        let config = URLSessionConfiguration.default
        config.urlCache = URLCache(
            memoryCapacity: 32 * 1024 * 1024,
            diskCapacity: 100 * 1024 * 1024,
            diskPath: "libreplay_poster_cache"
        )
        config.requestCachePolicy = .returnCacheDataElseLoad
        config.timeoutIntervalForRequest = 10
        config.httpAdditionalHeaders = [
            "User-Agent": CmsRepository.mobileUserAgent
        ]
        return URLSession(configuration: config)
    }()

    func cachedImage(for urlString: String) -> UIImage? {
        memoryCache.object(forKey: urlString as NSString)
    }

    func load(urlString: String) async -> UIImage? {
        if let hit = cachedImage(for: urlString) {
            return hit
        }
        guard let url = URL(string: urlString) else { return nil }
        var req = URLRequest(url: url)
        req.setValue(CmsRepository.mobileUserAgent, forHTTPHeaderField: "User-Agent")
        guard let (data, resp) = try? await session.data(for: req),
              let http = resp as? HTTPURLResponse,
              (200...299).contains(http.statusCode),
              let image = UIImage(data: data) else {
            return nil
        }
        memoryCache.setObject(image, forKey: urlString as NSString, cost: data.count)
        return image
    }
}

/// 统一海报图片组件：支持失败优雅降级（深紫渐变占位卡片 + 片名）与顶部对齐防裁切人像
public struct PosterImage: View {
    public let url: String
    public let title: String
    public var alignment: Alignment = .center
    public var showFallbackTitle: Bool = true

    @State private var loadedImage: UIImage?
    @State private var didFail: Bool = false

    public init(
        url: String,
        title: String,
        alignment: Alignment = .center,
        showFallbackTitle: Bool = true
    ) {
        self.url = url
        self.title = title
        self.alignment = alignment
        self.showFallbackTitle = showFallbackTitle
    }

    public var body: some View {
        GeometryReader { geo in
            ZStack {
                LinearGradient(
                    colors: [Color(hex: 0x231B3B), LibreTheme.cardSurfaceDark, LibreTheme.backgroundDark],
                    startPoint: .topLeading,
                    endPoint: .bottomTrailing
                )

                if let uiImage = loadedImage ?? PosterImageLoader.shared.cachedImage(for: url) {
                    Image(uiImage: uiImage)
                        .resizable()
                        .scaledToFill()
                        .frame(width: geo.size.width, height: geo.size.height, alignment: alignment)
                        .clipped()
                } else if didFail || url.isEmpty {
                    VStack(spacing: 6) {
                        Image(systemName: "film")
                            .font(.system(size: 20, weight: .medium))
                            .foregroundColor(LibreTheme.electricViolet.opacity(0.78))
                        if showFallbackTitle && !title.isEmpty {
                            Text(title)
                                .font(.system(size: 11, weight: .medium))
                                .foregroundColor(LibreTheme.textMuted)
                                .lineLimit(2)
                                .multilineTextAlignment(.center)
                                .padding(.horizontal, 8)
                        }
                    }
                }
            }
            .frame(width: geo.size.width, height: geo.size.height)
            .clipped()
        }
        .task(id: url) {
            guard !url.isEmpty else {
                didFail = true
                return
            }
            if let hit = PosterImageLoader.shared.cachedImage(for: url) {
                loadedImage = hit
                didFail = false
                return
            }
            didFail = false
            loadedImage = nil
            if let img = await PosterImageLoader.shared.load(urlString: url) {
                if !Task.isCancelled {
                    loadedImage = img
                }
            } else if !Task.isCancelled {
                didFail = true
            }
        }
    }
}

public enum MainTab: String, CaseIterable {
    case home
    case search
    case sourceHub
}

/// 贴合设计稿的底部悬浮胶囊导航栏（探索 / 搜索 / 我的），精准避让 iPhone 17 底部 Home Indicator
public struct FloatingBottomNav: View {
    public let activeTab: MainTab
    public let isWide: Bool
    public let onSelect: (MainTab) -> Void

    public init(activeTab: MainTab, isWide: Bool, onSelect: @escaping (MainTab) -> Void) {
        self.activeTab = activeTab
        self.isWide = isWide
        self.onSelect = onSelect
    }

    public var body: some View {
        HStack(spacing: isWide ? 6 : 4) {
            navItem(tab: .home, title: "探索", systemImage: "house.fill")
            navItem(tab: .search, title: "搜索", systemImage: "magnifyingglass")
            navItem(tab: .sourceHub, title: "我的", systemImage: "person.fill")
        }
        .padding(.horizontal, 8)
        .padding(.vertical, 6)
        .background(
            Capsule()
                .fill(LibreTheme.cardSurfaceDark.opacity(0.95))
                .overlay(Capsule().stroke(LibreTheme.borderDark, lineWidth: 1))
                .shadow(color: Color.black.opacity(0.45), radius: 14, x: 0, y: 6)
        )
        .padding(.bottom, isWide ? 18 : 10)
    }

    private func navItem(tab: MainTab, title: String, systemImage: String) -> some View {
        let selected = activeTab == tab
        return Button {
            Haptics.selection()
            onSelect(tab)
        } label: {
            HStack(spacing: 6) {
                Image(systemName: systemImage)
                    .font(.system(size: 14, weight: .semibold))
                Text(title)
                    .font(.system(size: 12, weight: .semibold))
            }
            .foregroundColor(selected ? LibreTheme.onPrimaryDark : LibreTheme.textMuted)
            .padding(.horizontal, isWide ? 22 : 17)
            .padding(.vertical, 9)
            .background(
                Capsule()
                    .fill(selected ? LibreTheme.electricViolet : Color.clear)
            )
            .contentShape(Capsule())
        }
        .buttonStyle(.plain)
    }
}

public struct ToastOverlay: View {
    public let message: String?

    public init(message: String?) {
        self.message = message
    }

    public var body: some View {
        if let message, !message.isEmpty {
            Text(message)
                .font(.system(size: 12, weight: .medium))
                .foregroundColor(LibreTheme.textPrimary)
                .lineLimit(1)
                .padding(.horizontal, 16)
                .padding(.vertical, 9)
                .background(
                    Capsule()
                        .fill(LibreTheme.cardSurfaceHigh.opacity(0.96))
                        .overlay(Capsule().stroke(LibreTheme.borderDark, lineWidth: 1))
                        .shadow(color: Color.black.opacity(0.4), radius: 8, x: 0, y: 4)
                )
                .transition(.opacity.combined(with: .move(edge: .bottom)))
        }
    }
}

/// 原生 AirPlay 隔空播放按钮（融入暗黑播放器 HUD）
public struct AirPlayButton: UIViewRepresentable {
    public var tintColor: UIColor = UIColor(red: 0.94, green: 0.95, blue: 0.97, alpha: 1.0)
    public var activeTintColor: UIColor = UIColor(red: 0.49, green: 0.36, blue: 1.0, alpha: 1.0)

    public init() {}

    public func makeUIView(context: Context) -> AVRoutePickerView {
        let picker = AVRoutePickerView()
        picker.tintColor = tintColor
        picker.activeTintColor = activeTintColor
        picker.prioritizesVideoDevices = true
        return picker
    }

    public func updateUIView(_ uiView: AVRoutePickerView, context: Context) {
        uiView.tintColor = tintColor
        uiView.activeTintColor = activeTintColor
    }
}
