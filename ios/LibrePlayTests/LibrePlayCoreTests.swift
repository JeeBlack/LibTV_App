import XCTest
@testable import LibrePlay

final class LibrePlayCoreTests: XCTestCase {

    func testFlexibleMacCmsJsonDecoding() throws {
        // 验证数字/字符串混用的真实苹果 CMS V10 JSON 解码容错
        let rawJson = """
        {
          "code": "1",
          "msg": "数据列表",
          "page": 1,
          "pagecount": "5",
          "total": "98",
          "class": [
            {"type_id": 1, "type_pid": 0, "type_name": "电影"},
            {"type_id": "6", "type_pid": 1, "type_name": "动作片"}
          ],
          "list": [
            {
              "vod_id": 12345,
              "vod_name": "测试影片",
              "vod_pic": "https://example.com/a.jpg",
              "vod_remarks": "HD",
              "type_id": 6,
              "type_name": "动作片",
              "vod_year": 2026,
              "vod_area": "中国大陆",
              "vod_score": 8.5,
              "vod_content": "<p>第一行<br/>第二行&nbsp;内容</p>",
              "vod_play_from": "web$$$m3u8",
              "vod_play_url": "第01集$https://example.com/1.html$$$第01集$https://cdn.example.com/1.m3u8#第02集$https://cdn.example.com/2.m3u8"
            }
          ]
        }
        """
        let data = try XCTUnwrap(rawJson.data(using: .utf8))
        let dto = try JSONDecoder().decode(CmsResponseDto.self, from: data)
        XCTAssertEqual(dto.code, 1)
        XCTAssertEqual(dto.page, "1")
        XCTAssertEqual(dto.pagecount, 5)
        XCTAssertEqual(dto.total, 98)
        XCTAssertEqual(dto.categories.count, 2)
        XCTAssertEqual(dto.list.first?.vodId, "12345")
        XCTAssertEqual(dto.list.first?.vodYear, "2026")
        XCTAssertEqual(dto.list.first?.vodScore, "8.5")

        let routes = CmsParser.parsePlayRoutes(
            vodPlayFrom: dto.list.first?.vodPlayFrom,
            vodPlayUrl: dto.list.first?.vodPlayUrl
        )
        XCTAssertEqual(routes.count, 2)
        // 直链线路优先排在第一位
        XCTAssertEqual(routes[0].name, "m3u8")
        XCTAssertTrue(routes[0].isDirectStream)
        XCTAssertEqual(routes[0].episodes.count, 2)
        XCTAssertEqual(routes[1].name, "web")
        XCTAssertFalse(routes[1].isDirectStream)

        XCTAssertEqual(CmsParser.stripHtml(dto.list.first?.vodContent), "第一行\n第二行 内容")
    }

    func testBatchDockerSourcesJsonImport() throws {
        let dockerJson = """
        [
          {"name":"无尽","url":"https://api.wujinapi.me/api.php/provide/vod/from/wjm3u8","isAdult":false},
          {"name":"电影天堂资源","url":"http://caiji.dyttzyapi.com/api.php/provide/vod/"},
          {"name":"无效源","url":"ftp://invalid.example.com"}
        ]
        """
        let result = CmsParser.parseBatchSourcesJson(dockerJson)
        let sources = try result.get()
        XCTAssertEqual(sources.count, 2)
        XCTAssertEqual(sources[0].name, "无尽")
        XCTAssertEqual(sources[1].apiUrl, "http://caiji.dyttzyapi.com/api.php/provide/vod")
    }

