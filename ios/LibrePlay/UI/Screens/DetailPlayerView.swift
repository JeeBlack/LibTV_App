import SwiftUI

private let SPEED_OPTIONS: [Float] = [0.75, 1.0, 1.25, 1.5, 2.0]

public struct DetailPlayerView: View {
    @ObservedObject public var viewModel: AppViewModel
    public let sourceId: String
    public let vodId: String
    public let onBack: () -> Void

    @Environment(\.scenePhase) private var scenePhase
    @StateObject private var engine = PlayerEngine()

    @State private var routeIndex: Int = 0
    @State private var episodeIndex: Int = 0
    @State private var pendingSeekMs: Int64 = 0
    @State private var reverseOrder: Bool = false
    @State private var synopsisExpanded: Bool = false

    @State private var isFullscreen: Bool = false
    @State private var isLocked: Bool = false
    @State private var hudVisible: Bool = true
    @State private var episodeDrawerOpen: Bool = false
    @State private var routeDrawerOpen: Bool = false

    @State private var selectedSpeed: Float = 1.0
    @State private var isBoosted: Bool = false
    @State private var isDraggingSlider: Bool = false
    @State private var sliderDragPositionMs: Int64 = 0
    @State private var isScrubbing: Bool = false
    @State private var scrubStartMs: Int64 = 0
    @State private var scrubDeltaMs: Int64 = 0
    @State private var failedRouteIndices: Set<Int> = []
    @State private var clockText: String = Self.currentClock()
    @State private var retryCounter: Int = 0
    @State private var loadedEpisodeKey: String = ""
    @State private var hudHideTask: Task<Void, Never>?
    @State private var prefetchTask: Task<Void, Never>?

    public init(
        viewModel: AppViewModel,
        sourceId: String,
        vodId: String,
        onBack: @escaping () -> Void
    ) {
        self.viewModel = viewModel
        self.sourceId = sourceId
        self.vodId = vodId
        self.onBack = onBack
    }

    private static func currentClock() -> String {
        let f = DateFormatter()
        f.dateFormat = "HH:mm"
        return f.string(from: Date())
    }

    private var routes: [PlayRoute] { viewModel.detailVod?.routes ?? [] }
    private var safeRouteIndex: Int {
        routes.isEmpty ? 0 : min(max(0, routeIndex), routes.count - 1)
    }
    private var currentRoute: PlayRoute? {
        routes.indices.contains(safeRouteIndex) ? routes[safeRouteIndex] : nil
    }
    private var episodes: [PlayEpisode] { currentRoute?.episodes ?? [] }
    private var safeEpisodeIndex: Int {
        episodes.isEmpty ? 0 : min(max(0, episodeIndex), episodes.count - 1)
    }
    private var currentEpisode: PlayEpisode? {
        episodes.indices.contains(safeEpisodeIndex) ? episodes[safeEpisodeIndex] : nil
    }
    private var nextEpisode: PlayEpisode? {
        let nextIdx = safeEpisodeIndex + 1
        return episodes.indices.contains(nextIdx) ? episodes[nextIdx] : nil
    }

    private var displayPositionMs: Int64 {
        if isDraggingSlider { return sliderDragPositionMs }
        if isScrubbing {
            return max(0, engine.durationMs > 0 ? min(scrubStartMs + scrubDeltaMs, engine.durationMs) : scrubStartMs + scrubDeltaMs)
        }
        return engine.currentPositionMs
    }

    private var streamBadge: String {
        let lower = currentEpisode?.url.lowercased() ?? ""
        if lower.contains(".m3u8") { return "HLS" }
        if lower.contains(".mp4") { return "MP4" }
        return "WEB"
    }

    private var resolutionBadgeText: String {
        if let selected = engine.selectedQualityLabel, !selected.isEmpty {
            return selected
        }
        if !engine.currentResolutionLabel.isEmpty {
            return engine.currentResolutionLabel
        }
        return streamBadge
    }

    private var hasQualitySwitcher: Bool {
        engine.qualityOptions.count > 1
    }

    public var body: some View {
        GeometryReader { geo in
            let spec = AdaptiveLayoutSpec(size: geo.size)

            ZStack {
                (isFullscreen ? Color.black : LibreTheme.backgroundDark)
                    .ignoresSafeArea()

                if viewModel.isDetailLoading && viewModel.detailVod == nil {
                    detailLoadingView
                } else if viewModel.detailVod == nil {
                    detailErrorView
                } else if let vod = viewModel.detailVod {
                    if isFullscreen {
                        fullscreenPlayerLayout(vod: vod, spec: spec)
                    } else if spec.useDetailTwoPane {
                        twoPaneTabletLayout(vod: vod, spec: spec)
                    } else {
                        singlePaneLayout(vod: vod, spec: spec)
                    }
                }
            }
            .statusBarHidden(isFullscreen)
            .persistentSystemOverlays(isFullscreen ? .hidden : .automatic)
            .onAppear {
                selectedSpeed = viewModel.settings.defaultSpeed
                if let saved = viewModel.getSavedProgress(sourceId: sourceId, vodId: vodId) {
                    routeIndex = saved.routeIndex
                    episodeIndex = saved.episodeIndex
                    pendingSeekMs = saved.positionMs
                }
                bindEngineCallbacks()
                viewModel.loadDetail(sourceId: sourceId, vodId: vodId)
                // 内存缓存 0ms 命中或重复进入同一影片时立即起播（不依赖 onChange 触发）
                if viewModel.detailVod?.sourceId == sourceId && viewModel.detailVod?.vodId == vodId {
                    loadCurrentEpisode(isIPad: spec.isIPadDevice)
                }
            }
            .onDisappear {
                hudHideTask?.cancel()
                prefetchTask?.cancel()
                persistProgress()
                OrientationController.shared.update(forFullscreen: false)
                engine.releasePlayer()
            }
            .onChange(of: isFullscreen) { fullscreen in
                OrientationController.shared.update(forFullscreen: fullscreen)
                if !fullscreen {
                    isLocked = false
                    episodeDrawerOpen = false
                    routeDrawerOpen = false
                }
                scheduleHudAutoHide()
            }
            .onChange(of: currentEpisode?.url ?? "") { _ in
                failedRouteIndices = []
                loadCurrentEpisode(isIPad: spec.isIPadDevice)
            }
            .onChange(of: retryCounter) { _ in
                loadedEpisodeKey = ""
                loadCurrentEpisode(isIPad: spec.isIPadDevice)
            }
            .onChange(of: engine.isPlaying) { playing in
                scheduleHudAutoHide()
                scheduleNextEpisodePrefetchIfReady()
                if !playing { persistProgress() }
            }
            .onChange(of: engine.isBuffering) { _ in
                scheduleNextEpisodePrefetchIfReady()
            }
            .onChange(of: scenePhase) { phase in
                if phase == .background || phase == .inactive {
                    persistProgress()
                    if !engine.isPipActive {
                        engine.pause()
                    }
                }
            }
            .task {
                // 定期更新全屏时钟与 5 秒断点保存
                var ticks = 0
                while !Task.isCancelled {
                    try? await Task.sleep(nanoseconds: 1_000_000_000)
                    ticks += 1
                    if ticks % 30 == 0 {
                        clockText = Self.currentClock()
                    }
                    if ticks % 5 == 0 && engine.isPlaying && engine.playbackError == nil {
                        persistProgress()
                    }
                }
            }
        }
    }

