import SwiftUI

public struct HomeView: View {
    @ObservedObject public var viewModel: AppViewModel
    public let spec: AdaptiveLayoutSpec
    public let onOpenSearch: () -> Void
    public let onOpenDetail: (VodItem) -> Void

    public init(
        viewModel: AppViewModel,
        spec: AdaptiveLayoutSpec,
        onOpenSearch: @escaping () -> Void,
        onOpenDetail: @escaping (VodItem) -> Void
    ) {
        self.viewModel = viewModel
        self.spec = spec
        self.onOpenSearch = onOpenSearch
        self.onOpenDetail = onOpenDetail
    }

    private var activeSource: VideoSource {
        viewModel.getActiveSource()
    }

    private var heroItem: VodItem? {
        viewModel.activeTypeId.isEmpty ? viewModel.homeItems.first : nil
    }

    private var gridItems: [VodItem] {
        if heroItem != nil && viewModel.homeItems.count > 1 {
            return Array(viewModel.homeItems.dropFirst())
        }
        return viewModel.homeItems
    }

    public var body: some View {
        VStack(spacing: 0) {
            // 居中容器，适配 iPhone 17 全宽与 iPad 最大 1320pt
            VStack(spacing: 0) {
                topHeader
                categoryStrip
                contentBody
            }
            .frame(maxWidth: spec.contentMaxWidth)
            .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .top)
        }
        .background(LibreTheme.backgroundDark.ignoresSafeArea())
    }

    // MARK: - Top Header

    private var topHeader: some View {
        HStack(spacing: 10) {
            HStack(spacing: 8) {
                LibrePlayLogo(size: 28)
                Text("LibrePlay")
                    .font(.system(size: 18, weight: .bold))
                    .foregroundColor(LibreTheme.textPrimary)
            }

            // 主源下拉切换胶囊
            Menu {
                ForEach(viewModel.sources.filter { $0.enabled }) { source in
                    Button {
                        Haptics.selection()
                        viewModel.selectActiveSource(source.id)
                    } label: {
                        HStack {
                            Text(source.name)
                            if let ms = source.latencyMs {
                                Text(" (\(ms)ms)")
                            }
                            if source.id == activeSource.id {
                                Image(systemName: "checkmark")
                            }
                        }
                    }
                }
            } label: {
                HStack(spacing: 6) {
                    Circle()
                        .fill(statusColor(for: activeSource.status))
                        .frame(width: 7, height: 7)
                    Text(activeSource.name)
                        .font(.system(size: 12, weight: .medium))
                        .foregroundColor(LibreTheme.textPrimary)
                        .lineLimit(1)
                    Image(systemName: "chevron.down")
                        .font(.system(size: 10, weight: .semibold))
                        .foregroundColor(LibreTheme.textMuted)
                }
                .padding(.horizontal, 11)
                .padding(.vertical, 7)
                .frame(maxWidth: spec.isWideWindow ? 220 : 148, alignment: .leading)
                .background(
                    Capsule()
                        .fill(LibreTheme.cardSurfaceDark)
                        .overlay(Capsule().stroke(LibreTheme.borderDark, lineWidth: 1))
                )
            }

            Spacer(minLength: 4)

            Button {
                Haptics.light()
                onOpenSearch()
            } label: {
                Image(systemName: "magnifyingglass")
                    .font(.system(size: 15, weight: .semibold))
                    .foregroundColor(LibreTheme.textPrimary)
                    .frame(width: 38, height: 38)
                    .background(
                        Circle()
                            .fill(LibreTheme.cardSurfaceDark)
                            .overlay(Circle().stroke(LibreTheme.borderDark, lineWidth: 1))
                    )
            }
            .buttonStyle(.plain)
            .accessibilityLabel("搜索")
        }
        .padding(.horizontal, spec.horizontalPadding)
        .padding(.top, 8)
        .padding(.bottom, 10)
    }

    // MARK: - Category Chips

    private var categoryStrip: some View {
        ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: 8) {
                ForEach(viewModel.categories) { cat in
                    let selected = cat.typeId == viewModel.activeTypeId
                    Button {
                        Haptics.selection()
                        viewModel.selectCategory(cat.typeId)
                    } label: {
                        Text(cat.typeName)
                            .font(.system(size: 13, weight: .semibold))
                            .foregroundColor(selected ? LibreTheme.onPrimaryDark : LibreTheme.textMuted)
                            .padding(.horizontal, 15)
                            .padding(.vertical, 7)
                            .background(
                                Capsule()
                                    .fill(selected ? LibreTheme.electricViolet : LibreTheme.cardSurfaceDark)
                                    .overlay(
                                        Capsule().stroke(
                                            selected ? Color.clear : LibreTheme.borderDark,
                                            lineWidth: 1
                                        )
                                    )
                            )
                    }
                    .buttonStyle(.plain)
                }
            }
            .padding(.horizontal, spec.horizontalPadding)
            .padding(.vertical, 4)
        }
        .padding(.bottom, 6)
    }

    // MARK: - Content Body

    @ViewBuilder
    private var contentBody: some View {
        if let error = viewModel.homeError, viewModel.homeItems.isEmpty {
            VStack(spacing: 14) {
                Text("加载失败：\(error)")
                    .font(.system(size: 13))
                    .foregroundColor(LibreTheme.statusError)
                    .multilineTextAlignment(.center)
                Button {
                    viewModel.retryHome()
                } label: {
                    Text("重新加载")
                        .font(.system(size: 13, weight: .semibold))
                        .foregroundColor(LibreTheme.onPrimaryDark)
                        .padding(.horizontal, 20)
                        .padding(.vertical, 9)
                        .background(Capsule().fill(LibreTheme.electricViolet))
                }
                .buttonStyle(.plain)
            }
            .padding(.horizontal, 32)
            .frame(maxWidth: .infinity, maxHeight: .infinity)
        } else if viewModel.isHomeLoading && viewModel.homeItems.isEmpty {
            ProgressView()
                .progressViewStyle(CircularProgressViewStyle(tint: LibreTheme.electricViolet))
                .scaleEffect(1.1)
                .frame(maxWidth: .infinity, maxHeight: .infinity)
        } else if viewModel.homeItems.isEmpty {
            VStack(spacing: 10) {
                Image(systemName: "film.stack")
                    .font(.system(size: 30))
                    .foregroundColor(LibreTheme.textMuted)
                Text("当前分类暂无影片数据")
                    .font(.system(size: 13))
                    .foregroundColor(LibreTheme.textMuted)
            }
            .padding(.vertical, 36)
            .frame(maxWidth: 420)
            .background(
                RoundedRectangle(cornerRadius: 16)
                    .fill(LibreTheme.cardSurfaceDark)
                    .overlay(RoundedRectangle(cornerRadius: 16).stroke(LibreTheme.borderDark, lineWidth: 1))
            )
            .padding(.horizontal, spec.horizontalPadding)
            .frame(maxWidth: .infinity, maxHeight: .infinity)
        } else {
            ScrollViewReader { proxy in
                ScrollView(showsIndicators: false) {
                    VStack(alignment: .leading, spacing: spec.isWideWindow ? 18 : 14) {
                        Color.clear.frame(height: 1).id("home_top")

                        if let hero = heroItem {
                            HeroBannerCard(vod: hero, spec: spec) {
                                Haptics.light()
                                onOpenDetail(hero)
                            }
                        }

                        // 分区标题
                        HStack {
                            let sectionTitle = viewModel.activeTypeId.isEmpty
                                ? "正在热播"
                                : (viewModel.categories.first { $0.typeId == viewModel.activeTypeId }?.typeName ?? "影片列表")
                            Text(sectionTitle)
                                .font(.system(size: 16, weight: .bold))
                                .foregroundColor(LibreTheme.textPrimary)
                            Spacer()
                            Text("\(activeSource.name) · 共 \(gridItems.count) 部")
                                .font(.system(size: 11, design: .monospaced))
                                .foregroundColor(LibreTheme.textMuted)
                                .lineLimit(1)
                        }
                        .padding(.top, 2)

                        // 自适应 3 / 4 / 5 / 6 列海报网格
                        let spacing: CGFloat = spec.isWideWindow ? 14 : (spec.isModernLargePhone ? 11 : 10)
                        let columns = Array(
                            repeating: GridItem(.flexible(), spacing: spacing, alignment: .top),
                            count: spec.homeGridColumns
                        )

                        LazyVGrid(columns: columns, spacing: spec.isWideWindow ? 18 : 14) {
                            ForEach(Array(gridItems.enumerated()), id: \.element.id) { idx, vod in
                                PosterCard(vod: vod, isWide: spec.isWideWindow) {
                                    Haptics.light()
                                    onOpenDetail(vod)
                                }
                                .onAppear {
                                    if idx >= gridItems.count - 4 {
                                        viewModel.loadMoreHome()
                                    }
                                }
                            }
                        }

                        // 分页底部提示
                        HStack {
                            Spacer()
                            if viewModel.isLoadingMore {
                                HStack(spacing: 8) {
                                    ProgressView()
                                        .progressViewStyle(CircularProgressViewStyle(tint: LibreTheme.electricViolet))
                                        .scaleEffect(0.8)
                                    Text("正在加载更多影片...")
                                        .font(.system(size: 12))
                                        .foregroundColor(LibreTheme.textMuted)
                                }
                            } else if !viewModel.hasMore {
                                Text("已加载全部内容")
                                    .font(.system(size: 12))
                                    .foregroundColor(LibreTheme.textMuted.opacity(0.7))
                            }
                            Spacer()
                        }
                        .padding(.vertical, 10)
                    }
                    .padding(.horizontal, spec.horizontalPadding)
                    .padding(.bottom, 108)
                }
                .refreshable {
                    viewModel.retryHome()
                }
                .onChange(of: viewModel.activeSourceId) { _ in
                    proxy.scrollTo("home_top", anchor: .top)
                }
                .onChange(of: viewModel.activeTypeId) { _ in
                    proxy.scrollTo("home_top", anchor: .top)
                }
            }
        }
    }

    private func statusColor(for status: String) -> Color {
        switch status {
        case "online": return LibreTheme.statusOnline
        case "slow": return LibreTheme.statusWarning
        case "timeout": return LibreTheme.statusError
        default: return LibreTheme.statusOnline
        }
    }
}

