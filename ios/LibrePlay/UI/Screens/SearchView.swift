import SwiftUI

public struct SearchView: View {
    @ObservedObject public var viewModel: AppViewModel
    public let spec: AdaptiveLayoutSpec
    public let onBack: () -> Void
    public let onOpenDetail: (VodItem) -> Void

    @State private var query: String = ""
    @State private var hasSubmitted: Bool = false
    @FocusState private var isSearchFocused: Bool

    public init(
        viewModel: AppViewModel,
        spec: AdaptiveLayoutSpec,
        onBack: @escaping () -> Void,
        onOpenDetail: @escaping (VodItem) -> Void
    ) {
        self.viewModel = viewModel
        self.spec = spec
        self.onBack = onBack
        self.onOpenDetail = onOpenDetail
    }

    private func triggerSearch(_ keyword: String) {
        let trimmed = keyword.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty else { return }
        query = trimmed
        hasSubmitted = true
        isSearchFocused = false
        Haptics.light()
        viewModel.search(trimmed)
    }

    public var body: some View {
        VStack(spacing: 0) {
            VStack(spacing: 0) {
                searchHeader
                searchContent
            }
            .frame(maxWidth: min(spec.contentMaxWidth, 1160))
            .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .top)
        }
        .background(LibreTheme.backgroundDark.ignoresSafeArea())
    }

    private var searchHeader: some View {
        HStack(spacing: 8) {
            Button {
                isSearchFocused = false
                onBack()
            } label: {
                Image(systemName: "chevron.left")
                    .font(.system(size: 16, weight: .semibold))
                    .foregroundColor(LibreTheme.textPrimary)
                    .frame(width: 38, height: 38)
            }
            .buttonStyle(.plain)
            .accessibilityLabel("返回")

            HStack(spacing: 8) {
                Image(systemName: "magnifyingglass")
                    .font(.system(size: 14, weight: .medium))
                    .foregroundColor(LibreTheme.electricViolet)

                TextField("输入片名聚合所有启用源...", text: $query)
                    .font(.system(size: 14))
                    .foregroundColor(LibreTheme.textPrimary)
                    .submitLabel(.search)
                    .focused($isSearchFocused)
                    .onSubmit {
                        triggerSearch(query)
                    }

                if !query.isEmpty {
                    Button {
                        query = ""
                        hasSubmitted = false
                        viewModel.clearSearchResults()
                    } label: {
                        Image(systemName: "xmark.circle.fill")
                            .font(.system(size: 15))
                            .foregroundColor(LibreTheme.textMuted)
                    }
                    .buttonStyle(.plain)
                }
            }
            .padding(.horizontal, 14)
            .padding(.vertical, 10)
            .background(
                Capsule()
                    .fill(LibreTheme.cardSurfaceDark)
                    .overlay(
                        Capsule().stroke(
                            isSearchFocused ? LibreTheme.electricViolet : LibreTheme.borderDark,
                            lineWidth: 1
                        )
                    )
            )

            Button {
                triggerSearch(query)
            } label: {
                Text("搜索")
                    .font(.system(size: 14, weight: .semibold))
                    .foregroundColor(LibreTheme.electricViolet)
                    .padding(.horizontal, 8)
                    .padding(.vertical, 8)
            }
            .buttonStyle(.plain)
        }
        .padding(.horizontal, spec.horizontalPadding)
        .padding(.top, 8)
        .padding(.bottom, 10)
    }

    @ViewBuilder
    private var searchContent: some View {
        if !hasSubmitted && viewModel.searchResults.isEmpty && !viewModel.isSearching {
            ScrollView(showsIndicators: false) {
                VStack(alignment: .leading, spacing: 14) {
                    HStack {
                        Text("搜索历史")
                            .font(.system(size: 14, weight: .semibold))
                            .foregroundColor(LibreTheme.textPrimary)
                        Spacer()
                        if !viewModel.searchHistory.isEmpty {
                            Button("清空") {
                                viewModel.clearSearchHistory()
                            }
                            .font(.system(size: 12))
                            .foregroundColor(LibreTheme.textMuted)
                            .buttonStyle(.plain)
                        }
                    }

                    if viewModel.searchHistory.isEmpty {
                        Text("暂无搜索记录，输入关键词开始多源聚合搜索。")
                            .font(.system(size: 12))
                            .foregroundColor(LibreTheme.textMuted)
                    } else {
                        ScrollView(.horizontal, showsIndicators: false) {
                            HStack(spacing: 8) {
                                ForEach(viewModel.searchHistory, id: \.self) { term in
                                    Button {
                                        triggerSearch(term)
                                    } label: {
                                        Text(term)
                                            .font(.system(size: 12, weight: .medium))
                                            .foregroundColor(LibreTheme.textPrimary)
                                            .padding(.horizontal, 13)
                                            .padding(.vertical, 7)
                                            .background(
                                                Capsule()
                                                    .fill(LibreTheme.cardSurfaceDark)
                                                    .overlay(Capsule().stroke(LibreTheme.borderDark, lineWidth: 1))
                                            )
                                    }
                                    .buttonStyle(.plain)
                                }
                            }
                        }
                    }

                    // 提示卡片
                    let enabledCount = viewModel.sources.filter { $0.enabled }.count
                    HStack(alignment: .top, spacing: 10) {
                        Image(systemName: "bolt.fill")
                            .font(.system(size: 14))
                            .foregroundColor(LibreTheme.auroraCyan)
                            .padding(.top, 2)
                        Text("当前已启用 \(enabledCount) 个数据源。搜索时将并发请求所有启用源（互不阻塞），自动过滤无关返回并按相关性与响应延迟排序。")
                            .font(.system(size: 12))
                            .foregroundColor(LibreTheme.textMuted)
                            .lineSpacing(3)
                    }
                    .padding(14)
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .background(
                        RoundedRectangle(cornerRadius: 12)
                            .fill(LibreTheme.cardSurfaceDark)
                            .overlay(RoundedRectangle(cornerRadius: 12).stroke(LibreTheme.borderDark, lineWidth: 1))
                    )
                    .padding(.top, 4)
                }
                .padding(.horizontal, spec.horizontalPadding)
                .padding(.top, 8)
            }
        } else {
            VStack(spacing: 0) {
                // 实时聚合状态条
                HStack {
                    if viewModel.isSearching {
                        HStack(spacing: 8) {
                            ProgressView()
                                .progressViewStyle(CircularProgressViewStyle(tint: LibreTheme.electricViolet))
                                .scaleEffect(0.75)
                            Text("正在并发聚合 \(viewModel.searchProgress.completed + viewModel.searchProgress.failed)/\(viewModel.searchProgress.total) 源 · 已命中 \(viewModel.searchResults.count) 条")
                                .font(.system(size: 12))
                                .foregroundColor(LibreTheme.textMuted)
                        }
                    } else {
                        Text("已从 \(viewModel.searchProgress.total) 个启用源聚合出 \(viewModel.searchResults.count) 条结果")
                            .font(.system(size: 12))
                            .foregroundColor(LibreTheme.textMuted)
                    }
                    Spacer()
                    HStack(spacing: 3) {
                        Image(systemName: "bolt.fill")
                            .font(.system(size: 10))
                            .foregroundColor(LibreTheme.statusOnline)
                        Text("按延迟排序")
                            .font(.system(size: 11))
                            .foregroundColor(LibreTheme.textMuted)
                    }
                }
                .padding(.horizontal, spec.horizontalPadding)
                .padding(.vertical, 8)

                if viewModel.searchResults.isEmpty && !viewModel.isSearching {
                    VStack(spacing: 10) {
                        Image(systemName: "magnifyingglass")
                            .font(.system(size: 32))
                            .foregroundColor(LibreTheme.textMuted)
                        Text("未在已启用源中找到匹配影片")
                            .font(.system(size: 14, weight: .medium))
                            .foregroundColor(LibreTheme.textPrimary)
                        Text("请尝试缩短关键词或在「我的」中启用更多数据源")
                            .font(.system(size: 12))
                            .foregroundColor(LibreTheme.textMuted)
                    }
                    .frame(maxWidth: .infinity, maxHeight: .infinity)
                } else {
                    ScrollView(showsIndicators: false) {
                        let colCount = spec.useSearchTwoColumn ? 2 : 1
                        let columns = Array(
                            repeating: GridItem(.flexible(), spacing: 12, alignment: .top),
                            count: colCount
                        )
                        LazyVGrid(columns: columns, spacing: 12) {
                            ForEach(viewModel.searchResults) { item in
                                SearchResultCard(vod: item) {
                                    isSearchFocused = false
                                    Haptics.light()
                                    onOpenDetail(item)
                                }
                            }
                        }
                        .padding(.horizontal, spec.horizontalPadding)
                        .padding(.top, 4)
                        .padding(.bottom, 32)
                    }
                }
            }
        }
    }
}