    // MARK: - Engine Binding & Playback Helpers

    private func bindEngineCallbacks() {
        engine.onPlaybackEnded = { [weak vm = viewModel] in
            persistProgress()
            guard let vm else { return }
            if vm.settings.autoPlayNext && safeEpisodeIndex + 1 < episodes.count {
                episodeIndex = safeEpisodeIndex + 1
                pendingSeekMs = 0
                vm.showToast("播放完毕，自动连播下一集")
            }
        }

        engine.onDirectStreamFailed = { _ in
            let currentIdx = safeRouteIndex
            failedRouteIndices.insert(currentIdx)
            if let fallbackIdx = routes.indices.first(where: { idx in
                idx != currentIdx
                    && !failedRouteIndices.contains(idx)
                    && routes[idx].isDirectStream
                    && !routes[idx].episodes.isEmpty
            }) {
                let fallback = routes[fallbackIdx]
                pendingSeekMs = engine.currentPositionMs
                routeIndex = fallbackIdx
                if episodeIndex >= fallback.episodes.count {
                    episodeIndex = max(0, fallback.episodes.count - 1)
                }
                viewModel.showToast("当前线路异常，已自动切换至 \(fallback.name)")
                return true
            }
            return false
        }
    }

    private func loadCurrentEpisode(isIPad: Bool) {
        guard let ep = currentEpisode,
              let vod = viewModel.detailVod,
              vod.sourceId == sourceId && vod.vodId == vodId else { return }
        let key = "\(ep.url)#\(retryCounter)"
        if loadedEpisodeKey == key { return }
        loadedEpisodeKey = key

        let seek = pendingSeekMs
        pendingSeekMs = 0
        engine.load(
            episode: ep,
            vodTitle: vod.vodName,
            seekMs: seek,
            speed: selectedSpeed,
            isIPad: isIPad
        )
        scheduleHudAutoHide()
    }

    private func scheduleNextEpisodePrefetchIfReady() {
        prefetchTask?.cancel()
        guard engine.isPlaying, !engine.isBuffering, engine.playbackError == nil,
              let next = nextEpisode, next.isDirectStream else {
            return
        }
        let targetUrl = next.url
        prefetchTask = Task.detached(priority: .utility) {
            try? await Task.sleep(nanoseconds: 3_000_000_000)
            guard !Task.isCancelled else { return }
            await LocalHLSProxy.shared.prefetchEpisode(urlString: targetUrl)
        }
    }

    private func scheduleHudAutoHide() {
        hudHideTask?.cancel()
        guard hudVisible, engine.isPlaying, !isLocked,
              !episodeDrawerOpen, !routeDrawerOpen,
              !isDraggingSlider, !isScrubbing,
              engine.playbackError == nil else {
            return
        }
        hudHideTask = Task {
            try? await Task.sleep(nanoseconds: 4_000_000_000)
            guard !Task.isCancelled else { return }
            withAnimation(.easeOut(duration: 0.2)) {
                hudVisible = false
            }
        }
    }

    private func persistProgress() {
        guard let vod = viewModel.detailVod, let ep = currentEpisode else { return }
        viewModel.saveWatchProgress(
            WatchHistoryEntry(
                sourceId: vod.sourceId,
                sourceName: vod.sourceName,
                vodId: vod.vodId,
                vodName: vod.vodName,
                vodPic: vod.vodPic,
                episodeIndex: safeEpisodeIndex,
                episodeTitle: ep.title,
                routeIndex: safeRouteIndex,
                positionMs: max(0, engine.currentPositionMs),
                durationMs: max(0, engine.durationMs)
            )
        )
    }

    private func selectRoute(_ idx: Int) {
        guard routes.indices.contains(idx) else { return }
        Haptics.selection()
        pendingSeekMs = engine.currentPositionMs
        routeIndex = idx
        let nextCount = routes[idx].episodes.count
        if episodeIndex >= nextCount {
            episodeIndex = max(0, nextCount - 1)
        }
        routeDrawerOpen = false
        viewModel.showToast("已切换线路：\(routes[idx].name)")
    }

    private func selectEpisode(_ idx: Int) {
        guard episodes.indices.contains(idx) else { return }
        Haptics.selection()
        pendingSeekMs = 0
        episodeIndex = idx
        episodeDrawerOpen = false
    }

    private func skipIntro() {
        Haptics.light()
        let skipMs = Int64(viewModel.settings.skipIntroSec) * 1000
        let target: Int64 = engine.durationMs > 0
            ? min(engine.currentPositionMs + skipMs, max(0, engine.durationMs - 3_000))
            : engine.currentPositionMs + skipMs
        engine.seek(toMs: target)
        viewModel.showToast("已跳过 \(viewModel.settings.skipIntroSec) 秒片头")
    }

    // MARK: - Loading & Error States

    private var detailLoadingView: some View {
        ZStack(alignment: .topLeading) {
            ProgressView()
                .progressViewStyle(CircularProgressViewStyle(tint: LibreTheme.electricViolet))
                .scaleEffect(1.15)
                .frame(maxWidth: .infinity, maxHeight: .infinity)
            backCircleButton(action: onBack)
                .padding(16)
        }
    }

