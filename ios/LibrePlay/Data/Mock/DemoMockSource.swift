import Foundation

public enum DemoMockSource {
    public static let sourceId = "demo-mock-source"
    public static let sourceName = "Demo Mock Source"

    public static let defaultSource = VideoSource(
        id: sourceId,
        name: "Demo Mock Source（内置演示）",
        apiUrl: "mock://libreplay.local/api.php/provide/vod/",
        enabled: true,
        isMock: true,
        latencyMs: 24,
        status: "online"
    )

    public static let categories: [CmsClass] = [
        CmsClass(typeId: "", typeName: "最新"),
        CmsClass(typeId: "1", typeName: "电影"),
        CmsClass(typeId: "2", typeName: "剧集"),
        CmsClass(typeId: "3", typeName: "动漫"),
        CmsClass(typeId: "4", typeName: "综艺")
    ]

    public static let sampleImportJson = """
    [
      {"name": "非凡资源", "api": "https://api.ffzyapi.com/api.php/provide/vod"},
      {"name": "如意资源", "api": "https://cj.rycjapi.com/api.php/provide/vod"}
    ]
    """

    private static let appleHLS =
        "https://devstreaming-cdn.apple.com/videos/streaming/examples/img_bipbop_adv_example_fmp4/master.m3u8"
    private static let bigBuckBunny =
        "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/BigBuckBunny.mp4"
    private static let elephantsDream =
        "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/ElephantsDream.mp4"
    private static let sintel =
        "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/Sintel.mp4"
    private static let tearsOfSteel =
        "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/TearsOfSteel.mp4"

    private static let imgTears =
        "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/images/TearsOfSteel.jpg"
    private static let imgSintel =
        "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/images/Sintel.jpg"
    private static let imgBunny =
        "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/images/BigBuckBunny.jpg"
    private static let imgElephants =
        "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/images/ElephantsDream.jpg"
    private static let imgBlazes =
        "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/images/ForBiggerBlazes.jpg"
    private static let imgEscapes =
        "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/images/ForBiggerEscapes.jpg"
    private static let imgFun =
        "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/images/ForBiggerFun.jpg"
    private static let imgJoyrides =
        "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/images/ForBiggerJoyrides.jpg"

    private static func rawVod(
        id: String,
        name: String,
        pic: String,
        remarks: String,
        typeName: String,
        year: String,
        area: String,
        score: String,
        director: String,
        actor: String,
        content: String,
        playFrom: String,
        playUrl: String
    ) -> VodItem {
        VodItem(
            sourceId: sourceId,
            sourceName: sourceName,
            vodId: id,
            vodName: name,
            vodPic: pic,
            vodRemarks: remarks,
            typeName: typeName,
            vodYear: year,
            vodArea: area,
            vodScore: score,
            vodActor: actor,
            vodDirector: director,
            vodContent: CmsParser.stripHtml(content),
            vodPlayFrom: playFrom,
            vodPlayUrl: playUrl,
            routes: CmsParser.parsePlayRoutes(vodPlayFrom: playFrom, vodPlayUrl: playUrl),
            latencyMs: 24
        )
    }

