import AVFoundation
import AVKit
import Combine
import Foundation
import MediaPlayer
import UIKit

/// 播放器核心引擎：
/// - 统一封装 AVPlayer、低延迟缓冲策略、256MB 代理缓存、实时清晰度角标与 ABR 锁档
/// - 支持 PiP 画中画（含自动从内联切入 PiP）、AirPlay 与锁屏控制中心信息
/// - 内置 8s 起播看门狗与直链故障自动切线回调
@MainActor
public final class PlayerEngine: NSObject, ObservableObject {

    public let player: AVPlayer = {
        let p = AVPlayer()
        p.automaticallyWaitsToMinimizeStalling = false
        p.allowsExternalPlayback = true
        return p
    }()

    @Published public var isPlaying: Bool = false
    @Published public var isBuffering: Bool = true
    @Published public var currentPositionMs: Int64 = 0
    @Published public var durationMs: Int64 = 0
    @Published public var playbackError: String?
    @Published public var currentResolutionLabel: String = ""
    @Published public var qualityOptions: [VideoQualityOption] = []
    @Published public var selectedQualityLabel: String?
    @Published public var isVideoFillMode: Bool = false
    @Published public var isPipPossible: Bool = false
    @Published public var isPipActive: Bool = false

    public var onPlaybackEnded: (() -> Void)?
    public var onDirectStreamFailed: ((String) -> Bool)?

    private var currentOriginalUrl: String = ""
    private var currentTitle: String = ""
    private var currentEpisodeTitle: String = ""
    private var selectedSpeed: Float = 1.0
    private var isBoosted: Bool = false
    private var pendingSeekMs: Int64 = 0
    private var hasStartedThisItem: Bool = false

    private var timeObserverToken: Any?
    private var statusObservation: NSKeyValueObservation?
    private var sizeObservation: NSKeyValueObservation?
    private var timeControlObservation: NSKeyValueObservation?
    private var bufferEmptyObservation: NSKeyValueObservation?
    private var likelyKeepUpObservation: NSKeyValueObservation?
    private var endNotificationObserver: NSObjectProtocol?
    private var stallWatchdogTask: Task<Void, Never>?
    private var pipController: AVPictureInPictureController?

    public override init() {
        super.init()
        configureAudioSession()
        observePlayerState()

        LocalHLSProxy.shared.onQualitiesDiscovered = { [weak self] url, options in
            Task { @MainActor [weak self] in
                guard let self, self.currentOriginalUrl == url else { return }
                self.qualityOptions = options
            }
        }
    }

    private func configureAudioSession() {
        let session = AVAudioSession.sharedInstance()
        try? session.setCategory(.playback, mode: .moviePlayback, options: [.allowAirPlay])
        try? session.setActive(true)
    }

    private func observePlayerState() {
        timeControlObservation = player.observe(\.timeControlStatus, options: [.new]) { [weak self] player, _ in
            Task { @MainActor [weak self] in
                guard let self else { return }
                switch player.timeControlStatus {
                case .playing:
                    self.isPlaying = true
                    self.isBuffering = false
                    self.hasStartedThisItem = true
                    self.stallWatchdogTask?.cancel()
                case .waitingToPlayAtSpecifiedRate:
                    self.isPlaying = false
                    self.isBuffering = true
                case .paused:
                    self.isPlaying = false
                    if self.hasStartedThisItem {
                        self.isBuffering = false
                    }
                @unknown default:
                    break
                }
            }
        }

        let interval = CMTime(seconds: 0.5, preferredTimescale: 600)
        timeObserverToken = player.addPeriodicTimeObserver(forInterval: interval, queue: .main) { [weak self] time in
            Task { @MainActor [weak self] in
                guard let self else { return }
                if time.isNumeric && time.seconds.isFinite {
                    self.currentPositionMs = max(0, Int64(time.seconds * 1000))
                }
                if let dur = self.player.currentItem?.duration, dur.isNumeric && dur.seconds.isFinite && dur.seconds > 0 {
                    self.durationMs = Int64(dur.seconds * 1000)
                }
                self.updateNowPlayingInfo()
            }
        }
    }

    public func attachPlayerLayer(_ layer: AVPlayerLayer) {
        layer.player = player
        layer.videoGravity = isVideoFillMode ? .resizeAspectFill : .resizeAspect

        guard AVPictureInPictureController.isPictureInPictureSupported() else {
            isPipPossible = false
            return
        }
        if pipController == nil || pipController?.playerLayer !== layer {
            let pip = AVPictureInPictureController(playerLayer: layer)
            pip?.delegate = self
            pip?.canStartPictureInPictureAutomaticallyFromInline = true
            pipController = pip
            isPipPossible = pip?.isPictureInPicturePossible ?? true
        }
    }

    public func startPip() -> Bool {
        guard let pip = pipController, AVPictureInPictureController.isPictureInPictureSupported() else {
            return false
        }
        if pip.isPictureInPictureActive {
            pip.stopPictureInPicture()
        } else {
            pip.startPictureInPicture()
        }
        return true
    }