    private var detailErrorView: some View {
        ZStack(alignment: .topLeading) {
            VStack(spacing: 14) {
                Image(systemName: "exclamationmark.triangle")
                    .font(.system(size: 34))
                    .foregroundColor(LibreTheme.statusError)
                Text(viewModel.detailError ?? "未能获取到影片详情")
                    .font(.system(size: 14))
                    .foregroundColor(LibreTheme.textPrimary)
                    .multilineTextAlignment(.center)
                Button {
                    viewModel.loadDetail(sourceId: sourceId, vodId: vodId, forceRefresh: true)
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

            backCircleButton(action: onBack)
                .padding(16)
        }
    }

    // MARK: - Layout 1: iPhone 17 & Portrait Tablet Single-Pane

    private func singlePaneLayout(vod: VodItem, spec: AdaptiveLayoutSpec) -> some View {
        VStack(spacing: 0) {
            // iPhone 17 顶部灵动岛区域融入纯黑底色，与 16:9 播放器浑然一体
            if !spec.isIPadDevice {
                Color.black
                    .frame(height: 0)
                    .background(Color.black.ignoresSafeArea(edges: .top))
            }

            VStack(spacing: 0) {
                // 16:9 嵌入式播放器
                embeddedPlayerBox(vod: vod, spec: spec, rounded: spec.isIPadDevice)
                    .aspectRatio(16.0 / 9.0, contentMode: .fit)
                    .padding(.horizontal, spec.isIPadDevice ? spec.horizontalPadding : 0)
                    .padding(.top, spec.isIPadDevice ? 12 : 0)

                ScrollView(showsIndicators: false) {
                    VStack(alignment: .leading, spacing: 16) {
                        vodInfoSection(vod: vod)
                        synopsisCard(vod: vod)
                        routeSelectorSection
                        episodeGridSection(columns: spec.singlePaneEpisodeColumns)
                    }
                    .padding(.horizontal, spec.horizontalPadding)
                    .padding(.vertical, 16)
                    .padding(.bottom, 24)
                }
            }
            .frame(maxWidth: spec.isIPadDevice ? 940 : .infinity)
            .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .top)
        }
    }

    // MARK: - Layout 2: iPad Landscape Cinema Two-Pane (1.62 : 1)

    private func twoPaneTabletLayout(vod: VodItem, spec: AdaptiveLayoutSpec) -> some View {
        HStack(alignment: .top, spacing: 24) {
            // 左栏（62%）：16:9 圆角播放器 + 影片信息 + 简介
            ScrollView(showsIndicators: false) {
                VStack(alignment: .leading, spacing: 16) {
                    embeddedPlayerBox(vod: vod, spec: spec, rounded: true)
                        .aspectRatio(16.0 / 9.0, contentMode: .fit)
                    vodInfoSection(vod: vod)
                    synopsisCard(vod: vod)
                }
                .padding(.bottom, 24)
            }
            .frame(maxWidth: .infinity)
            .layoutPriority(1.62)

            // 右栏（38%）：统一卡片收纳切换线路与独立滚动 4 列选集
            VStack(alignment: .leading, spacing: 14) {
                routeSelectorSection
                Divider().background(LibreTheme.borderDark)
                episodeHeaderRow
                ScrollView(showsIndicators: false) {
                    episodeGridBody(columns: spec.widthClass == .large ? 4 : 3)
                        .padding(.bottom, 12)
                }
            }
            .padding(18)
            .frame(width: min(max(spec.width * 0.35, 340), 460))
            .frame(maxHeight: .infinity, alignment: .top)
            .background(
                RoundedRectangle(cornerRadius: 16)
                    .fill(LibreTheme.cardSurfaceDark)
                    .overlay(RoundedRectangle(cornerRadius: 16).stroke(LibreTheme.borderDark, lineWidth: 1))
            )
        }
        .padding(.horizontal, spec.horizontalPadding)
        .padding(.vertical, 16)
        .frame(maxWidth: 1440)
        .frame(maxWidth: .infinity, maxHeight: .infinity)
    }

    // MARK: - Layout 3: Immersive Fullscreen HUD（精准避让 iPhone 17 横屏灵动岛安全区）

    private func fullscreenPlayerLayout(vod: VodItem, spec: AdaptiveLayoutSpec) -> some View {
        ZStack {
            // 底层铺满整块 OLED 屏幕（边缘到边缘）
            PlayerSurfaceView(engine: engine)
                .ignoresSafeArea()

            // 手势交互层（单击 / 双击 / 水平拖拽进度 / 长按 2.5x）
            playerGestureOverlay

            // 居中状态提示（加载、2.5x 胶囊、滑动快进预览、错误卡片）
            centerStatusOverlay(vod: vod)

            // 顶/底/左侧锁屏/右侧抽屉：严格位于系统安全区内，绝不与 iPhone 17 横屏灵动岛冲突
            ZStack {
                if !isBoosted && !isLocked && (hudVisible || engine.playbackError != nil) {
                    VStack(spacing: 0) {
                        fullscreenTopBar(vod: vod, spec: spec)
                        Spacer()
                        if engine.playbackError == nil {
                            fullscreenBottomBar(spec: spec)
                        }
                    }
                    .transition(.opacity)
                }

                // 左侧防误触锁屏按钮
                if !isBoosted && (hudVisible || isLocked) {
                    HStack {
                        Button {
                            Haptics.medium()
                            isLocked.toggle()
                            hudVisible = true
                            scheduleHudAutoHide()
                        } label: {
                            Image(systemName: isLocked ? "lock.fill" : "lock.open.fill")
                                .font(.system(size: 16, weight: .semibold))
                                .foregroundColor(isLocked ? LibreTheme.electricViolet : LibreTheme.textPrimary)
                                .frame(width: 42, height: 42)
                                .background(
                                    Circle()
                                        .fill(Color.black.opacity(0.58))
                                        .overlay(Circle().stroke(Color.white.opacity(0.18), lineWidth: 1))
                                )
                        }
                        .buttonStyle(.plain)
                        .padding(.leading, spec.isIPadDevice ? 24 : 10)
                        Spacer()
                    }
                }

                // 右侧半透明选集抽屉 / 线路抽屉
                if episodeDrawerOpen {
                    fullscreenEpisodeDrawer(vod: vod, spec: spec)
                        .transition(.move(edge: .trailing).combined(with: .opacity))
                } else if routeDrawerOpen {
                    fullscreenRouteDrawer(spec: spec)
                        .transition(.move(edge: .trailing).combined(with: .opacity))
                }
            }
        }
    }

    // MARK: - Embedded Player Container

    private func embeddedPlayerBox(vod: VodItem, spec: AdaptiveLayoutSpec, rounded: Bool) -> some View {
        ZStack {
            Color.black
            PlayerSurfaceView(engine: engine)
            playerGestureOverlay
            centerStatusOverlay(vod: vod)

            // 顶部控制栏（返回 + 清晰度 + 倍速 + 全屏）
            if !isBoosted && (hudVisible || engine.playbackError != nil || engine.isBuffering) {
                VStack(spacing: 0) {
                    HStack(spacing: 8) {
                        backCircleButton(action: onBack)
                        Spacer()
                        if engine.playbackError == nil {
                            resolutionControlPill(isIPad: spec.isIPadDevice)
                            speedMenuPill
                            Button {
                                Haptics.light()
                                isFullscreen = true
                            } label: {
                                Image(systemName: "arrow.up.left.and.arrow.down.right")
                                    .font(.system(size: 13, weight: .semibold))
                                    .foregroundColor(LibreTheme.textPrimary)
                                    .frame(width: 34, height: 34)
                                    .background(Circle().fill(Color.black.opacity(0.55)))
                            }
                            .buttonStyle(.plain)
                            .accessibilityLabel("全屏切换")
                        }
                    }
                    .padding(.horizontal, 12)
                    .padding(.top, 10)
                    .background(
                        LinearGradient(
                            colors: [Color.black.opacity(0.72), .clear],
                            startPoint: .top,
                            endPoint: .bottom
                        )
                    )

                    Spacer()

                    if hudVisible && engine.playbackError == nil {
                        HStack(spacing: 10) {
                            Text(formatTimeMs(displayPositionMs))
                                .font(.system(size: 11, design: .monospaced))
                                .foregroundColor(LibreTheme.textPrimary)

                            compactScrubber

                            Text(engine.durationMs > 0 ? formatTimeMs(engine.durationMs) : "--:--")
                                .font(.system(size: 11, design: .monospaced))
                                .foregroundColor(LibreTheme.textMuted)
                        }
                        .padding(.horizontal, 12)
                        .padding(.vertical, 10)
                        .background(
                            LinearGradient(
                                colors: [.clear, Color.black.opacity(0.78)],
                                startPoint: .top,
                                endPoint: .bottom
                            )
                        )
                    }
                }
            }
        }
        .clipShape(RoundedRectangle(cornerRadius: rounded ? 16 : 0))
        .overlay(
            RoundedRectangle(cornerRadius: rounded ? 16 : 0)
                .stroke(rounded ? LibreTheme.borderDark : Color.clear, lineWidth: 1)
        )
    }

    // MARK: - Gesture Layer & Center Overlays

    private var playerGestureOverlay: some View {
        Color.clear
            .contentShape(Rectangle())
            .onTapGesture(count: 2) {
                guard !isLocked, engine.playbackError == nil else { return }
                Haptics.light()
                engine.togglePlayPause()
                hudVisible = true
                scheduleHudAutoHide()
            }
            .onTapGesture(count: 1) {
                if episodeDrawerOpen || routeDrawerOpen {
                    withAnimation(.easeOut(duration: 0.2)) {
                        episodeDrawerOpen = false
                        routeDrawerOpen = false
                    }
                    return
                }
                withAnimation(.easeOut(duration: 0.2)) {
                    hudVisible.toggle()
                }
                if hudVisible { scheduleHudAutoHide() }
            }
            .onLongPressGesture(minimumDuration: 0.35, maximumDistance: 28, pressing: { pressing in
                guard !isLocked, engine.playbackError == nil else {
                    if isBoosted {
                        isBoosted = false
                        engine.setBoosted(false)
                    }
                    return
                }
                if pressing {
                    if !isBoosted {
                        Haptics.medium()
                        isBoosted = true
                        engine.setBoosted(true)
                    }
                } else if isBoosted {
                    isBoosted = false
                    engine.setBoosted(false)
                }
            }, perform: {})
            .simultaneousGesture(
                DragGesture(minimumDistance: 22)
                    .onChanged { value in
                        guard !isLocked, !isBoosted, engine.playbackError == nil, engine.durationMs > 0 else { return }
                        if !isScrubbing {
                            guard abs(value.translation.width) > abs(value.translation.height) * 1.2 else { return }
                            isScrubbing = true
                            scrubStartMs = engine.currentPositionMs
                        }
                        // 每滑动 1pt 约 250ms（在 iPhone 17 874pt 宽度上手感精准顺滑）
                        scrubDeltaMs = Int64(value.translation.width * 250)
                    }
                    .onEnded { _ in
                        guard isScrubbing else { return }
                        let target = displayPositionMs
                        isScrubbing = false
                        scrubDeltaMs = 0
                        engine.seek(toMs: target)
                        scheduleHudAutoHide()
                    }
            )
    }

    @ViewBuilder
    private func centerStatusOverlay(vod: VodItem) -> some View {
        if let err = engine.playbackError {
            VStack(spacing: 12) {
                Image(systemName: "exclamationmark.triangle.fill")
                    .font(.system(size: 26))
                    .foregroundColor(LibreTheme.statusWarning)
                Text(err)
                    .font(.system(size: 12))
                    .foregroundColor(LibreTheme.textPrimary)
                    .multilineTextAlignment(.center)
                    .padding(.horizontal, 16)
                HStack(spacing: 10) {
                    Button {
                        retryCounter += 1
                    } label: {
                        Text("重试")
                            .font(.system(size: 12, weight: .semibold))
                            .foregroundColor(LibreTheme.onPrimaryDark)
                            .padding(.horizontal, 16)
                            .padding(.vertical, 8)
                            .background(Capsule().fill(LibreTheme.electricViolet))
                    }
                    .buttonStyle(.plain)

                    if routes.count > 1 {
                        Button {
                            let nextRoute = (safeRouteIndex + 1) % routes.count
                            selectRoute(nextRoute)
                        } label: {
                            Text("切换下一线路")
                                .font(.system(size: 12, weight: .semibold))
                                .foregroundColor(LibreTheme.textPrimary)
                                .padding(.horizontal, 16)
                                .padding(.vertical, 8)
                                .background(
                                    Capsule()
                                        .fill(LibreTheme.cardSurfaceHigh)
                                        .overlay(Capsule().stroke(LibreTheme.borderDark, lineWidth: 1))
                                )
                        }
                        .buttonStyle(.plain)
                    }
                }
            }
            .padding(20)
            .frame(maxWidth: 340)
            .background(
                RoundedRectangle(cornerRadius: 16)
                    .fill(LibreTheme.cardSurfaceDark.opacity(0.94))
                    .overlay(RoundedRectangle(cornerRadius: 16).stroke(LibreTheme.borderDark, lineWidth: 1))
            )
        } else if isBoosted {
            HStack(spacing: 6) {
                Image(systemName: "forward.fill")
                    .font(.system(size: 12, weight: .bold))
                    .foregroundColor(LibreTheme.auroraCyan)
                Text("2.5x 倍速快进中")
                    .font(.system(size: 12, weight: .bold))
                    .foregroundColor(LibreTheme.textPrimary)
            }
            .padding(.horizontal, 16)
            .padding(.vertical, 8)
            .background(
                Capsule()
                    .fill(Color.black.opacity(0.75))
                    .overlay(Capsule().stroke(LibreTheme.electricViolet.opacity(0.7), lineWidth: 1))
            )
        } else if isScrubbing {
            let deltaSec = scrubDeltaMs / 1000
            let sign = deltaSec >= 0 ? "+" : ""
            VStack(spacing: 4) {
                Text("\(formatTimeMs(displayPositionMs)) / \(formatTimeMs(engine.durationMs))")
                    .font(.system(size: 15, weight: .bold, design: .monospaced))
                    .foregroundColor(LibreTheme.textPrimary)
                Text("\(sign)\(deltaSec) 秒")
                    .font(.system(size: 11, weight: .semibold))
                    .foregroundColor(LibreTheme.auroraCyan)
            }
            .padding(.horizontal, 18)
            .padding(.vertical, 10)
            .background(
                RoundedRectangle(cornerRadius: 12)
                    .fill(Color.black.opacity(0.78))
                    .overlay(RoundedRectangle(cornerRadius: 12).stroke(LibreTheme.borderDark, lineWidth: 1))
            )
        } else if engine.isBuffering {
            ProgressView()
                .progressViewStyle(CircularProgressViewStyle(tint: LibreTheme.electricViolet))
                .scaleEffect(1.15)
        } else if !isFullscreen && hudVisible && !isLocked {
            Button {
                Haptics.light()
                engine.togglePlayPause()
                scheduleHudAutoHide()
            } label: {
                Image(systemName: engine.isPlaying ? "pause.fill" : "play.fill")
                    .font(.system(size: 20, weight: .bold))
                    .foregroundColor(LibreTheme.textPrimary)
                    .frame(width: 48, height: 48)
                    .background(Circle().fill(Color.black.opacity(0.58)))
            }
            .buttonStyle(.plain)
        }
    }

    // MARK: - Fullscreen HUD Bars & Drawers

    private func fullscreenTopBar(vod: VodItem, spec: AdaptiveLayoutSpec) -> some View {
        HStack(spacing: 10) {
            backCircleButton {
                Haptics.light()
                isFullscreen = false
            }

            let epTitle = currentEpisode?.title ?? ""
            let routeTitle = currentRoute?.name ?? ""
            Text("\(vod.vodName)\(epTitle.isEmpty ? "" : " · \(epTitle)")\(routeTitle.isEmpty ? "" : " (\(routeTitle))")")
                .font(.system(size: 14, weight: .semibold))
                .foregroundColor(LibreTheme.textPrimary)
                .lineLimit(1)

            Spacer(minLength: 8)

            Text(clockText)
                .font(.system(size: 12, weight: .medium, design: .monospaced))
                .foregroundColor(LibreTheme.textMuted)
                .padding(.horizontal, 10)
                .padding(.vertical, 5)
                .background(Capsule().fill(Color.black.opacity(0.45)))

            resolutionControlPill(isIPad: spec.isIPadDevice)

            if engine.isPipPossible {
                Button {
                    Haptics.light()
                    if !engine.startPip() {
                        viewModel.showToast("当前播放状态暂不可开启画中画")
                    }
                } label: {
                    Image(systemName: "pip.enter")
                        .font(.system(size: 14, weight: .semibold))
                        .foregroundColor(LibreTheme.textPrimary)
                        .frame(width: 34, height: 34)
                        .background(Circle().fill(Color.black.opacity(0.48)))
                }
                .buttonStyle(.plain)
            }

            AirPlayButton()
                .frame(width: 34, height: 34)
                .background(Circle().fill(Color.black.opacity(0.48)))

            // 更多菜单：画面适应/铺满（iPhone 17 19.5:9 专属体验）、自动连播、M3U8广告过滤
            Menu {
                Button {
                    engine.isVideoFillMode.toggle()
                    viewModel.showToast(engine.isVideoFillMode ? "画面比例：铺满屏幕" : "画面比例：原始比例")
                } label: {
                    Label(engine.isVideoFillMode ? "切换为原始比例" : "切换为铺满屏幕", systemImage: "aspectratio")
                }

                Button {
                    viewModel.updateSettings { $0.autoPlayNext.toggle() }
                    viewModel.showToast(viewModel.settings.autoPlayNext ? "已开启自动连播" : "已关闭自动连播")
                } label: {
                    Label("自动连播下一集：\(viewModel.settings.autoPlayNext ? "开" : "关")", systemImage: "play.square.stack")
                }

                Button {
                    viewModel.updateSettings { $0.adFilterEnabled.toggle() }
                    viewModel.showToast(viewModel.settings.adFilterEnabled ? "已开启 M3U8 广告过滤" : "已关闭 M3U8 广告过滤")
                } label: {
                    Label("M3U8 插播过滤：\(viewModel.settings.adFilterEnabled ? "开" : "关")", systemImage: "shield")
                }
            } label: {
                Image(systemName: "ellipsis")
                    .font(.system(size: 14, weight: .bold))
                    .foregroundColor(LibreTheme.textPrimary)
                    .frame(width: 34, height: 34)
                    .background(Circle().fill(Color.black.opacity(0.48)))
            }
        }
        .padding(.horizontal, spec.isIPadDevice ? 24 : 12)
        .padding(.top, 10)
        .padding(.bottom, 16)
        .background(
            LinearGradient(colors: [Color.black.opacity(0.76), .clear], startPoint: .top, endPoint: .bottom)
        )
    }

    private func fullscreenBottomBar(spec: AdaptiveLayoutSpec) -> some View {
        VStack(spacing: 10) {
            HStack(spacing: 10) {
                Text(formatTimeMs(displayPositionMs, forceHours: engine.durationMs >= 3_600_000))
                    .font(.system(size: 11, design: .monospaced))
                    .foregroundColor(LibreTheme.textPrimary)

                compactScrubber

                Text(engine.durationMs > 0 ? formatTimeMs(engine.durationMs, forceHours: engine.durationMs >= 3_600_000) : "--:--")
                    .font(.system(size: 11, design: .monospaced))
                    .foregroundColor(LibreTheme.textMuted)
            }

            HStack(spacing: 10) {
                Button {
                    Haptics.light()
                    engine.togglePlayPause()
                    scheduleHudAutoHide()
                } label: {
                    Image(systemName: engine.isPlaying ? "pause.fill" : "play.fill")
                        .font(.system(size: 16, weight: .bold))
                        .foregroundColor(LibreTheme.textPrimary)
                        .frame(width: 36, height: 36)
                        .background(Circle().fill(Color.black.opacity(0.5)))
                }
                .buttonStyle(.plain)

                if safeEpisodeIndex + 1 < episodes.count {
                    Button {
                        selectEpisode(safeEpisodeIndex + 1)
                    } label: {
                        Image(systemName: "forward.end.fill")
                            .font(.system(size: 14, weight: .semibold))
                            .foregroundColor(LibreTheme.textPrimary)
                            .frame(width: 36, height: 36)
                            .background(Circle().fill(Color.black.opacity(0.5)))
                    }
                    .buttonStyle(.plain)
                }

                Spacer(minLength: 4)

                hudCapsuleButton("跳过片头") {
                    skipIntro()
                }

                hudCapsuleButton("线路(\(routes.count))") {
                    withAnimation(.easeOut(duration: 0.2)) {
                        episodeDrawerOpen = false
                        routeDrawerOpen.toggle()
                    }
                }

                speedMenuPill

                hudCapsuleButton("选集") {
                    withAnimation(.easeOut(duration: 0.2)) {
                        routeDrawerOpen = false
                        episodeDrawerOpen.toggle()
                    }
                }

                Button {
                    Haptics.light()
                    isFullscreen = false
                } label: {
                    Image(systemName: "arrow.down.right.and.arrow.up.left")
                        .font(.system(size: 14, weight: .semibold))
                        .foregroundColor(LibreTheme.textPrimary)
                        .frame(width: 36, height: 36)
                        .background(Circle().fill(Color.black.opacity(0.5)))
                }
                .buttonStyle(.plain)
            }
        }
        .padding(.horizontal, spec.isIPadDevice ? 24 : 12)
        .padding(.top, 16)
        .padding(.bottom, 10)
        .background(
            LinearGradient(colors: [.clear, Color.black.opacity(0.82)], startPoint: .top, endPoint: .bottom)
        )
    }

    private func fullscreenEpisodeDrawer(vod: VodItem, spec: AdaptiveLayoutSpec) -> some View {
        HStack {
            Spacer()
            VStack(alignment: .leading, spacing: 12) {
                HStack {
                    Text("选集 · \(vod.vodName)")
                        .font(.system(size: 14, weight: .bold))
                        .foregroundColor(LibreTheme.textPrimary)
                        .lineLimit(1)
                    Spacer()
                    Button {
                        withAnimation(.easeOut(duration: 0.2)) { episodeDrawerOpen = false }
                    } label: {
                        Image(systemName: "xmark")
                            .font(.system(size: 13, weight: .semibold))
                            .foregroundColor(LibreTheme.textMuted)
                            .frame(width: 28, height: 28)
                            .background(Circle().fill(LibreTheme.cardSurfaceHigh))
                    }
                    .buttonStyle(.plain)
                }

                ScrollView(showsIndicators: false) {
                    episodeGridBody(columns: spec.isIPadDevice ? 4 : 3)
                }
            }
            .padding(16)
            .frame(width: spec.isIPadDevice ? 360 : 300)
            .frame(maxHeight: .infinity)
            .background(
                RoundedRectangle(cornerRadius: 16)
                    .fill(LibreTheme.cardSurfaceDark.opacity(0.95))
                    .overlay(RoundedRectangle(cornerRadius: 16).stroke(LibreTheme.borderDark, lineWidth: 1))
            )
            .padding(.vertical, 10)
            .padding(.trailing, 8)
        }
    }

    private func fullscreenRouteDrawer(spec: AdaptiveLayoutSpec) -> some View {
        HStack {
            Spacer()
            VStack(alignment: .leading, spacing: 12) {
                HStack {
                    Text("切换播放线路")
                        .font(.system(size: 14, weight: .bold))
                        .foregroundColor(LibreTheme.textPrimary)
                    Spacer()
                    Button {
                        withAnimation(.easeOut(duration: 0.2)) { routeDrawerOpen = false }
                    } label: {
                        Image(systemName: "xmark")
                            .font(.system(size: 13, weight: .semibold))
                            .foregroundColor(LibreTheme.textMuted)
                            .frame(width: 28, height: 28)
                            .background(Circle().fill(LibreTheme.cardSurfaceHigh))
                    }
                    .buttonStyle(.plain)
                }

                ScrollView(showsIndicators: false) {
                    VStack(spacing: 8) {
                        ForEach(Array(routes.enumerated()), id: \.offset) { idx, route in
                            let selected = idx == safeRouteIndex
                            Button {
                                selectRoute(idx)
                            } label: {
                                HStack {
                                    Circle()
                                        .fill(route.isDirectStream ? LibreTheme.statusOnline : LibreTheme.statusWarning)
                                        .frame(width: 7, height: 7)
                                    Text("\(route.name) · \(route.isDirectStream ? "直链" : "网页")")
                                        .font(.system(size: 13, weight: selected ? .bold : .medium))
                                        .foregroundColor(LibreTheme.textPrimary)
                                    Spacer()
                                    Text("\(route.episodes.count)集")
                                        .font(.system(size: 11, design: .monospaced))
                                        .foregroundColor(LibreTheme.textMuted)
                                }
                                .padding(.horizontal, 12)
                                .padding(.vertical, 11)
                                .background(
                                    RoundedRectangle(cornerRadius: 10)
                                        .fill(selected ? LibreTheme.primaryContainerDark : LibreTheme.cardSurfaceHigh)
                                        .overlay(
                                            RoundedRectangle(cornerRadius: 10)
                                                .stroke(selected ? LibreTheme.electricViolet : LibreTheme.borderDark, lineWidth: 1)
                                        )
                                )
                            }
                            .buttonStyle(.plain)
                        }
                    }
                }
            }
            .padding(16)
            .frame(width: spec.isIPadDevice ? 320 : 270)
            .frame(maxHeight: .infinity)
            .background(
                RoundedRectangle(cornerRadius: 16)
                    .fill(LibreTheme.cardSurfaceDark.opacity(0.95))
                    .overlay(RoundedRectangle(cornerRadius: 16).stroke(LibreTheme.borderDark, lineWidth: 1))
            )
            .padding(.vertical, 10)
            .padding(.trailing, 8)
        }
    }

    // MARK: - Controls & Shared Detail Sections

    @ViewBuilder
    private func resolutionControlPill(isIPad: Bool) -> some View {
        if hasQualitySwitcher {
            Menu {
                Button {
                    engine.selectQuality(nil, isIPad: isIPad)
                    viewModel.showToast("清晰度已切换：自动")
                } label: {
                    HStack {
                        Text("自动（自适应码率）")
                        if engine.selectedQualityLabel == nil {
                            Image(systemName: "checkmark")
                        }
                    }
                }
                ForEach(engine.qualityOptions) { option in
                    Button {
                        engine.selectQuality(option, isIPad: isIPad)
                        viewModel.showToast("清晰度已锁定：\(option.label)")
                    } label: {
                        HStack {
                            Text(option.label)
                            if engine.selectedQualityLabel == option.label {
                                Image(systemName: "checkmark")
                            }
                        }
                    }
                }
            } label: {
                HStack(spacing: 3) {
                    Text(resolutionBadgeText)
                        .font(.system(size: 11, weight: .bold, design: .monospaced))
                    Image(systemName: "chevron.down")
                        .font(.system(size: 8, weight: .bold))
                }
                .foregroundColor(LibreTheme.auroraCyan)
                .padding(.horizontal, 9)
                .padding(.vertical, 6)
                .background(
                    RoundedRectangle(cornerRadius: 6)
                        .fill(Color.black.opacity(0.55))
                        .overlay(RoundedRectangle(cornerRadius: 6).stroke(LibreTheme.auroraCyan.opacity(0.45), lineWidth: 1))
                )
            }
        } else {
            Text(resolutionBadgeText)
                .font(.system(size: 11, weight: .bold, design: .monospaced))
                .foregroundColor(LibreTheme.auroraCyan)
                .padding(.horizontal, 8)
                .padding(.vertical, 6)
                .background(
                    RoundedRectangle(cornerRadius: 6)
                        .fill(Color.black.opacity(0.55))
                        .overlay(RoundedRectangle(cornerRadius: 6).stroke(LibreTheme.auroraCyan.opacity(0.32), lineWidth: 1))
                )
        }
    }

    private var speedMenuPill: some View {
        Menu {
            ForEach(SPEED_OPTIONS, id: \.self) { spd in
                Button {
                    selectedSpeed = spd
                    engine.setSpeed(spd)
                    viewModel.showToast("倍速：\(String(format: "%.2gx", spd))")
                } label: {
                    HStack {
                        Text(String(format: "%.2gx", spd))
                        if abs(selectedSpeed - spd) < 0.01 {
                            Image(systemName: "checkmark")
                        }
                    }
                }
            }
        } label: {
            Text(isFullscreen ? "倍速 \(String(format: "%.2gx", selectedSpeed))" : String(format: "%.2gx", selectedSpeed))
                .font(.system(size: 11, weight: .semibold, design: .monospaced))
                .foregroundColor(LibreTheme.textPrimary)
                .padding(.horizontal, 10)
                .padding(.vertical, 6)
                .background(
                    Capsule()
                        .fill(Color.black.opacity(0.52))
                        .overlay(Capsule().stroke(Color.white.opacity(0.18), lineWidth: 1))
                )
        }
    }

    private var compactScrubber: some View {
        GeometryReader { geo in
            let ratio: CGFloat = engine.durationMs > 0
                ? CGFloat(min(1.0, max(0.0, Double(displayPositionMs) / Double(engine.durationMs))))
                : 0.0
            ZStack(alignment: .leading) {
                Capsule()
                    .fill(Color.white.opacity(0.24))
                    .frame(height: 3)
                Capsule()
                    .fill(LibreTheme.electricViolet)
                    .frame(width: max(0, geo.size.width * ratio), height: 3)
                Circle()
                    .fill(LibreTheme.electricViolet)
                    .frame(width: isDraggingSlider ? 14 : 10, height: isDraggingSlider ? 14 : 10)
                    .offset(x: max(0, min(geo.size.width - 12, geo.size.width * ratio - 5)))
            }
            .frame(maxHeight: .infinity)
            .contentShape(Rectangle())
            .gesture(
                DragGesture(minimumDistance: 0)
                    .onChanged { value in
                        guard engine.durationMs > 0 else { return }
                        isDraggingSlider = true
                        let p = min(1.0, max(0.0, value.location.x / max(1, geo.size.width)))
                        sliderDragPositionMs = Int64(Double(engine.durationMs) * Double(p))
                    }
                    .onEnded { value in
                        guard engine.durationMs > 0 else { return }
                        let p = min(1.0, max(0.0, value.location.x / max(1, geo.size.width)))
                        let target = Int64(Double(engine.durationMs) * Double(p))
                        isDraggingSlider = false
                        engine.seek(toMs: target)
                        scheduleHudAutoHide()
                    }
            )
        }
        .frame(height: 24)
    }

    private func backCircleButton(action: @escaping () -> Void) -> some View {
        Button(action: action) {
            Image(systemName: "chevron.left")
                .font(.system(size: 15, weight: .bold))
                .foregroundColor(LibreTheme.textPrimary)
                .frame(width: 36, height: 36)
                .background(Circle().fill(Color.black.opacity(0.55)))
        }
        .buttonStyle(.plain)
        .accessibilityLabel("返回")
    }

    private func hudCapsuleButton(_ title: String, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            Text(title)
                .font(.system(size: 11, weight: .semibold))
                .foregroundColor(LibreTheme.textPrimary)
                .padding(.horizontal, 11)
                .padding(.vertical, 6)
                .background(
                    Capsule()
                        .fill(Color.black.opacity(0.52))
                        .overlay(Capsule().stroke(Color.white.opacity(0.18), lineWidth: 1))
                )
        }
        .buttonStyle(.plain)
    }