// MARK: - Hero Banner Card（iPhone 17 满幅 16:9 顶对齐 / iPad 清晰 Spotlight 焦点卡）

private struct HeroBannerCard: View {
    let vod: VodItem
    let spec: AdaptiveLayoutSpec
    let onClick: () -> Void

    private var subtitleText: String {
        let score = normalizeScore(vod.vodScore)
        return [
            vod.vodYear.isEmpty ? nil : vod.vodYear,
            vod.typeName.isEmpty ? nil : vod.typeName,
            vod.vodArea.isEmpty ? nil : vod.vodArea,
            score.isEmpty ? nil : "\(score) 分"
        ]
        .compactMap { $0 }
        .joined(separator: " · ")
    }

    var body: some View {
        Button(action: onClick) {
            if !spec.isWideWindow {
                compactHero
            } else {
                wideSpotlightHero
            }
        }
        .buttonStyle(.plain)
    }

    private var compactHero: some View {
        ZStack(alignment: .bottom) {
            PosterImage(url: vod.vodPic, title: vod.vodName, alignment: .top, showFallbackTitle: false)

            LinearGradient(
                stops: [
                    .init(color: .clear, location: 0.0),
                    .init(color: LibreTheme.backgroundDark.opacity(0.42), location: 0.48),
                    .init(color: LibreTheme.backgroundDark.opacity(0.95), location: 1.0)
                ],
                startPoint: .top,
                endPoint: .bottom
            )

            HStack(alignment: .bottom, spacing: 12) {
                VStack(alignment: .leading, spacing: 4) {
                    Text(vod.vodName)
                        .font(.system(size: 19, weight: .bold))
                        .foregroundColor(LibreTheme.textPrimary)
                        .lineLimit(1)
                    if !subtitleText.isEmpty {
                        Text(subtitleText)
                            .font(.system(size: 12))
                            .foregroundColor(LibreTheme.textMuted)
                            .lineLimit(1)
                    }
                }
                Spacer(minLength: 4)
                heroPlayPill(isWide: false)
            }
            .padding(14)
        }
        .aspectRatio(16.0 / 9.0, contentMode: .fit)
        .clipShape(RoundedRectangle(cornerRadius: 16))
        .overlay(RoundedRectangle(cornerRadius: 16).stroke(LibreTheme.borderDark, lineWidth: 1))
    }

