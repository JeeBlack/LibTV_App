import Foundation

public struct VideoSource: Codable, Identifiable, Equatable, Hashable, Sendable {
    public let id: String
    public var name: String
    public var apiUrl: String
    public var enabled: Bool
    public var isMock: Bool
    public var latencyMs: Int64?
    public var status: String // idle, testing, online, slow, timeout

    public init(
        id: String,
        name: String,
        apiUrl: String,
        enabled: Bool = true,
        isMock: Bool = false,
        latencyMs: Int64? = nil,
        status: String = "idle"
    ) {
        self.id = id
        self.name = name
        self.apiUrl = apiUrl
        self.enabled = enabled
        self.isMock = isMock
        self.latencyMs = latencyMs
        self.status = status
    }
}

public struct PlayerSettings: Codable, Equatable, Sendable {
    public var adFilterEnabled: Bool
    public var autoPlayNext: Bool
    public var defaultSpeed: Float
    public var skipIntroSec: Int

    public init(
        adFilterEnabled: Bool = true,
        autoPlayNext: Bool = true,
        defaultSpeed: Float = 1.0,
        skipIntroSec: Int = 90
    ) {
        self.adFilterEnabled = adFilterEnabled
        self.autoPlayNext = autoPlayNext
        self.defaultSpeed = defaultSpeed
        self.skipIntroSec = skipIntroSec
    }
}

public struct CmsClass: Codable, Identifiable, Equatable, Hashable, Sendable {
    public let typeId: String
    public let typeName: String
    public let typePid: String

    public var id: String { "\(typeId)_\(typeName)" }

    enum CodingKeys: String, CodingKey {
        case typeId = "type_id"
        case typeName = "type_name"
        case typePid = "type_pid"
    }

    public init(typeId: String = "", typeName: String = "", typePid: String = "") {
        self.typeId = typeId
        self.typeName = typeName
        self.typePid = typePid
    }

    public init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        self.typeId = c.decodeFlexibleString(forKey: .typeId)
        self.typeName = c.decodeFlexibleString(forKey: .typeName)
        self.typePid = c.decodeFlexibleString(forKey: .typePid)
    }
}

public struct CmsVodDto: Decodable {
    public let vodId: String
    public let vodName: String
    public let vodPic: String
    public let vodRemarks: String
    public let typeId: String
    public let typeName: String
    public let vodYear: String
    public let vodArea: String
    public let vodScore: String
    public let vodActor: String
    public let vodDirector: String
    public let vodContent: String
    public let vodPlayFrom: String
    public let vodPlayUrl: String

    enum CodingKeys: String, CodingKey {
        case vodId = "vod_id"
        case vodName = "vod_name"
        case vodPic = "vod_pic"
        case vodRemarks = "vod_remarks"
        case typeId = "type_id"
        case typeName = "type_name"
        case vodYear = "vod_year"
        case vodArea = "vod_area"
        case vodScore = "vod_score"
        case vodActor = "vod_actor"
        case vodDirector = "vod_director"
        case vodContent = "vod_content"
        case vodPlayFrom = "vod_play_from"
        case vodPlayUrl = "vod_play_url"
    }

    public init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        self.vodId = c.decodeFlexibleString(forKey: .vodId)
        self.vodName = c.decodeFlexibleString(forKey: .vodName)
        self.vodPic = c.decodeFlexibleString(forKey: .vodPic)
        self.vodRemarks = c.decodeFlexibleString(forKey: .vodRemarks)
        self.typeId = c.decodeFlexibleString(forKey: .typeId)
        self.typeName = c.decodeFlexibleString(forKey: .typeName)
        self.vodYear = c.decodeFlexibleString(forKey: .vodYear)
        self.vodArea = c.decodeFlexibleString(forKey: .vodArea)
        self.vodScore = c.decodeFlexibleString(forKey: .vodScore)
        self.vodActor = c.decodeFlexibleString(forKey: .vodActor)
        self.vodDirector = c.decodeFlexibleString(forKey: .vodDirector)
        self.vodContent = c.decodeFlexibleString(forKey: .vodContent)
        self.vodPlayFrom = c.decodeFlexibleString(forKey: .vodPlayFrom)
        self.vodPlayUrl = c.decodeFlexibleString(forKey: .vodPlayUrl)
    }
}

public struct CmsResponseDto: Decodable {
    public let code: Int
    public let msg: String
    public let page: String
    public let pagecount: Int
    public let total: Int
    public let categories: [CmsClass]
    public let list: [CmsVodDto]