    private func vodInfoSection(vod: VodItem) -> some View {
        let isFav = viewModel.favorites.contains { $0.sourceId == vod.sourceId && $0.vodId == vod.vodId }
        return HStack(alignment: .center, spacing: 10) {
            VStack(alignment: .leading, spacing: 5) {
                Text(vod.vodName)
                    .font(.system(size: 19, weight: .bold))
                    .foregroundColor(LibreTheme.textPrimary)
                    .lineLimit(2)

                let score = normalizeScore(vod.vodScore)
                let meta = [
                    score.isEmpty ? nil : "\(score) 分",
                    vod.vodYear.isEmpty ? nil : vod.vodYear,
                    vod.vodArea.isEmpty ? nil : vod.vodArea,
                    vod.typeName.isEmpty ? nil : vod.typeName,
                    "来源：\(vod.sourceName)"
                ].compactMap { $0 }.joined(separator: " · ")

                Text(meta)
                    .font(.system(size: 12))
                    .foregroundColor(LibreTheme.textMuted)
                    .lineLimit(1)
            }

            Spacer(minLength: 4)

            Button {
                Haptics.medium()
                viewModel.toggleFavorite(vod)
            } label: {
                Image(systemName: isFav ? "star.fill" : "star")
                    .font(.system(size: 16, weight: .semibold))
                    .foregroundColor(isFav ? LibreTheme.statusWarning : LibreTheme.textMuted)
                    .frame(width: 38, height: 38)
                    .background(
                        Circle()
                            .fill(isFav ? LibreTheme.statusWarning.opacity(0.16) : LibreTheme.cardSurfaceDark)
                            .overlay(
                                Circle().stroke(
                                    isFav ? LibreTheme.statusWarning.opacity(0.55) : LibreTheme.borderDark,
                                    lineWidth: 1
                                )
                            )
                    )
            }
            .buttonStyle(.plain)
            .accessibilityLabel("收藏")

            Button {
                skipIntro()
            } label: {
                HStack(spacing: 4) {
                    Image(systemName: "forward.fill")
                        .font(.system(size: 10, weight: .bold))
                        .foregroundColor(LibreTheme.auroraCyan)
                    Text("跳过片头")
                        .font(.system(size: 12, weight: .semibold))
                        .foregroundColor(LibreTheme.textPrimary)
                }
                .padding(.horizontal, 12)
                .padding(.vertical, 9)
                .background(
                    Capsule()
                        .fill(LibreTheme.cardSurfaceDark)
                        .overlay(Capsule().stroke(LibreTheme.borderDark, lineWidth: 1))
                )
            }
            .buttonStyle(.plain)
        }
    }

