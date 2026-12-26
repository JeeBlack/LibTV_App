import SwiftUI
import UIKit

public struct SourceHubView: View {
    @ObservedObject public var viewModel: AppViewModel
    public let spec: AdaptiveLayoutSpec
    public let onOpenDetail: (String, String) -> Void

    @State private var showAddSheet: Bool = false
    @State private var showImportSheet: Bool = false
    @State private var showSettingsSheet: Bool = false

    @State private var newName: String = ""
    @State private var newUrl: String = ""
    @State private var addError: String?

    @State private var importJson: String = ""
    @State private var importError: String?

    @State private var cacheSizeText: String = ""

    public init(
        viewModel: AppViewModel,
        spec: AdaptiveLayoutSpec,
        onOpenDetail: @escaping (String, String) -> Void
    ) {
        self.viewModel = viewModel
        self.spec = spec
        self.onOpenDetail = onOpenDetail
    }

    public var body: some View {
        ScrollView(showsIndicators: false) {
            VStack(alignment: .leading, spacing: 20) {
                headerBar
                continueWatchingSection

                if spec.useHubTwoPane {
                    HStack(alignment: .top, spacing: 24) {
                        favoritesGridSection(columns: 3)
                            .frame(maxWidth: .infinity)
                        sourceManagementSection
                            .frame(maxWidth: .infinity)
                    }
                } else {
                    favoritesRowSection
                    sourceManagementSection
                }
            }
            .padding(.horizontal, spec.horizontalPadding)
            .padding(.top, 8)
            .padding(.bottom, 112)
            .frame(maxWidth: min(spec.contentMaxWidth, 1280))
            .frame(maxWidth: .infinity)
        }
        .background(LibreTheme.backgroundDark.ignoresSafeArea())
        .sheet(isPresented: $showAddSheet, onDismiss: {
            newName = ""
            newUrl = ""
            addError = nil
        }) {
            addSourceSheet
        }
        .sheet(isPresented: $showImportSheet, onDismiss: {
            importJson = ""
            importError = nil
        }) {
            importJsonSheet
        }
        .sheet(isPresented: $showSettingsSheet) {
            playerSettingsSheet
        }
    }

    // MARK: - Top Header

