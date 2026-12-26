import AVFoundation
import SwiftUI
import UIKit

/// 承载 AVPlayerLayer 的底层容器视图，支持 PiP 绑定与 适应/铺满 画面比例切换
public final class PlayerLayerContainerView: UIView {
    public override class var layerClass: AnyClass { AVPlayerLayer.self }

    public var playerLayer: AVPlayerLayer {
        // swiftlint:disable:next force_cast
        layer as! AVPlayerLayer
    }

    public override init(frame: CGRect) {
        super.init(frame: frame)
        backgroundColor = .black
    }

    public required init?(coder: NSCoder) {
        super.init(coder: coder)
        backgroundColor = .black
    }
}

public struct PlayerSurfaceView: UIViewRepresentable {
    @ObservedObject public var engine: PlayerEngine

    public init(engine: PlayerEngine) {
        self.engine = engine
    }

    public func makeUIView(context: Context) -> PlayerLayerContainerView {
        let view = PlayerLayerContainerView()
        engine.attachPlayerLayer(view.playerLayer)
        return view
    }

    public func updateUIView(_ uiView: PlayerLayerContainerView, context: Context) {
        if uiView.playerLayer.player !== engine.player {
            engine.attachPlayerLayer(uiView.playerLayer)
        }
        let desiredGravity: AVLayerVideoGravity = engine.isVideoFillMode ? .resizeAspectFill : .resizeAspect
        if uiView.playerLayer.videoGravity != desiredGravity {
            uiView.playerLayer.videoGravity = desiredGravity
        }
    }
}