    private func synopsisCard(vod: VodItem) -> some View {
        Button {
            withAnimation(.easeInOut(duration: 0.2)) {
                synopsisExpanded.toggle()
            }
        } label: {
            VStack(alignment: .leading, spacing: 6) {
                HStack {
                    Text("剧情简介")
                        .font(.system(size: 12, weight: .semibold))
                        .foregroundColor(LibreTheme.textPrimary)
                    Spacer()
                    Text(synopsisExpanded ? "收起" : "展开更多")
                        .font(.system(size: 11, weight: .medium))
                        .foregroundColor(LibreTheme.electricViolet)
                }
                Text(vod.vodContent.isEmpty ? "暂无简介信息。" : vod.vodContent)
                    .font(.system(size: 12))
                    .foregroundColor(LibreTheme.textMuted)
                    .lineSpacing(3)
                    .lineLimit(synopsisExpanded ? nil : 2)
                    .multilineTextAlignment(.leading)

                if synopsisExpanded && (!vod.vodDirector.isEmpty || !vod.vodActor.isEmpty) {
                    if !vod.vodDirector.isEmpty {
                        Text("导演：\(vod.vodDirector)")
                            .font(.system(size: 11))
                            .foregroundColor(LibreTheme.textMuted.opacity(0.9))
                    }
                    if !vod.vodActor.isEmpty {
                        Text("主演：\(vod.vodActor)")
                            .font(.system(size: 11))
                            .foregroundColor(LibreTheme.textMuted.opacity(0.9))
                    }
                }
            }
            .padding(12)
            .frame(maxWidth: .infinity, alignment: .leading)
            .background(
                RoundedRectangle(cornerRadius: 12)
                    .fill(LibreTheme.cardSurfaceDark)
                    .overlay(RoundedRectangle(cornerRadius: 12).stroke(LibreTheme.borderDark, lineWidth: 1))
            )
        }
        .buttonStyle(.plain)
    }