    private static let allItems: [VodItem] = {
        let joyRoute1 = (1...12).map { ep -> String in
            let num = String(format: "%02d", ep)
            return "第\(num)集$\(ep % 2 == 1 ? appleHLS : bigBuckBunny)"
        }.joined(separator: "#")
        let joyRoute2 = (1...12).map { ep -> String in
            "第\(String(format: "%02d", ep))集$\(sintel)"
        }.joined(separator: "#")

        let blossomsR1 = (1...10).map { "第\(String(format: "%02d", $0))集$\(appleHLS)" }.joined(separator: "#")
        let blossomsR2 = (1...10).map { "第\(String(format: "%02d", $0))集$\(tearsOfSteel)" }.joined(separator: "#")

        let threeBodyR1 = (1...8).map { "第\(String(format: "%02d", $0))集$\(appleHLS)" }.joined(separator: "#")
        let threeBodyR2 = (1...8).map { "第\(String(format: "%02d", $0))集$\(elephantsDream)" }.joined(separator: "#")

        let arcaneR1 = (1...9).map { "第\(String(format: "%02d", $0))集$\(appleHLS)" }.joined(separator: "#")
        let arcaneR2 = (1...9).map { "第\(String(format: "%02d", $0))集$\(sintel)" }.joined(separator: "#")

        return [
            rawVod(
                id: "mock-dune-2",
                name: "沙丘 2",
                pic: imgTears,
                remarks: "4K HDR",
                typeName: "电影",
                year: "2024",
                area: "美国",
                score: "8.9",
                director: "丹尼斯·维伦纽瓦",
                actor: "提莫西·查拉梅, 赞达亚",
                content: "<p>保罗·厄崔迪与契妮以及弗雷曼人联手，踏上复仇之路，对抗毁灭他家族的阴谋者。</p>",
                playFrom: "Apple HLS$$$MP4 直链$$$网页备用",
                playUrl: "正片 4K$\(appleHLS)#花絮$\(tearsOfSteel)$$$正片 1080P$\(bigBuckBunny)$$$网页播放$https://example.com/dune2.html"
            ),
            rawVod(
                id: "mock-joy-2",
                name: "庆余年 第二季",
                pic: imgSintel,
                remarks: "更新至14集",
                typeName: "剧集",
                year: "2024",
                area: "中国大陆",
                score: "9.1",
                director: "孙皓",
                actor: "张若昀, 李沁, 陈道明",
                content: "<p>范闲率领使团回归京都，面对二皇子与长公主的连环设局，在朝堂与江湖间破局前行。</p>",
                playFrom: "非凡 m3u8$$$量子 MP4$$$网页解析",
                playUrl: "\(joyRoute1)$$$\(joyRoute2)$$$第01集$https://example.com/watch/1.html"
            ),
            rawVod(
                id: "mock-blossoms",
                name: "繁花",
                pic: imgEscapes,
                remarks: "4K HDR",
                typeName: "剧集",
                year: "2023",
                area: "中国大陆",
                score: "8.7",
                director: "王家卫",
                actor: "胡歌, 马伊琍, 唐嫣, 辛芷蕾",
                content: "<p>九十年代初的上海黄河路，阿宝在爷叔的指点下崛起为宝总，在霓虹灯影与资本博弈中书写命运。</p>",
                playFrom: "Apple HLS$$$MP4 高清",
                playUrl: "\(blossomsR1)$$$\(blossomsR2)"
            ),
            rawVod(
                id: "mock-three-body",
                name: "三体",
                pic: imgElephants,
                remarks: "HD",
                typeName: "剧集",
                year: "2023",
                area: "中国大陆",
                score: "8.7",
                director: "杨磊",
                actor: "张鲁一, 于和伟, 陈瑾",
                content: "<p>地球基础科学出现异常扰动，纳米材料学家汪淼与刑警史强联手揭开三体文明的尘封往事。</p>",
                playFrom: "HLS 直链$$$MP4 备用",
                playUrl: "\(threeBodyR1)$$$\(threeBodyR2)"
            ),
            rawVod(
                id: "mock-oppenheimer",
                name: "奥本海默",
                pic: imgBlazes,
                remarks: "4K",
                typeName: "电影",
                year: "2023",
                area: "美国",
                score: "8.8",
                director: "克里斯托弗·诺兰",
                actor: "基里安·墨菲, 艾米莉·布朗特",
                content: "<p>聚焦罗伯特·奥本海默在二战期间领导曼哈顿计划与战后道德拷问。</p>",
                playFrom: "MP4 直链$$$Apple HLS",
                playUrl: "\(tearsOfSteel)$$$正片$\(appleHLS)"
            ),
            rawVod(
                id: "mock-arcane-2",
                name: "双城之战 第二季",
                pic: imgJoyrides,
                remarks: "更新至09集",
                typeName: "动漫",
                year: "2024",
                area: "美国",
                score: "9.2",
                director: "帕斯卡·查鲁",
                actor: "海莉·斯坦菲尔德, 艾拉·珀内尔",
                content: "<p>双城之间的冲突彻底失控，蔚与凯特琳站在秩序一边，底城迎来终极对决。</p>",
                playFrom: "Apple HLS$$$MP4 高清",
                playUrl: "\(arcaneR1)$$$\(arcaneR2)"
            ),
            rawVod(
                id: "mock-suzume",
                name: "铃芽之旅",
                pic: imgBunny,
                remarks: "HD",
                typeName: "动漫",
                year: "2022",
                area: "日本",
                score: "7.9",
                director: "新海诚",
                actor: "原菜乃华, 松村北斗",
                content: "<p>少女铃芽偶遇青年草太，意外打开引发灾祸的废墟之门，展开关门与治愈之旅。</p>",
                playFrom: "MP4 专线$$$Apple HLS",
                playUrl: "正片$\(sintel)$$$正片$\(appleHLS)"
            ),
            rawVod(
                id: "mock-wandering-2",
                name: "流浪地球 2",
                pic: imgFun,
                remarks: "HD",
                typeName: "电影",
                year: "2023",
                area: "中国大陆",
                score: "8.3",
                director: "郭帆",
                actor: "吴京, 刘德华, 李雪健",
                content: "<p>太阳即将毁灭，人类建造行星发动机，守护共同未来。</p>",
                playFrom: "MP4 直链$$$Apple HLS",
                playUrl: "正片$\(bigBuckBunny)$$$正片$\(appleHLS)"
            )
        ]
    }()