    private var headerBar: some View {
        HStack {
            HStack(spacing: 12) {
                ZStack {
                    Circle().fill(LibreTheme.electricViolet)
                    Text("L")
                        .font(.system(size: 16, weight: .bold))
                        .foregroundColor(LibreTheme.onPrimaryDark)
                }
                .frame(width: 38, height: 38)

                VStack(alignment: .leading, spacing: 2) {
                    Text("我的 · Source Hub")
                        .font(.system(size: 17, weight: .bold))
                        .foregroundColor(LibreTheme.textPrimary)
                    Text("本地配置 · 无需登录")
                        .font(.system(size: 11))
                        .foregroundColor(LibreTheme.textMuted)
                }
            }

            Spacer()

            Button {
                Haptics.light()
                refreshCacheSize()
                showSettingsSheet = true
            } label: {
                Image(systemName: "gearshape.fill")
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
            .accessibilityLabel("播放器设置")
        }
    }

    // MARK: - Continue Watching

    private var continueWatchingSection: some View {
        VStack(alignment: .leading, spacing: 10) {
            HStack {
                Text("继续观看")
                    .font(.system(size: 15, weight: .semibold))
                    .foregroundColor(LibreTheme.textPrimary)
                Spacer()
                if !viewModel.history.isEmpty {
                    Button("清空记录") {
                        viewModel.clearHistory()
                    }
                    .font(.system(size: 12))
                    .foregroundColor(LibreTheme.textMuted)
                    .buttonStyle(.plain)
                }
            }

            if viewModel.history.isEmpty {
                Text("暂无观看记录，点击任意影片播放后将自动记录断点进度。")
                    .font(.system(size: 12))
                    .foregroundColor(LibreTheme.textMuted)
                    .padding(16)
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .background(
                        RoundedRectangle(cornerRadius: 12)
                            .fill(LibreTheme.cardSurfaceDark)
                            .overlay(RoundedRectangle(cornerRadius: 12).stroke(LibreTheme.borderDark, lineWidth: 1))
                    )
            } else {
                let cardWidth: CGFloat = spec.isWideWindow ? 248 : 204
                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: 12) {
                        ForEach(viewModel.history) { item in
                            Button {
                                Haptics.light()
                                onOpenDetail(item.sourceId, item.vodId)
                            } label: {
                                VStack(alignment: .leading, spacing: 6) {
                                    ZStack(alignment: .bottomLeading) {
                                        PosterImage(url: item.vodPic, title: item.vodName, alignment: .top, showFallbackTitle: false)

                                        LinearGradient(
                                            colors: [.clear, LibreTheme.backgroundDark.opacity(0.76)],
                                            startPoint: .top,
                                            endPoint: .bottom
                                        )

                                        VStack {
                                            HStack {
                                                Spacer()
                                                Image(systemName: "play.fill")
                                                    .font(.system(size: 10, weight: .bold))
                                                    .foregroundColor(LibreTheme.textPrimary)
                                                    .frame(width: 26, height: 26)
                                                    .background(Circle().fill(LibreTheme.backgroundDark.opacity(0.78)))
                                                    .padding(8)
                                            }
                                            Spacer()
                                        }

                                        let ratio: CGFloat = item.durationMs > 0
                                            ? CGFloat(min(1.0, max(0.02, Double(item.positionMs) / Double(item.durationMs))))
                                            : 0.0
                                        GeometryReader { barGeo in
                                            ZStack(alignment: .leading) {
                                                Rectangle().fill(LibreTheme.surfaceHighestDark)
                                                Rectangle()
                                                    .fill(LibreTheme.electricViolet)
                                                    .frame(width: barGeo.size.width * ratio)
                                            }
                                        }
                                        .frame(height: 3)
                                    }
                                    .frame(width: cardWidth, height: cardWidth * 9.0 / 16.0)
                                    .clipShape(RoundedRectangle(cornerRadius: 12))
                                    .overlay(RoundedRectangle(cornerRadius: 12).stroke(LibreTheme.borderDark, lineWidth: 1))

                                    let timeSuffix = item.positionMs > 0 ? " \(formatTimeMs(item.positionMs))" : ""
                                    Text("《\(item.vodName)》· \(item.episodeTitle)\(timeSuffix)")
                                        .font(.system(size: 12))
                                        .foregroundColor(LibreTheme.textPrimary)
                                        .lineLimit(1)
                                        .frame(width: cardWidth, alignment: .leading)
                                }
                            }
                            .buttonStyle(.plain)
                        }
                    }
                }
            }
        }
    }

    // MARK: - Favorites

    private var favoritesRowSection: some View {
        VStack(alignment: .leading, spacing: 10) {
            HStack {
                Text("我的收藏")
                    .font(.system(size: 15, weight: .semibold))
                    .foregroundColor(LibreTheme.textPrimary)
                Spacer()
                Text("\(viewModel.favorites.count) 部")
                    .font(.system(size: 12, design: .monospaced))
                    .foregroundColor(LibreTheme.textMuted)
            }

            if viewModel.favorites.isEmpty {
                emptyFavoritesBanner
            } else {
                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: 10) {
                        ForEach(viewModel.favorites) { fav in
                            favoriteCard(fav: fav)
                                .frame(width: 102)
                        }
                    }
                }
            }
        }
    }

    private func favoritesGridSection(columns: Int) -> some View {
        VStack(alignment: .leading, spacing: 10) {
            HStack {
                Text("我的收藏")
                    .font(.system(size: 15, weight: .semibold))
                    .foregroundColor(LibreTheme.textPrimary)
                Spacer()
                Text("\(viewModel.favorites.count) 部")
                    .font(.system(size: 12, design: .monospaced))
                    .foregroundColor(LibreTheme.textMuted)
            }

            if viewModel.favorites.isEmpty {
                emptyFavoritesBanner
            } else {
                let gridCols = Array(repeating: GridItem(.flexible(), spacing: 12, alignment: .top), count: columns)
                LazyVGrid(columns: gridCols, spacing: 12) {
                    ForEach(viewModel.favorites) { fav in
                        favoriteCard(fav: fav)
                    }
                }
            }
        }
    }

    private var emptyFavoritesBanner: some View {
        Text("暂无收藏影片，在详情页点击星标即可加入收藏。")
            .font(.system(size: 12))
            .foregroundColor(LibreTheme.textMuted)
            .padding(16)
            .frame(maxWidth: .infinity, alignment: .leading)
            .background(
                RoundedRectangle(cornerRadius: 12)
                    .fill(LibreTheme.cardSurfaceDark)
                    .overlay(RoundedRectangle(cornerRadius: 12).stroke(LibreTheme.borderDark, lineWidth: 1))
            )
    }

    private func favoriteCard(fav: FavoriteEntry) -> some View {
        VStack(alignment: .leading, spacing: 5) {
            Button {
                Haptics.light()
                onOpenDetail(fav.sourceId, fav.vodId)
            } label: {
                ZStack(alignment: .topTrailing) {
                    PosterImage(url: fav.vodPic, title: fav.vodName)
                    if !fav.vodRemarks.isEmpty {
                        Text(fav.vodRemarks)
                            .font(.system(size: 9))
                            .foregroundColor(LibreTheme.textPrimary)
                            .lineLimit(1)
                            .padding(.horizontal, 4)
                            .padding(.vertical, 2)
                            .background(RoundedRectangle(cornerRadius: 4).fill(LibreTheme.backgroundDark.opacity(0.8)))
                            .padding(4)
                    }
                }
                .aspectRatio(2.0 / 3.0, contentMode: .fit)
                .clipShape(RoundedRectangle(cornerRadius: 12))
                .overlay(RoundedRectangle(cornerRadius: 12).stroke(LibreTheme.borderDark, lineWidth: 1))
            }
            .buttonStyle(.plain)

            HStack(spacing: 4) {
                Text(fav.vodName)
                    .font(.system(size: 11))
                    .foregroundColor(LibreTheme.textPrimary)
                    .lineLimit(1)
                    .onTapGesture {
                        onOpenDetail(fav.sourceId, fav.vodId)
                    }
                Spacer(minLength: 2)
                Button {
                    Haptics.light()
                    viewModel.removeFavorite(sourceId: fav.sourceId, vodId: fav.vodId)
                } label: {
                    Image(systemName: "xmark")
                        .font(.system(size: 10, weight: .semibold))
                        .foregroundColor(LibreTheme.textMuted)
                        .padding(4)
                }
                .buttonStyle(.plain)
            }
        }
    }

    // MARK: - Source Management

    private var sourceManagementSection: some View {
        VStack(alignment: .leading, spacing: 12) {
            HStack {
                Text("视频源管理")
                    .font(.system(size: 15, weight: .semibold))
                    .foregroundColor(LibreTheme.textPrimary)
                Spacer()
                let enabledCount = viewModel.sources.filter { $0.enabled }.count
                Text("\(enabledCount)/\(viewModel.sources.count) 已启用")
                    .font(.system(size: 12, design: .monospaced))
                    .foregroundColor(LibreTheme.textMuted)
            }

            // 操作按钮栏：+ 新增源 / 导入 JSON / 全部测速
            HStack(spacing: 8) {
                Button {
                    Haptics.light()
                    showAddSheet = true
                } label: {
                    HStack(spacing: 4) {
                        Image(systemName: "plus")
                            .font(.system(size: 12, weight: .bold))
                        Text("新增源")
                            .font(.system(size: 12, weight: .semibold))
                    }
                    .foregroundColor(LibreTheme.textPrimary)
                    .frame(maxWidth: .infinity)
                    .padding(.vertical, 10)
                    .background(
                        Capsule()
                            .fill(LibreTheme.cardSurfaceHigh)
                            .overlay(Capsule().stroke(LibreTheme.borderDark, lineWidth: 1))
                    )
                }
                .buttonStyle(.plain)

                Button {
                    Haptics.light()
                    showImportSheet = true
                } label: {
                    Text("导入 JSON")
                        .font(.system(size: 12, weight: .bold))
                        .foregroundColor(LibreTheme.onPrimaryDark)
                        .frame(maxWidth: .infinity)
                        .padding(.vertical, 10)
                        .background(Capsule().fill(LibreTheme.electricViolet))
                }
                .buttonStyle(.plain)

                Button {
                    Haptics.light()
                    viewModel.pingAllSources()
                } label: {
                    HStack(spacing: 4) {
                        if viewModel.isPingingAll {
                            ProgressView()
                                .progressViewStyle(CircularProgressViewStyle(tint: LibreTheme.auroraCyan))
                                .scaleEffect(0.7)
                        } else {
                            Image(systemName: "speedometer")
                                .font(.system(size: 12, weight: .semibold))
                                .foregroundColor(LibreTheme.auroraCyan)
                        }
                        Text(viewModel.isPingingAll ? "测速中" : "全部测速")
                            .font(.system(size: 12, weight: .semibold))
                            .foregroundColor(LibreTheme.textPrimary)
                    }
                    .frame(maxWidth: .infinity)
                    .padding(.vertical, 10)
                    .background(
                        Capsule()
                            .fill(LibreTheme.cardSurfaceHigh)
                            .overlay(Capsule().stroke(LibreTheme.borderDark, lineWidth: 1))
                    )
                }
                .buttonStyle(.plain)
                .disabled(viewModel.isPingingAll)
            }

            // M3U8 广告过滤持久化开关
            HStack(spacing: 10) {
                Image(systemName: "shield.checkered")
                    .font(.system(size: 15, weight: .semibold))
                    .foregroundColor(LibreTheme.auroraCyan)
                Text("智能过滤 M3U8 插播广告（\(viewModel.settings.adFilterEnabled ? "已开启" : "已关闭")）")
                    .font(.system(size: 12, weight: .medium))
                    .foregroundColor(LibreTheme.textPrimary)
                Spacer()
                Toggle("", isOn: Binding(
                    get: { viewModel.settings.adFilterEnabled },
                    set: { enabled in
                        viewModel.updateSettings { $0.adFilterEnabled = enabled }
                    }
                ))
                .labelsHidden()
                .tint(LibreTheme.electricViolet)
            }
            .padding(.horizontal, 14)
            .padding(.vertical, 10)
            .background(
                RoundedRectangle(cornerRadius: 12)
                    .fill(LibreTheme.cardSurfaceDark)
                    .overlay(RoundedRectangle(cornerRadius: 12).stroke(LibreTheme.borderDark, lineWidth: 1))
            )

            // 站点卡片列表
            LazyVStack(spacing: 10) {
                ForEach(viewModel.sources) { source in
                    sourceRow(source)
                }
            }
        }
    }

    private func sourceRow(_ source: VideoSource) -> some View {
        HStack(spacing: 12) {
            VStack(alignment: .leading, spacing: 5) {
                HStack(spacing: 6) {
                    Text(source.name)
                        .font(.system(size: 14, weight: .semibold))
                        .foregroundColor(LibreTheme.textPrimary)
                        .lineLimit(1)
                    if source.id == viewModel.activeSourceId {
                        Text("主源")
                            .font(.system(size: 10, weight: .semibold))
                            .foregroundColor(LibreTheme.auroraCyan)
                            .padding(.horizontal, 6)
                            .padding(.vertical, 2)
                            .background(Capsule().fill(LibreTheme.electricViolet.opacity(0.22)))
                    }
                }

                Text(source.apiUrl)
                    .font(.system(size: 11, design: .monospaced))
                    .foregroundColor(LibreTheme.textMuted)
                    .lineLimit(1)

                Button {
                    Haptics.light()
                    viewModel.pingSource(source.id)
                } label: {
                    let (text, color) = latencyBadge(for: source)
                    Text(text)
                        .font(.system(size: 10, weight: .semibold, design: .monospaced))
                        .foregroundColor(color)
                        .padding(.horizontal, 8)
                        .padding(.vertical, 4)
                        .background(
                            RoundedRectangle(cornerRadius: 6)
                                .fill(LibreTheme.cardSurfaceHigh)
                        )
                }
                .buttonStyle(.plain)
            }

            Spacer(minLength: 4)

            Toggle("", isOn: Binding(
                get: { source.enabled },
                set: { viewModel.toggleSourceEnabled(sourceId: source.id, enabled: $0) }
            ))
            .labelsHidden()
            .tint(LibreTheme.electricViolet)

            if !source.isMock {
                Button {
                    Haptics.light()
                    viewModel.deleteSource(source.id)
                } label: {
                    Image(systemName: "trash")
                        .font(.system(size: 14))
                        .foregroundColor(LibreTheme.textMuted)
                        .padding(6)
                }
                .buttonStyle(.plain)
            }
        }
        .padding(14)
        .background(
            RoundedRectangle(cornerRadius: 14)
                .fill(LibreTheme.cardSurfaceDark)
                .overlay(RoundedRectangle(cornerRadius: 14).stroke(LibreTheme.borderDark, lineWidth: 1))
        )
    }

    private func latencyBadge(for source: VideoSource) -> (String, Color) {
        switch source.status {
        case "testing": return ("测速中...", LibreTheme.auroraCyan)
        case "online": return ("\(source.latencyMs ?? 0)ms · 极速", LibreTheme.statusOnline)
        case "slow": return ("\(source.latencyMs ?? 0)ms · 较慢", LibreTheme.statusWarning)
        case "timeout": return ("超时 / 不可达", LibreTheme.statusError)
        default: return ("点击测速", LibreTheme.textMuted)
        }
    }

    // MARK: - Sheets

    private var addSourceSheet: some View {
        NavigationStack {
            Form {
                Section("数据源信息") {
                    TextField("站点名称（如：非凡资源）", text: $newName)
                    TextField("API URL（http/https 开头）", text: $newUrl)
                        .keyboardType(.URL)
                        .textInputAutocapitalization(.never)
                        .autocorrectionDisabled(true)
                }
                if let addError {
                    Section {
                        Text(addError)
                            .foregroundColor(LibreTheme.statusError)
                            .font(.system(size: 13))
                    }
                }
            }
            .scrollContentBackground(.hidden)
            .background(LibreTheme.backgroundDark)
            .navigationTitle("新增 CMS 数据源")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("取消") { showAddSheet = false }
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button("保存") {
                        switch viewModel.addSource(name: newName, apiUrl: newUrl) {
                        case .success:
                            showAddSheet = false
                        case .failure(let err):
                            addError = err.localizedDescription
                        }
                    }
                    .fontWeight(.bold)
                }
            }
        }
        .preferredColorScheme(.dark)
    }

    private var importJsonSheet: some View {
        NavigationStack {
            VStack(alignment: .leading, spacing: 12) {
                HStack {
                    Text("支持 [{name, api/url}] 或 sites")
                        .font(.system(size: 12))
                        .foregroundColor(LibreTheme.textMuted)
                    Spacer()
                    Button("粘贴剪贴板") {
                        if let paste = UIPasteboard.general.string {
                            importJson = paste
                            importError = nil
                        }
                    }
                    .font(.system(size: 12, weight: .semibold))
                    .foregroundColor(LibreTheme.electricViolet)

                    Button("填入示例") {
                        importJson = DemoMockSource.sampleImportJson
                        importError = nil
                    }
                    .font(.system(size: 12, weight: .semibold))
                    .foregroundColor(LibreTheme.auroraCyan)
                }

                TextEditor(text: $importJson)
                    .font(.system(size: 12, design: .monospaced))
                    .scrollContentBackground(.hidden)
                    .padding(10)
                    .background(
                        RoundedRectangle(cornerRadius: 12)
                            .fill(LibreTheme.cardSurfaceDark)
                            .overlay(RoundedRectangle(cornerRadius: 12).stroke(LibreTheme.borderDark, lineWidth: 1))
                    )
                    .frame(minHeight: 220)

                if let importError {
                    Text(importError)
                        .font(.system(size: 12))
                        .foregroundColor(LibreTheme.statusError)
                }

                Spacer()
            }
            .padding(16)
            .background(LibreTheme.backgroundDark.ignoresSafeArea())
            .navigationTitle("批量导入 JSON 订阅源")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("取消") { showImportSheet = false }
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button("开始导入") {
                        switch viewModel.importSourcesFromJson(importJson) {
                        case .success:
                            showImportSheet = false
                        case .failure(let err):
                            importError = err.localizedDescription
                        }
                    }
                    .fontWeight(.bold)
                }
            }
        }
        .preferredColorScheme(.dark)
    }

    private var playerSettingsSheet: some View {
        NavigationStack {
            Form {
                Section("播放体验") {
                    Toggle("自动连播下一集", isOn: Binding(
                        get: { viewModel.settings.autoPlayNext },
                        set: { val in viewModel.updateSettings { $0.autoPlayNext = val } }
                    ))
                    .tint(LibreTheme.electricViolet)

                    Picker("默认跳过片头时长", selection: Binding(
                        get: { viewModel.settings.skipIntroSec },
                        set: { val in viewModel.updateSettings { $0.skipIntroSec = val } }
                    )) {
                        Text("60 秒").tag(60)
                        Text("90 秒").tag(90)
                        Text("120 秒").tag(120)
                    }

                    Picker("默认播放倍速", selection: Binding(
                        get: { viewModel.settings.defaultSpeed },
                        set: { val in viewModel.updateSettings { $0.defaultSpeed = val } }
                    )) {
                        Text("0.75x").tag(Float(0.75))
                        Text("1.0x").tag(Float(1.0))
                        Text("1.25x").tag(Float(1.25))
                        Text("1.5x").tag(Float(1.5))
                        Text("2.0x").tag(Float(2.0))
                    }
                }

                Section("本地缓存（256MB LRU 自动管理）") {
                    HStack {
                        Text("已缓存视频分片")
                        Spacer()
                        Text(cacheSizeText)
                            .foregroundColor(LibreTheme.textMuted)
                            .font(.system(size: 13, design: .monospaced))
                    }
                    Button("清理视频分片缓存", role: .destructive) {
                        DiskMediaCache.shared.clearAll()
                        refreshCacheSize()
                        viewModel.showToast("已清理本地视频缓存")
                    }
                }
            }
            .scrollContentBackground(.hidden)
            .background(LibreTheme.backgroundDark)
            .navigationTitle("播放器设置")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .confirmationAction) {
                    Button("完成") { showSettingsSheet = false }
                }
            }
        }
        .preferredColorScheme(.dark)
    }

    private func refreshCacheSize() {
        let bytes = DiskMediaCache.shared.totalSizeBytes()
        let mb = Double(bytes) / (1024.0 * 1024.0)
        cacheSizeText = String(format: "%.1f MB", mb)
    }
}