    private var routeSelectorSection: some View {
        VStack(alignment: .leading, spacing: 10) {
            HStack {
                Text("切换线路")
                    .font(.system(size: 14, weight: .semibold))
                    .foregroundColor(LibreTheme.textPrimary)
                Spacer()
                Text("已优先排列直链节点")
                    .font(.system(size: 11))
                    .foregroundColor(LibreTheme.textMuted)
            }

            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 8) {
                    ForEach(Array(routes.enumerated()), id: \.offset) { idx, route in
                        let selected = idx == safeRouteIndex
                        Button {
                            selectRoute(idx)
                        } label: {
                            HStack(spacing: 6) {
                                Circle()
                                    .fill(route.isDirectStream ? LibreTheme.statusOnline : LibreTheme.statusWarning)
                                    .frame(width: 6, height: 6)
                                Text("\(route.name) · \(route.isDirectStream ? "直链" : "网页")")
                                    .font(.system(size: 12, weight: selected ? .bold : .medium))
                                    .foregroundColor(LibreTheme.textPrimary)
                            }
                            .padding(.horizontal, 12)
                            .padding(.vertical, 8)
                            .background(
                                RoundedRectangle(cornerRadius: 10)
                                    .fill(selected ? LibreTheme.primaryContainerDark : LibreTheme.cardSurfaceHigh)
                                    .overlay(
                                        RoundedRectangle(cornerRadius: 10)
                                            .stroke(selected ? LibreTheme.electricViolet : LibreTheme.borderDark, lineWidth: 1)
                                    )
                            )
                        }
                        .buttonStyle(.plain)
                    }
                }
            }
        }
    }

    private var episodeHeaderRow: some View {
        HStack {
            Text("选集（共 \(episodes.count) 集）")
                .font(.system(size: 14, weight: .semibold))
                .foregroundColor(LibreTheme.textPrimary)
            Spacer()
            Button {
                Haptics.selection()
                reverseOrder.toggle()
            } label: {
                HStack(spacing: 4) {
                    Image(systemName: "arrow.up.arrow.down")
                        .font(.system(size: 10, weight: .semibold))
                    Text(reverseOrder ? "倒序" : "正序")
                        .font(.system(size: 11, weight: .medium))
                }
                .foregroundColor(LibreTheme.textMuted)
                .padding(.horizontal, 10)
                .padding(.vertical, 5)
                .background(
                    Capsule()
                        .fill(LibreTheme.cardSurfaceHigh)
                        .overlay(Capsule().stroke(LibreTheme.borderDark, lineWidth: 1))
                )
            }
            .buttonStyle(.plain)
        }
    }

    private func episodeGridSection(columns: Int) -> some View {
        VStack(alignment: .leading, spacing: 10) {
            episodeHeaderRow
            episodeGridBody(columns: columns)
        }
    }

    private func episodeGridBody(columns: Int) -> some View {
        let indexed = Array(episodes.enumerated())
        let displayList = reverseOrder ? Array(indexed.reversed()) : indexed
        let gridCols = Array(repeating: GridItem(.flexible(), spacing: 8), count: max(1, columns))

        return LazyVGrid(columns: gridCols, spacing: 8) {
            ForEach(displayList, id: \.offset) { idx, ep in
                let selected = idx == safeEpisodeIndex
                Button {
                    selectEpisode(idx)
                } label: {
                    HStack(spacing: 4) {
                        if selected {
                            Image(systemName: "waveform")
                                .font(.system(size: 10, weight: .bold))
                        }
                        Text(ep.title)
                            .font(.system(size: 12, weight: selected ? .bold : .medium))
                            .lineLimit(1)
                    }
                    .foregroundColor(selected ? LibreTheme.onPrimaryDark : LibreTheme.textPrimary)
                    .frame(maxWidth: .infinity)
                    .padding(.vertical, 10)
                    .padding(.horizontal, 4)
                    .background(
                        RoundedRectangle(cornerRadius: 10)
                            .fill(selected ? LibreTheme.electricViolet : LibreTheme.cardSurfaceHigh)
                            .overlay(
                                RoundedRectangle(cornerRadius: 10)
                                    .stroke(selected ? Color.clear : LibreTheme.borderDark, lineWidth: 1)
                            )
                    )
                }
                .buttonStyle(.plain)
            }
        }
    }
}