    func testM3u8AdFilterRemovesShortInterstitialAndExtractsQuality() throws {
        let mediaPlaylist = """
        #EXTM3U
        #EXT-X-VERSION:3
        #EXT-X-TARGETDURATION:10
        #EXTINF:10.0,
        https://cdn.main.com/movie/seg001.ts
        #EXTINF:10.0,
        https://cdn.main.com/movie/seg002.ts
        #EXTINF:180.0,
        https://cdn.main.com/movie/seg003.ts
        #EXT-X-DISCONTINUITY
        #EXTINF:8.0,
        https://ads.other.com/promo/ad001.ts
        #EXTINF:7.0,
        https://ads.other.com/promo/ad002.ts
        #EXT-X-DISCONTINUITY
        #EXTINF:10.0,
        https://cdn.main.com/movie/seg004.ts
        #EXT-X-ENDLIST
        """
        let filtered = M3u8AdFilter.filterM3u8Playlist(mediaPlaylist)
        XCTAssertTrue(filtered.contains("seg001.ts"))
        XCTAssertTrue(filtered.contains("seg004.ts"))
        XCTAssertFalse(filtered.contains("ads.other.com"))

        let masterPlaylist = """
        #EXTM3U
        #EXT-X-STREAM-INF:BANDWIDTH=1500000,RESOLUTION=1280x720
        720p/index.m3u8
        #EXT-X-STREAM-INF:BANDWIDTH=4500000,RESOLUTION=1920x1080
        1080p/index.m3u8
        #EXT-X-STREAM-INF:BANDWIDTH=900000,RESOLUTION=854x480
        480p/index.m3u8
        """
        let baseURL = try XCTUnwrap(URL(string: "https://cdn.example.com/vod/master.m3u8"))
        let qualities = M3u8AdFilter.extractQualityOptions(from: masterPlaylist, baseURL: baseURL)
        XCTAssertEqual(qualities.map { $0.label }, ["1080P", "720P", "480P"])
        XCTAssertEqual(qualities[0].variantUrl, "https://cdn.example.com/vod/1080p/index.m3u8")
    }

    func testRelevanceFilterAndAdaptiveLayoutIPhone17() {
        let repo = CmsRepository()
        let nbaVod = VodItem(
            sourceId: "s1",
            sourceName: "无尽",
            vodId: "1",
            vodName: "12月21日 NBA常规赛 雷霆VS老鹰",
            vodPic: "",
            vodRemarks: "HD",
            typeName: "体育",
            vodYear: "2026",
            vodArea: "美国"
        )
        let noiseVod = VodItem(
            sourceId: "s1",
            sourceName: "无尽",
            vodId: "2",
            vodName: "完全无关的伦理剧",
            vodPic: "",
            vodRemarks: "HD",
            typeName: "剧情",
            vodYear: "2026",
            vodArea: "韩国"
        )
        XCTAssertNotNil(repo.computeRelevanceRank(item: nbaVod, queryLower: "nba", tokens: ["nba"]))
        XCTAssertNil(repo.computeRelevanceRank(item: noiseVod, queryLower: "nba", tokens: ["nba"]))

        // iPhone 17 / 17 Pro 逻辑尺寸 402x874 pt
        let iphone17 = AdaptiveLayoutSpec(size: CGSize(width: 402, height: 874), isIPadDevice: false)
        XCTAssertEqual(iphone17.widthClass, .compact)
        XCTAssertTrue(iphone17.isModernLargePhone)
        XCTAssertEqual(iphone17.homeGridColumns, 3)
        XCTAssertEqual(iphone17.singlePaneEpisodeColumns, 5)
        XCTAssertFalse(iphone17.useDetailTwoPane)

        // iPad Pro 13" 横屏 1366x1024 pt
        let ipad13 = AdaptiveLayoutSpec(size: CGSize(width: 1366, height: 1024), isIPadDevice: true)
        XCTAssertEqual(ipad13.widthClass, .large)
        XCTAssertEqual(ipad13.homeGridColumns, 6)
        XCTAssertTrue(ipad13.useDetailTwoPane)
        XCTAssertTrue(ipad13.useHubTwoPane)
    }

    func testDiskMediaCacheStoreReadAndClear() {
        let cache = DiskMediaCache(maxBytes: 2 * 1024 * 1024, directoryName: "libreplay_test_cache_\(UUID().uuidString)")
        defer { cache.clearAll() }
        let sample = Data(repeating: 0xAB, count: 4096)
        cache.store(sample, forKey: "https://cdn.example.com/seg1.ts")
        XCTAssertTrue(cache.contains(key: "https://cdn.example.com/seg1.ts"))
        XCTAssertEqual(cache.read(forKey: "https://cdn.example.com/seg1.ts"), sample)
        XCTAssertGreaterThanOrEqual(cache.totalSizeBytes(), 4096)
    }
}