    enum CodingKeys: String, CodingKey {
        case code
        case msg
        case page
        case pagecount
        case total
        case categories = "class"
        case list
    }

    public init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        self.code = c.decodeFlexibleInt(forKey: .code, default: 1)
        self.msg = c.decodeFlexibleString(forKey: .msg)
        self.page = c.decodeFlexibleString(forKey: .page, default: "1")
        self.pagecount = c.decodeFlexibleInt(forKey: .pagecount, default: 1)
        self.total = c.decodeFlexibleInt(forKey: .total, default: 0)
        self.categories = (try? c.decode([CmsClass].self, forKey: .categories)) ?? []
        self.list = (try? c.decode([CmsVodDto].self, forKey: .list)) ?? []
    }
}

public struct PlayEpisode: Equatable, Hashable, Identifiable, Sendable {
    public let title: String
    public let url: String
    public let isDirectStream: Bool

    public var id: String { "\(title)_\(url)" }

    public init(title: String, url: String, isDirectStream: Bool) {
        self.title = title
        self.url = url
        self.isDirectStream = isDirectStream
    }
}

public struct PlayRoute: Equatable, Hashable, Identifiable, Sendable {
    public let name: String
    public let episodes: [PlayEpisode]
    public let isDirectStream: Bool

    public var id: String { "\(name)_\(episodes.count)_\(isDirectStream)" }

    public init(name: String, episodes: [PlayEpisode], isDirectStream: Bool) {
        self.name = name
        self.episodes = episodes
        self.isDirectStream = isDirectStream
    }
}

public struct VodItem: Equatable, Hashable, Identifiable, Sendable {
    public let sourceId: String
    public let sourceName: String
    public let vodId: String
    public var vodName: String
    public var vodPic: String
    public var vodRemarks: String
    public var typeName: String
    public var vodYear: String
    public var vodArea: String
    public var vodScore: String
    public var vodActor: String
    public var vodDirector: String
    public var vodContent: String
    public var vodPlayFrom: String
    public var vodPlayUrl: String
    public var routes: [PlayRoute]
    public var latencyMs: Int64?

    public var id: String { "\(sourceId)_\(vodId)" }

    public init(
        sourceId: String,
        sourceName: String,
        vodId: String,
        vodName: String,
        vodPic: String,
        vodRemarks: String,
        typeName: String,
        vodYear: String,
        vodArea: String,
        vodScore: String = "",
        vodActor: String = "",
        vodDirector: String = "",
        vodContent: String = "",
        vodPlayFrom: String = "",
        vodPlayUrl: String = "",
        routes: [PlayRoute] = [],
        latencyMs: Int64? = nil
    ) {
        self.sourceId = sourceId
        self.sourceName = sourceName
        self.vodId = vodId
        self.vodName = vodName
        self.vodPic = vodPic
        self.vodRemarks = vodRemarks
        self.typeName = typeName
        self.vodYear = vodYear
        self.vodArea = vodArea
        self.vodScore = vodScore
        self.vodActor = vodActor
        self.vodDirector = vodDirector
        self.vodContent = vodContent
        self.vodPlayFrom = vodPlayFrom
        self.vodPlayUrl = vodPlayUrl
        self.routes = routes
        self.latencyMs = latencyMs
    }
}

public struct WatchHistoryEntry: Codable, Equatable, Hashable, Identifiable, Sendable {
    public let sourceId: String
    public let sourceName: String
    public let vodId: String
    public let vodName: String
    public let vodPic: String
    public var episodeIndex: Int
    public var episodeTitle: String
    public var routeIndex: Int
    public var positionMs: Int64
    public var durationMs: Int64
    public var updatedAt: Int64

    public var id: String { "\(sourceId)_\(vodId)" }

    public init(
        sourceId: String,
        sourceName: String,
        vodId: String,
        vodName: String,
        vodPic: String,
        episodeIndex: Int = 0,
        episodeTitle: String = "",
        routeIndex: Int = 0,
        positionMs: Int64 = 0,
        durationMs: Int64 = 0,
        updatedAt: Int64 = Int64(Date().timeIntervalSince1970 * 1000)
    ) {
        self.sourceId = sourceId
        self.sourceName = sourceName
        self.vodId = vodId
        self.vodName = vodName
        self.vodPic = vodPic
        self.episodeIndex = episodeIndex
        self.episodeTitle = episodeTitle
        self.routeIndex = routeIndex
        self.positionMs = positionMs
        self.durationMs = durationMs
        self.updatedAt = updatedAt
    }
}