    public static func getList(typeId: String?, page: Int) -> [VodItem] {
        let matchedTypeName = categories.first { $0.typeId == typeId }?.typeName
        let filtered: [VodItem]
        if let typeId, !typeId.isEmpty, let matchedTypeName {
            filtered = allItems.filter { $0.typeName == matchedTypeName }
        } else {
            filtered = allItems
        }
        if page <= 1 { return filtered }
        if page == 2 {
            return Array(filtered.prefix(6)).map { item in
                VodItem(
                    sourceId: item.sourceId,
                    sourceName: item.sourceName,
                    vodId: "\(item.vodId)_p2",
                    vodName: "\(item.vodName)（典藏版）",
                    vodPic: item.vodPic,
                    vodRemarks: item.vodRemarks,
                    typeName: item.typeName,
                    vodYear: item.vodYear,
                    vodArea: item.vodArea,
                    vodScore: item.vodScore,
                    vodActor: item.vodActor,
                    vodDirector: item.vodDirector,
                    vodContent: item.vodContent,
                    vodPlayFrom: item.vodPlayFrom,
                    vodPlayUrl: item.vodPlayUrl,
                    routes: item.routes,
                    latencyMs: item.latencyMs
                )
            }
        }
        return []
    }

    public static func search(_ keyword: String) -> [VodItem] {
        let q = keyword.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
        guard !q.isEmpty else { return [] }
        return allItems.filter {
            $0.vodName.lowercased().contains(q)
                || $0.typeName.lowercased().contains(q)
                || $0.vodActor.lowercased().contains(q)
        }
    }

    public static func getDetail(vodId: String) -> VodItem? {
        let baseId = vodId.components(separatedBy: "_p").first ?? vodId
        guard let found = allItems.first(where: { $0.vodId == baseId }) else { return nil }
        return VodItem(
            sourceId: found.sourceId,
            sourceName: found.sourceName,
            vodId: vodId,
            vodName: found.vodName,
            vodPic: found.vodPic,
            vodRemarks: found.vodRemarks,
            typeName: found.typeName,
            vodYear: found.vodYear,
            vodArea: found.vodArea,
            vodScore: found.vodScore,
            vodActor: found.vodActor,
            vodDirector: found.vodDirector,
            vodContent: found.vodContent,
            vodPlayFrom: found.vodPlayFrom,
            vodPlayUrl: found.vodPlayUrl,
            routes: found.routes,
            latencyMs: found.latencyMs
        )
    }
}