private struct SearchResultCard: View {
    let vod: VodItem
    let onClick: () -> Void

    var body: some View {
        Button(action: onClick) {
            HStack(spacing: 12) {
                ZStack(alignment: .topTrailing) {
                    PosterImage(url: vod.vodPic, title: vod.vodName)
                    if !vod.vodRemarks.isEmpty {
                        Text(vod.vodRemarks)
                            .font(.system(size: 9, weight: .medium))
                            .foregroundColor(LibreTheme.textPrimary)
                            .lineLimit(1)
                            .padding(.horizontal, 4)
                            .padding(.vertical, 2)
                            .background(RoundedRectangle(cornerRadius: 4).fill(LibreTheme.backgroundDark.opacity(0.84)))
                            .padding(4)
                    }
                }
                .frame(width: 78, height: 112)
                .clipShape(RoundedRectangle(cornerRadius: 10))
                .overlay(RoundedRectangle(cornerRadius: 10).stroke(LibreTheme.borderDark, lineWidth: 1))

                VStack(alignment: .leading, spacing: 5) {
                    Text(vod.vodName)
                        .font(.system(size: 14, weight: .semibold))
                        .foregroundColor(LibreTheme.textPrimary)
                        .lineLimit(1)

                    let meta = [
                        vod.vodYear.isEmpty ? nil : vod.vodYear,
                        vod.vodArea.isEmpty ? nil : vod.vodArea,
                        vod.typeName.isEmpty ? nil : vod.typeName
                    ].compactMap { $0 }.joined(separator: " · ")

                    if !meta.isEmpty {
                        Text(meta)
                            .font(.system(size: 11))
                            .foregroundColor(LibreTheme.textMuted)
                            .lineLimit(1)
                    }

                    Text(vod.vodContent.isEmpty ? "点击进入详情页选集播放" : vod.vodContent)
                        .font(.system(size: 11))
                        .foregroundColor(LibreTheme.textMuted.opacity(0.85))
                        .lineLimit(2)

                    Spacer(minLength: 4)

                    HStack(spacing: 6) {
                        let routeTag = vod.routes.isEmpty ? "" : " · \(vod.routes.count)线路"
                        let msTag = vod.latencyMs.map { " · \($0)ms" } ?? ""
                        Text("\(vod.sourceName)\(routeTag)\(msTag)")
                            .font(.system(size: 10, weight: .semibold, design: .monospaced))
                            .foregroundColor(LibreTheme.onPrimaryContainerDark)
                            .lineLimit(1)
                            .padding(.horizontal, 8)
                            .padding(.vertical, 4)
                            .background(
                                RoundedRectangle(cornerRadius: 6)
                                    .fill(LibreTheme.primaryContainerDark.opacity(0.9))
                            )

                        Spacer(minLength: 4)

                        Text("立即播放")
                            .font(.system(size: 11, weight: .semibold))
                            .foregroundColor(LibreTheme.onPrimaryDark)
                            .padding(.horizontal, 11)
                            .padding(.vertical, 5)
                            .background(Capsule().fill(LibreTheme.electricViolet))
                    }
                }
                .frame(minHeight: 112)
            }
            .padding(11)
            .background(
                RoundedRectangle(cornerRadius: 14)
                    .fill(LibreTheme.cardSurfaceDark)
                    .overlay(RoundedRectangle(cornerRadius: 14).stroke(LibreTheme.borderDark, lineWidth: 1))
            )
        }
        .buttonStyle(.plain)
    }
}
