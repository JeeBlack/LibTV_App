import CryptoKit
import Foundation

/// 256MB LRU 本地磁盘分片缓存：
/// - 为 .ts / .m4s / .mp4 分片提供零延迟本地命中
/// - 支持自动淘汰最久未访问文件，避免占用过多 iPhone/iPad 存储空间
public final class DiskMediaCache {

    public static let shared = DiskMediaCache()

    private let maxBytes: Int64
    private let cacheDir: URL
    private let fileManager = FileManager.default
    private let lock = NSLock()

    public init(maxBytes: Int64 = 256 * 1024 * 1024, directoryName: String = "libreplay_media_cache") {
        self.maxBytes = maxBytes
        let base = FileManager.default.urls(for: .cachesDirectory, in: .userDomainMask).first
            ?? URL(fileURLWithPath: NSTemporaryDirectory(), isDirectory: true)
        self.cacheDir = base.appendingPathComponent(directoryName, isDirectory: true)
        try? fileManager.createDirectory(at: cacheDir, withIntermediateDirectories: true)
    }

    private func fileURL(for key: String) -> URL {
        let digest = SHA256.hash(data: Data(key.utf8))
        let hex = digest.map { String(format: "%02x", $0) }.joined()
        return cacheDir.appendingPathComponent(hex, isDirectory: false)
    }

    public func read(forKey key: String) -> Data? {
        lock.lock()
        let url = fileURL(for: key)
        guard fileManager.fileExists(atPath: url.path) else {
            lock.unlock()
            return nil
        }
        // 更新访问时间戳用于 LRU 淘汰
        try? fileManager.setAttributes([.modificationDate: Date()], ofItemAtPath: url.path)
        lock.unlock()
        return try? Data(contentsOf: url, options: [.mappedIfSafe])
    }

    public func contains(key: String) -> Bool {
        lock.lock()
        defer { lock.unlock() }
        return fileManager.fileExists(atPath: fileURL(for: key).path)
    }

    public func store(_ data: Data, forKey key: String) {
        // 单文件超过 16MB 不落盘整包（避免巨型 MP4 挤爆分片缓存）
        guard !data.isEmpty, data.count <= 16 * 1024 * 1024 else { return }
        lock.lock()
        defer { lock.unlock() }

        let target = fileURL(for: key)
        let temp = cacheDir.appendingPathComponent("tmp_\(UUID().uuidString)")
        do {
            try data.write(to: temp, options: .atomic)
            if fileManager.fileExists(atPath: target.path) {
                try? fileManager.removeItem(at: target)
            }
            try fileManager.moveItem(at: temp, to: target)
            evictIfNeededLocked()
        } catch {
            try? fileManager.removeItem(at: temp)
        }
    }

    public func totalSizeBytes() -> Int64 {
        lock.lock()
        defer { lock.unlock() }
        guard let urls = try? fileManager.contentsOfDirectory(
            at: cacheDir,
            includingPropertiesForKeys: [.fileSizeKey],
            options: [.skipsHiddenFiles]
        ) else {
            return 0
        }
        return urls.reduce(into: Int64(0)) { sum, url in
            let size = (try? url.resourceValues(forKeys: [.fileSizeKey]).fileSize) ?? 0
            sum += Int64(size)
        }
    }

    public func clearAll() {
        lock.lock()
        defer { lock.unlock() }
        guard let urls = try? fileManager.contentsOfDirectory(at: cacheDir, includingPropertiesForKeys: nil) else {
            return
        }
        for url in urls {
            try? fileManager.removeItem(at: url)
        }
    }

    private func evictIfNeededLocked() {
        guard let urls = try? fileManager.contentsOfDirectory(
            at: cacheDir,
            includingPropertiesForKeys: [.fileSizeKey, .contentModificationDateKey],
            options: [.skipsHiddenFiles]
        ) else {
            return
        }

        struct FileEntry {
            let url: URL
            let size: Int64
            let modDate: Date
        }

        var entries: [FileEntry] = []
        var total: Int64 = 0
        for url in urls {
            let values = try? url.resourceValues(forKeys: [.fileSizeKey, .contentModificationDateKey])
            let size = Int64(values?.fileSize ?? 0)
            let date = values?.contentModificationDate ?? .distantPast
            entries.append(FileEntry(url: url, size: size, modDate: date))
            total += size
        }

        guard total > maxBytes else { return }

        entries.sort { $0.modDate < $1.modDate }
        let targetLimit = Int64(Double(maxBytes) * 0.85)
        for entry in entries {
            if total <= targetLimit { break }
            try? fileManager.removeItem(at: entry.url)
            total -= entry.size
        }
    }
}