public struct FavoriteEntry: Codable, Equatable, Hashable, Identifiable, Sendable {
    public let sourceId: String
    public let sourceName: String
    public let vodId: String
    public let vodName: String
    public let vodPic: String
    public var vodRemarks: String
    public var vodYear: String
    public var vodScore: String
    public var savedAt: Int64

    public var id: String { "\(sourceId)_\(vodId)" }

    public init(
        sourceId: String,
        sourceName: String,
        vodId: String,
        vodName: String,
        vodPic: String,
        vodRemarks: String = "",
        vodYear: String = "",
        vodScore: String = "",
        savedAt: Int64 = Int64(Date().timeIntervalSince1970 * 1000)
    ) {
        self.sourceId = sourceId
        self.sourceName = sourceName
        self.vodId = vodId
        self.vodName = vodName
        self.vodPic = vodPic
        self.vodRemarks = vodRemarks
        self.vodYear = vodYear
        self.vodScore = vodScore
        self.savedAt = savedAt
    }
}

public struct SearchProgress: Equatable, Sendable {
    public var completed: Int
    public var failed: Int
    public var total: Int

    public init(completed: Int = 0, failed: Int = 0, total: Int = 0) {
        self.completed = completed
        self.failed = failed
        self.total = total
    }
}

public struct DetailRouteTarget: Hashable, Sendable {
    public let sourceId: String
    public let vodId: String

    public init(sourceId: String, vodId: String) {
        self.sourceId = sourceId
        self.vodId = vodId
    }
}

public struct VideoQualityOption: Identifiable, Equatable, Hashable, Sendable {
    public let label: String
    public let rank: Int
    public let bandwidth: Int
    public let variantUrl: String

    public var id: String { "\(label)_\(variantUrl)" }
}

// MARK: - 容错解码与格式化工具

public extension KeyedDecodingContainer {
    /// 苹果 CMS V10 接口经常将 vod_id / type_id / page / vod_score 混用数字和字符串返回
    func decodeFlexibleString(forKey key: Key, default defaultValue: String = "") -> String {
        if let str = try? decode(String.self, forKey: key) {
            return str
        }
        if let intVal = try? decode(Int.self, forKey: key) {
            return String(intVal)
        }
        if let doubleVal = try? decode(Double.self, forKey: key) {
            if doubleVal.rounded() == doubleVal {
                return String(Int(doubleVal))
            }
            return String(doubleVal)
        }
        if let boolVal = try? decode(Bool.self, forKey: key) {
            return boolVal ? "true" : "false"
        }
        return defaultValue
    }

    func decodeFlexibleInt(forKey key: Key, default defaultValue: Int = 0) -> Int {
        if let intVal = try? decode(Int.self, forKey: key) {
            return intVal
        }
        if let str = try? decode(String.self, forKey: key),
           let parsed = Int(str.trimmingCharacters(in: .whitespacesAndNewlines)) {
            return parsed
        }
        if let doubleVal = try? decode(Double.self, forKey: key) {
            return Int(doubleVal)
        }
        return defaultValue
    }
}

public func normalizeScore(_ raw: String?) -> String {
    let trimmed = (raw ?? "").trimmingCharacters(in: .whitespacesAndNewlines)
    if trimmed.isEmpty { return "" }
    if let num = Double(trimmed), num <= 0.0 {
        return ""
    }
    return trimmed
}

public func formatTimeMs(_ ms: Int64, forceHours: Bool = false) -> String {
    let safeSec = max(0, ms) / 1000
    let h = safeSec / 3600
    let m = (safeSec % 3600) / 60
    let s = safeSec % 60
    if h > 0 || forceHours {
        return String(format: "%02d:%02d:%02d", h, m, s)
    }
    return String(format: "%02d:%02d", m, s)
}

public func resolutionLabel(width: Int, height: Int) -> String {
    guard width > 0, height > 0 else { return "" }
    switch (width, height) {
    case let (w, h) where w >= 3800 || h >= 2100: return "4K"
    case let (w, h) where w >= 2500 || h >= 1400: return "2K"
    case let (w, h) where w >= 1800 || h >= 1000: return "1080P"
    case let (w, h) where w >= 1200 || h >= 680: return "720P"
    case let (w, h) where w >= 900 || h >= 520: return "540P"
    case let (w, h) where w >= 700 || h >= 440: return "480P"
    case let (_, h) where h >= 340: return "360P"
    default: return "\(height)P"
    }
}
