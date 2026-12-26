import UIKit

/// 屏幕方向控制器：
/// - iPhone 17 系列等手机端：默认竖屏，全屏播放无缝切换横屏，退出回竖屏
/// - iPad 端：始终解锁全方向，支持横竖屏与分屏自由旋转
public final class OrientationController {
    public static let shared = OrientationController()

    public var allowedOrientations: UIInterfaceOrientationMask =
        UIDevice.current.userInterfaceIdiom == .pad ? .all : .portrait

    private init() {}

    @MainActor
    public func update(forFullscreen isFullscreen: Bool) {
        let isIPad = UIDevice.current.userInterfaceIdiom == .pad
        if isIPad {
            allowedOrientations = .all
            return
        }

        let targetMask: UIInterfaceOrientationMask = isFullscreen ? .landscape : .portrait
        allowedOrientations = targetMask

        guard let scene = UIApplication.shared.connectedScenes
            .compactMap({ $0 as? UIWindowScene })
            .first(where: { $0.activationState == .foregroundActive })
            ?? UIApplication.shared.connectedScenes.compactMap({ $0 as? UIWindowScene }).first else {
            return
        }

        for window in scene.windows {
            window.rootViewController?.setNeedsUpdateOfSupportedInterfaceOrientations()
        }
        let prefs = UIWindowScene.GeometryPreferences.iOS(interfaceOrientations: targetMask)
        scene.requestGeometryUpdate(prefs) { _ in }
    }
}

public final class AppDelegate: NSObject, UIApplicationDelegate {
    public func application(
        _ application: UIApplication,
        supportedInterfaceOrientationsFor window: UIWindow?
    ) -> UIInterfaceOrientationMask {
        OrientationController.shared.allowedOrientations
    }
}