    private var wideSpotlightHero: some View {
        let height: CGFloat = spec.widthClass == .large ? 244 : 232
        return ZStack {
            PosterImage(url: vod.vodPic, title: vod.vodName, alignment: .top, showFallbackTitle: false)

            LinearGradient(
                stops: [
                    .init(color: LibreTheme.backgroundDark.opacity(0.88), location: 0.0),
                    .init(color: LibreTheme.cardSurfaceDark.opacity(0.84), location: 0.42),
                    .init(color: LibreTheme.backgroundDark.opacity(0.94), location: 1.0)
                ],
                startPoint: .leading,
                endPoint: .trailing
            )

            LinearGradient(
                colors: [LibreTheme.electricViolet.opacity(0.08), LibreTheme.backgroundDark.opacity(0.55)],
                startPoint: .top,
                endPoint: .bottom
            )

            HStack(spacing: 22) {
                PosterImage(url: vod.vodPic, title: vod.vodName, alignment: .top)
                    .aspectRatio(2.0 / 3.0, contentMode: .fit)
                    .clipShape(RoundedRectangle(cornerRadius: 12))
                    .overlay(RoundedRectangle(cornerRadius: 12).stroke(Color.white.opacity(0.14), lineWidth: 1))
                    .shadow(color: .black.opacity(0.4), radius: 10, x: 0, y: 4)

                VStack(alignment: .leading, spacing: 8) {
                    Text(vod.vodRemarks.isEmpty ? "焦点推荐" : vod.vodRemarks)
                        .font(.system(size: 11, weight: .semibold))
                        .foregroundColor(LibreTheme.auroraCyan)
                        .padding(.horizontal, 10)
                        .padding(.vertical, 3)
                        .background(
                            Capsule()
                                .fill(LibreTheme.electricViolet.opacity(0.2))
                                .overlay(Capsule().stroke(LibreTheme.electricViolet.opacity(0.45), lineWidth: 1))
                        )

                    Text(vod.vodName)
                        .font(.system(size: spec.widthClass == .large ? 26 : 22, weight: .bold))
                        .foregroundColor(LibreTheme.textPrimary)
                        .lineLimit(2)

                    if !subtitleText.isEmpty {
                        Text(subtitleText)
                            .font(.system(size: 13))
                            .foregroundColor(LibreTheme.textMuted)
                            .lineLimit(1)
                    }

                    if !vod.vodContent.isEmpty {
                        Text(vod.vodContent)
                            .font(.system(size: 13))
                            .foregroundColor(LibreTheme.textPrimary.opacity(0.76))
                            .lineLimit(2)
                            .padding(.top, 2)
                    }
                }
                .frame(maxWidth: .infinity, alignment: .leading)

                VStack {
                    Spacer()
                    heroPlayPill(isWide: true)
                }
            }
            .padding(.horizontal, 24)
            .padding(.vertical, 20)
        }
        .frame(height: height)
        .clipShape(RoundedRectangle(cornerRadius: 16))
        .overlay(RoundedRectangle(cornerRadius: 16).stroke(LibreTheme.borderDark, lineWidth: 1))
    }

