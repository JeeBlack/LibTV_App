import SwiftUI

@main
public struct LibrePlayApp: App {
    @UIApplicationDelegateAdaptor(AppDelegate.self) private var appDelegate
    @StateObject private var viewModel = AppViewModel()

    public init() {}

    public var body: some Scene {
        WindowGroup {
            LibrePlayRootView(viewModel: viewModel)
                .preferredColorScheme(.dark)
        }
    }
}

private struct LibrePlayRootView: View {
    @ObservedObject var viewModel: AppViewModel
    @State private var selectedTab: MainTab = .home
    @State private var navPath = NavigationPath()

    private var showBottomBar: Bool {
        navPath.isEmpty && (selectedTab == .home || selectedTab == .sourceHub)
    }

    var body: some View {
        GeometryReader { geo in
            let spec = AdaptiveLayoutSpec(size: geo.size)
            ZStack(alignment: .bottom) {
                LibreTheme.backgroundDark
                    .ignoresSafeArea()

                NavigationStack(path: $navPath) {
                    Group {
                        switch selectedTab {
                        case .home:
                            HomeView(
                                viewModel: viewModel,
                                spec: spec,
                                onOpenSearch: {
                                    selectedTab = .search
                                },
                                onOpenDetail: { vod in
                                    viewModel.primeDetail(vod)
                                    navPath.append(DetailRouteTarget(sourceId: vod.sourceId, vodId: vod.vodId))
                                }
                            )
                        case .search:
                            SearchView(
                                viewModel: viewModel,
                                spec: spec,
                                onBack: {
                                    selectedTab = .home
                                },
                                onOpenDetail: { vod in
                                    viewModel.primeDetail(vod)
                                    navPath.append(DetailRouteTarget(sourceId: vod.sourceId, vodId: vod.vodId))
                                }
                            )
                        case .sourceHub:
                            SourceHubView(
                                viewModel: viewModel,
                                spec: spec,
                                onOpenDetail: { sourceId, vodId in
                                    navPath.append(DetailRouteTarget(sourceId: sourceId, vodId: vodId))
                                }
                            )
                        }
                    }
                    .toolbar(.hidden, for: .navigationBar)
                    .navigationDestination(for: DetailRouteTarget.self) { target in
                        DetailPlayerView(
                            viewModel: viewModel,
                            sourceId: target.sourceId,
                            vodId: target.vodId,
                            onBack: {
                                if !navPath.isEmpty {
                                    navPath.removeLast()
                                }
                            }
                        )
                        .toolbar(.hidden, for: .navigationBar)
                    }
                }
                .tint(LibreTheme.electricViolet)

                if showBottomBar {
                    FloatingBottomNav(
                        activeTab: selectedTab,
                        isWide: spec.isWideWindow,
                        onSelect: { tab in
                            selectedTab = tab
                        }
                    )
                }

                ToastOverlay(message: viewModel.toastMessage)
                    .padding(.bottom, showBottomBar ? 78 : 26)
                    .animation(.easeInOut(duration: 0.2), value: viewModel.toastMessage)
            }
        }
    }
}