    public func load(
        episode: PlayEpisode,
        vodTitle: String,
        seekMs: Int64 = 0,
        speed: Float = 1.0,
        isIPad: Bool = false
    ) {
        stallWatchdogTask?.cancel()
        clearItemObservers()

        currentOriginalUrl = episode.url
        currentTitle = vodTitle
        currentEpisodeTitle = episode.title
        selectedSpeed = speed
        pendingSeekMs = seekMs
        hasStartedThisItem = false
        playbackError = nil
        currentResolutionLabel = ""
        qualityOptions = LocalHLSProxy.shared.cachedQualities(for: episode.url)
        selectedQualityLabel = nil

        guard episode.isDirectStream else {
            player.pause()
            player.replaceCurrentItem(with: nil)
            isPlaying = false
            isBuffering = false
            playbackError = "当前线路为网页解析链接（非 .m3u8 / .mp4 直链），请切换其他直链线路播放。"
            return
        }

        startAssetPlayback(streamUrl: episode.url, seekMs: seekMs, isIPad: isIPad, preserveQualityList: false)
    }

    public func selectQuality(_ option: VideoQualityOption?, isIPad: Bool) {
        guard !currentOriginalUrl.isEmpty else { return }
        let keepPos = currentPositionMs
        selectedQualityLabel = option?.label
        let targetUrl = option?.variantUrl ?? currentOriginalUrl
        startAssetPlayback(streamUrl: targetUrl, seekMs: keepPos, isIPad: isIPad, preserveQualityList: true)
    }

    private func startAssetPlayback(
        streamUrl: String,
        seekMs: Int64,
        isIPad: Bool,
        preserveQualityList: Bool
    ) {
        stallWatchdogTask?.cancel()
        clearItemObservers()
        isBuffering = true
        playbackError = nil
        hasStartedThisItem = false
        pendingSeekMs = seekMs

        if !preserveQualityList {
            qualityOptions = LocalHLSProxy.shared.cachedQualities(for: currentOriginalUrl)
        }

        let isManifest = streamUrl.lowercased().contains(".m3u8")
        guard let playUrl = LocalHLSProxy.shared.proxyURL(for: streamUrl, isManifest: isManifest)
            ?? URL(string: streamUrl) else {
            isBuffering = false
            playbackError = "视频地址无效，请尝试切换其他线路。"
            return
        }

        let asset = AVURLAsset(url: playUrl, options: [
            "AVURLAssetHTTPHeaderFieldsKey": ["User-Agent": CmsRepository.mobileUserAgent]
        ])
        let item = AVPlayerItem(asset: asset)
        // iPad 大内存预缓冲 90s，iPhone 17 系列 60s，抗免费 CDN 抖动
        item.preferredForwardBufferDuration = isIPad ? 90 : 60
        item.canUseNetworkResourcesForLiveStreamingWhilePaused = true

        attachItemObservers(to: item)
        player.replaceCurrentItem(with: item)

        // 起播看门狗：若 10 秒仍未就绪且无进展，允许自动切线或提示错误
        stallWatchdogTask = Task { [weak self] in
            try? await Task.sleep(nanoseconds: 10_000_000_000)
            guard let self, !Task.isCancelled else { return }
            if !self.hasStartedThisItem && self.playbackError == nil {
                let fallbackHandled = self.onDirectStreamFailed?("当前线路连接超时") ?? false
                if !fallbackHandled {
                    self.isBuffering = false
                    self.playbackError = "视频源响应超时（10s），请点击重试或切换其他线路。"
                }
            }
        }
    }