    private func heroPlayPill(isWide: Bool) -> some View {
        HStack(spacing: 5) {
            Image(systemName: "play.fill")
                .font(.system(size: 11, weight: .bold))
                .foregroundColor(LibreTheme.electricViolet)
            Text("立即播放")
                .font(.system(size: isWide ? 13 : 12, weight: .semibold))
                .foregroundColor(LibreTheme.textPrimary)
        }
        .padding(.horizontal, isWide ? 18 : 13)
        .padding(.vertical, isWide ? 10 : 8)
        .background(
            Capsule()
                .fill(LibreTheme.cardSurfaceDark.opacity(0.88))
                .overlay(Capsule().stroke(LibreTheme.borderDark, lineWidth: 1))
        )
    }
}

// MARK: - Poster Card

private struct PosterCard: View {
    let vod: VodItem
    let isWide: Bool
    let onClick: () -> Void

    var body: some View {
        Button(action: onClick) {
            VStack(alignment: .leading, spacing: 6) {
                ZStack {
                    PosterImage(url: vod.vodPic, title: vod.vodName)

                    VStack {
                        HStack {
                            Spacer()
                            if !vod.vodRemarks.isEmpty {
                                Text(vod.vodRemarks)
                                    .font(.system(size: 9, weight: .medium))
                                    .foregroundColor(LibreTheme.textPrimary)
                                    .lineLimit(1)
                                    .padding(.horizontal, 5)
                                    .padding(.vertical, 2)
                                    .background(
                                        RoundedRectangle(cornerRadius: 5)
                                            .fill(LibreTheme.backgroundDark.opacity(0.82))
                                    )
                            }
                        }
                        Spacer()
                        HStack {
                            let score = normalizeScore(vod.vodScore)
                            if !score.isEmpty {
                                Text(score)
                                    .font(.system(size: 10, weight: .bold, design: .monospaced))
                                    .foregroundColor(LibreTheme.statusWarning)
                                    .padding(.horizontal, 5)
                                    .padding(.vertical, 2)
                                    .background(
                                        RoundedRectangle(cornerRadius: 5)
                                            .fill(LibreTheme.backgroundDark.opacity(0.82))
                                    )
                            }
                            Spacer()
                        }
                    }
                    .padding(6)
                }
                .aspectRatio(2.0 / 3.0, contentMode: .fit)
                .clipShape(RoundedRectangle(cornerRadius: 12))
                .overlay(RoundedRectangle(cornerRadius: 12).stroke(LibreTheme.borderDark, lineWidth: 1))

                Text(vod.vodName)
                    .font(.system(size: isWide ? 13 : 12, weight: .medium))
                    .foregroundColor(LibreTheme.textPrimary)
                    .lineLimit(1)
            }
        }
        .buttonStyle(.plain)
    }
}