    private func attachItemObservers(to item: AVPlayerItem) {
        statusObservation = item.observe(\.status, options: [.new]) { [weak self] item, _ in
            Task { @MainActor [weak self] in
                guard let self else { return }
                switch item.status {
                case .readyToPlay:
                    self.stallWatchdogTask?.cancel()
                    self.playbackError = nil
                    if item.duration.isNumeric && item.duration.seconds.isFinite && item.duration.seconds > 0 {
                        self.durationMs = Int64(item.duration.seconds * 1000)
                    }
                    let size = item.presentationSize
                    if size.width > 0 && size.height > 0 {
                        self.currentResolutionLabel = resolutionLabel(width: Int(size.width), height: Int(size.height))
                    }
                    if self.pendingSeekMs > 2_000 {
                        let target = CMTime(seconds: Double(self.pendingSeekMs) / 1000.0, preferredTimescale: 600)
                        self.pendingSeekMs = 0
                        _ = await self.player.seek(to: target, toleranceBefore: .zero, toleranceAfter: .zero)
                    }
                    self.applyPlaybackRate(playImmediately: true)
                    self.isBuffering = false
                    self.hasStartedThisItem = true
                case .failed:
                    self.stallWatchdogTask?.cancel()
                    self.isBuffering = false
                    self.isPlaying = false
                    let msg = item.error?.localizedDescription ?? "视频流加载失败"
                    let handled = self.onDirectStreamFailed?(msg) ?? false
                    if !handled {
                        self.playbackError = "播放失败（\(msg)），请点击重试或切换其他线路。"
                    }
                case .unknown:
                    break
                @unknown default:
                    break
                }
            }
        }

        sizeObservation = item.observe(\.presentationSize, options: [.new]) { [weak self] item, _ in
            Task { @MainActor [weak self] in
                guard let self else { return }
                let size = item.presentationSize
                let label = resolutionLabel(width: Int(size.width), height: Int(size.height))
                if !label.isEmpty {
                    self.currentResolutionLabel = label
                }
            }
        }

        bufferEmptyObservation = item.observe(\.isPlaybackBufferEmpty, options: [.new]) { [weak self] item, _ in
            Task { @MainActor [weak self] in
                guard let self else { return }
                if item.isPlaybackBufferEmpty {
                    self.isBuffering = true
                }
            }
        }

        likelyKeepUpObservation = item.observe(\.isPlaybackLikelyToKeepUp, options: [.new]) { [weak self] item, _ in
            Task { @MainActor [weak self] in
                guard let self else { return }
                if item.isPlaybackLikelyToKeepUp {
                    self.isBuffering = false
                }
            }
        }

        endNotificationObserver = NotificationCenter.default.addObserver(
            forName: .AVPlayerItemDidPlayToEndTime,
            object: item,
            queue: .main
        ) { [weak self] _ in
            Task { @MainActor [weak self] in
                guard let self else { return }
                self.isPlaying = false
                self.isBuffering = false
                self.onPlaybackEnded?()
            }
        }
    }

    private func clearItemObservers() {
        statusObservation?.invalidate()
        statusObservation = nil
        sizeObservation?.invalidate()
        sizeObservation = nil
        bufferEmptyObservation?.invalidate()
        bufferEmptyObservation = nil
        likelyKeepUpObservation?.invalidate()
        likelyKeepUpObservation = nil
        if let token = endNotificationObserver {
            NotificationCenter.default.removeObserver(token)
            endNotificationObserver = nil
        }
    }

    public func togglePlayPause() {
        if isPlaying {
            player.pause()
        } else {
            applyPlaybackRate(playImmediately: true)
        }
    }

    public func pause() {
        player.pause()
    }

    public func seek(toMs targetMs: Int64) {
        let clamped = max(0, durationMs > 0 ? min(targetMs, durationMs) : targetMs)
        currentPositionMs = clamped
        let cm = CMTime(seconds: Double(clamped) / 1000.0, preferredTimescale: 600)
        player.seek(to: cm, toleranceBefore: CMTime(seconds: 0.3, preferredTimescale: 600), toleranceAfter: CMTime(seconds: 0.3, preferredTimescale: 600))
    }

    public func setSpeed(_ speed: Float) {
        selectedSpeed = speed
        if isPlaying {
            player.rate = isBoosted ? 2.5 : selectedSpeed
        }
    }

    public func setBoosted(_ boosted: Bool) {
        isBoosted = boosted
        if isPlaying {
            player.rate = boosted ? 2.5 : selectedSpeed
        }
    }

    private func applyPlaybackRate(playImmediately: Bool) {
        let targetRate: Float = isBoosted ? 2.5 : selectedSpeed
        if playImmediately {
            player.playImmediately(atRate: targetRate)
        } else {
            player.rate = targetRate
        }
    }

    private func updateNowPlayingInfo() {
        guard !currentTitle.isEmpty else { return }
        var info: [String: Any] = [
            MPMediaItemPropertyTitle: currentEpisodeTitle.isEmpty ? currentTitle : "\(currentTitle) · \(currentEpisodeTitle)",
            MPMediaItemPropertyArtist: "LibrePlay",
            MPNowPlayingInfoPropertyElapsedPlaybackTime: Double(currentPositionMs) / 1000.0,
            MPNowPlayingInfoPropertyPlaybackRate: isPlaying ? (isBoosted ? 2.5 : selectedSpeed) : 0.0
        ]
        if durationMs > 0 {
            info[MPMediaItemPropertyPlaybackDuration] = Double(durationMs) / 1000.0
        }
        MPNowPlayingInfoCenter.default().nowPlayingInfo = info
    }

    public func releasePlayer() {
        stallWatchdogTask?.cancel()
        clearItemObservers()
        timeControlObservation?.invalidate()
        timeControlObservation = nil
        if let token = timeObserverToken {
            player.removeTimeObserver(token)
            timeObserverToken = nil
        }
        player.pause()
        player.replaceCurrentItem(with: nil)
        MPNowPlayingInfoCenter.default().nowPlayingInfo = nil
    }
}

extension PlayerEngine: AVPictureInPictureControllerDelegate {
    nonisolated public func pictureInPictureControllerWillStartPictureInPicture(_ pictureInPictureController: AVPictureInPictureController) {
        Task { @MainActor in self.isPipActive = true }
    }

    nonisolated public func pictureInPictureControllerDidStopPictureInPicture(_ pictureInPictureController: AVPictureInPictureController) {
        Task { @MainActor in self.isPipActive = false }
    }
}
