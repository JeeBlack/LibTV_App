package com.libreplay.app.data.mock

import com.libreplay.app.data.model.CmsClass
import com.libreplay.app.data.model.VideoSource
import com.libreplay.app.data.model.VodItem
import com.libreplay.app.data.parser.CmsParser

object DemoMockSource {
    const val SOURCE_ID = "demo-mock-source"
    const val SOURCE_NAME = "Demo Mock Source"

    val defaultSource = VideoSource(
        id = SOURCE_ID,
        name = "Demo Mock Source（内置演示）",
        apiUrl = "mock://libreplay.local/api.php/provide/vod/",
        enabled = true,
        isMock = true,
        latencyMs = 24L,
        status = "online"
    )

    val categories = listOf(
        CmsClass(typeId = "", typeName = "最新"),
        CmsClass(typeId = "1", typeName = "电影"),
        CmsClass(typeId = "2", typeName = "剧集"),
        CmsClass(typeId = "3", typeName = "动漫"),
        CmsClass(typeId = "4", typeName = "综艺")
    )

    private const val APPLE_HLS =
        "https://devstreaming-cdn.apple.com/videos/streaming/examples/img_bipbop_adv_example_fmp4/master.m3u8"
    private const val BIG_BUCK_BUNNY =
        "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/BigBuckBunny.mp4"
    private const val ELEPHANTS_DREAM =
        "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/ElephantsDream.mp4"
    private const val SINTEL =
        "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/Sintel.mp4"
    private const val TEARS_OF_STEEL =
        "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/TearsOfSteel.mp4"

    private fun rawVod(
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
    ): VodItem = VodItem(
        sourceId = SOURCE_ID,
        sourceName = SOURCE_NAME,
        vodId = id,
        vodName = name,
        vodPic = pic,
        vodRemarks = remarks,
        typeName = typeName,
        vodYear = year,
        vodArea = area,
        vodScore = score,
        vodDirector = director,
        vodActor = actor,
        vodContent = CmsParser.stripHtml(content),
        vodPlayFrom = playFrom,
        vodPlayUrl = playUrl,
        routes = CmsParser.parsePlayRoutes(playFrom, playUrl),
        latencyMs = 24L
    )

    private val allItems: List<VodItem> by lazy {
        listOf(
            rawVod(
                id = "mock-dune-2",
                name = "沙丘 2",
                pic = "https://lh3.googleusercontent.com/aida/ALJJyrAyTZvgXPrQ94VfxnxlPZBLrJocfJtdVXp5XMylxDHi1TJc9W7vDK1M7z-YpN4ZT4uug4unLBDKHs6u8ZoIAMQoeIgKVrKpf8Kp45vdyIgUzPO5hYAghVZ846lcjRUZXBahmIifeLz1UFe-6cJflfjufA465Y3Vnni81LIHBxbBdKAjbNT3bNGzmSJbKbo1G3acD5O7--V93bJq7VzIrqc-MiGB-27WmAWxdnM8sqf039Uchg",
                remarks = "4K HDR",
                typeName = "电影",
                year = "2024",
                area = "美国",
                score = "8.9",
                director = "丹尼斯·维伦纽瓦",
                actor = "提莫西·查拉梅, 赞达亚",
                content = "<p>保罗·厄崔迪与契妮以及弗雷曼人联手，踏上复仇之路，对抗毁灭他家族的阴谋者。</p>",
                playFrom = "Apple HLS$$$MP4 直链$$$网页备用",
                playUrl = "正片 4K\$$APPLE_HLS#花絮\$$TEARS_OF_STEEL\$\$\$正片 1080P\$$BIG_BUCK_BUNNY\$\$\$网页播放\$https://example.com/dune2.html"
            ),
            rawVod(
                id = "mock-joy-2",
                name = "庆余年 第二季",
                pic = "https://lh3.googleusercontent.com/aida/ALJJyrAHCokfYT1Bh_yP5S6dE-LJXy5szPV69L1Of1e7BtWrLspn3uT4QVGsCl-roRT9oaQHRuuTmFm_Lbvp5KwzUgQCeZBCmWsn-BNYGnSAsbsLC3LL4LPWlL4wuOfbnWDH-tkvI3ae4uUQumJSn9YKG60XtWeAWm9QAH-OMtp2HwXAEo-O72m2iTTay3G77l6Epw_p8kRILnfdsnniUi4h1cgdiqzGeF80VXlSY2Sr3t5UNXR9v8yFY1Eel-rXB1o",
                remarks = "更新至14集",
                typeName = "剧集",
                year = "2024",
                area = "中国大陆",
                score = "9.1",
                director = "孙皓",
                actor = "张若昀, 李沁, 陈道明",
                content = "<p>范闲率领使团回归京都，面对二皇子与长公主的连环设局，在朝堂与江湖间破局前行。</p>",
                playFrom = "非凡 m3u8$$$量子 MP4$$$网页解析",
                playUrl = (1..12).joinToString("#") { ep ->
                    val num = ep.toString().padStart(2, '0')
                    "第${num}集\$${if (ep % 2 == 1) APPLE_HLS else BIG_BUCK_BUNNY}"
                } + "\$\$\$" + (1..12).joinToString("#") { ep ->
                    val num = ep.toString().padStart(2, '0')
                    "第${num}集\$$SINTEL"
                } + "\$\$\$第01集\$https://example.com/watch/1.html"
            ),
            rawVod(
                id = "mock-blossoms",
                name = "繁花",
                pic = "https://lh3.googleusercontent.com/aida/ALJJyrBGbKFA5rROU_6oDQ4XxqIHqV3QAaP-Klm91UsfaAgzzDCCbhY8n4gNUI5jXQWD05egpDTd8z0PPUvcxPp5scsZG6O3ErLZSR7JGvWHYdqb6zzt4nQaQYQGu20_q2WDLO_qZ-L8sPgr1mw7pIL0TzFNk1s4zMTf9idOkrSWQXQqbh014dxg6UoitaZk232N2ygrQH4RwBC7YOZUdm759rp5GUP_DMopSwoCVADHU6p-h0MNjxguv9-9hBs",
                remarks = "4K HDR",
                typeName = "剧集",
                year = "2023",
                area = "中国大陆",
                score = "8.7",
                director = "王家卫",
                actor = "胡歌, 马伊琍, 唐嫣, 辛芷蕾",
                content = "<p>九十年代初的上海黄河路，阿宝在爷叔的指点下崛起为宝总，在霓虹灯影与资本博弈中书写命运。</p>",
                playFrom = "Apple HLS$$$MP4 高清",
                playUrl = (1..10).joinToString("#") { "第${it.toString().padStart(2, '0')}集\$$APPLE_HLS" } +
                    "\$\$\$" + (1..10).joinToString("#") { "第${it.toString().padStart(2, '0')}集\$$TEARS_OF_STEEL" }
            ),
            rawVod(
                id = "mock-three-body",
                name = "三体",
                pic = "https://lh3.googleusercontent.com/aida/ALJJyrDUtFQUzs8Ubv5bhf9bnTRfGlw_AI1OUACFjCvyYsQRXS45Uf6NKIEaVoRGgtt-BF2rmNKDSep1eTEDVoTxvCNepHzEgiUPd0xN3pW4gN3Entam5OzpqPxjUWrkBKTMc2-MxIOK5oy2Ly5ymxkAfi2vM3keseNIPTuhlNIq6AIDhU47NbZyDniXdjJHYWBE1_BidKd7_AwPMq4yfkInODYeEsiFegxN6P3J8W_rT8nE_g-qTKXJtjJ3Vejtvg",
                remarks = "HD",
                typeName = "剧集",
                year = "2023",
                area = "中国大陆",
                score = "8.7",
                director = "杨磊",
                actor = "张鲁一, 于和伟, 陈瑾",
                content = "<p>地球基础科学出现异常扰动，纳米材料学家汪淼与刑警史强联手揭开三体文明的尘封往事。</p>",
                playFrom = "HLS 直链$$$MP4 备用",
                playUrl = (1..8).joinToString("#") { "第${it.toString().padStart(2, '0')}集\$$APPLE_HLS" } +
                    "\$\$\$" + (1..8).joinToString("#") { "第${it.toString().padStart(2, '0')}集\$$ELEPHANTS_DREAM" }
            ),
            rawVod(
                id = "mock-oppenheimer",
                name = "奥本海默",
                pic = "https://lh3.googleusercontent.com/aida/ALJJyrAXupKEvruWwSKiP6b8O0hU1sV6sXZro4PtU_UJwwXg_vacDJNK03hmPALRipo4cT-Q85ImQVuHWzPXkz-C0wKiAc3CCLS602stazu_bQhCzTL47OUl01Uc2A90WqWtGSTJ-nIOozvgpwJyGjUOPAk-9eoT7i_67zPE-6L00_RbH-O12YVd5bLwSAu0de6XFRAYXG8sQt7o9VwyzGaurhLF5TBB7_5XIBD-KwM0Yn0bYD4YDc_L4noMtppTxHU",
                remarks = "4K",
                typeName = "电影",
                year = "2023",
                area = "美国",
                score = "8.8",
                director = "克里斯托弗·诺兰",
                actor = "基里安·墨菲, 艾米莉·布朗特",
                content = "<p>聚焦罗伯特·奥本海默在二战期间领导曼哈顿计划与战后道德拷问。</p>",
                playFrom = "MP4 直链$$$Apple HLS",
                playUrl = "$TEARS_OF_STEEL\$\$\$正片\$$APPLE_HLS"
            ),
            rawVod(
                id = "mock-arcane-2",
                name = "双城之战 第二季",
                pic = "https://lh3.googleusercontent.com/aida/ALJJyrCIr_on3HjWBEXSeZjSaQyf7C01dgiGGFwb5EjxFBXIAoQSJhZMYnT6G1SDp5FpGNgipqNFZ1IVr6RU61NFZ5AHTpIXLwZfxynzOblbKw-DuuvIUlA2EyOMB8R_SOOf90vH_liAqMAESi_-Z7sE0wFTBwTix8ofSI7MHhPuro-9aOHFSzj8vxi00qegD_j4NPiIxhpTKPbbDl7Hv4LXH-YaJnr8Vna6BjG7b0m4BCPIlHnNJfBGIJZP",
                remarks = "更新至09集",
                typeName = "动漫",
                year = "2024",
                area = "美国",
                score = "9.2",
                director = "帕斯卡·查鲁",
                actor = "海莉·斯坦菲尔德, 艾拉·珀内尔",
                content = "<p>双城之间的冲突彻底失控，蔚与凯特琳站在秩序一边，底城迎来终极对决。</p>",
                playFrom = "Apple HLS$$$MP4 高清",
                playUrl = (1..9).joinToString("#") { "第${it.toString().padStart(2, '0')}集\$$APPLE_HLS" } +
                    "\$\$\$" + (1..9).joinToString("#") { "第${it.toString().padStart(2, '0')}集\$$SINTEL" }
            ),
            rawVod(
                id = "mock-suzume",
                name = "铃芽之旅",
                pic = "https://lh3.googleusercontent.com/aida/ALJJyrDJYHnoo9iIbFtd42JNMj_7MKksnJ3AOoBKq8tG2YBy_gQQ6X9j87JJTM_H90XxBrAufHR-XHwRtY3Up8EQLqjZ8UYwu2WV0QXul2hYUNuBUFVWLDIHmqqKT0q9IUf1ENPZA6C6I_GEqzsk3_N39WX5_okZzkcF2J8f3Dxv1WnVRGr1kw3lTYJKUnMYf-3jiFBqTPAXyIkRY6gjJUE8dk_HRQ60qa7gY-4U3eOUntqejmp48OKwd50",
                remarks = "HD",
                typeName = "动漫",
                year = "2022",
                area = "日本",
                score = "7.9",
                director = "新海诚",
                actor = "原菜乃华, 松村北斗",
                content = "<p>少女铃芽偶遇青年草太，意外打开引发灾祸的废墟之门，展开关门与治愈之旅。</p>",
                playFrom = "MP4 专线$$$Apple HLS",
                playUrl = "正片\$$SINTEL\$\$\$正片\$$APPLE_HLS"
            ),
            rawVod(
                id = "mock-wandering-2",
                name = "流浪地球 2",
                pic = "https://lh3.googleusercontent.com/aida/ALJJyrC1pmb1eeOIIb3yXMlVcpTYhYLTUJ69i2OFHfw0aIWs6F-TLMq7K21Blv5KBEXTr798Z8yA1mzFNlik0RNtlNfiKlhVf4qlL9hbbZQiHqZsARd7m4DU-ujy5KGYHE2tPktIi-xXXCbrluGqb_5pUsaGraF-eWCHcJBdVB0wL2Pf42LfljTZvKwEeaVUXU_3z7zHPvva9uHm41HO6nyc-qmwuaoi0EM8Y45wK_kqPkvDaaa0ZSgVUxADu1523ypZqLCr",
                remarks = "HD",
                typeName = "电影",
                year = "2023",
                area = "中国大陆",
                score = "8.3",
                director = "郭帆",
                actor = "吴京, 刘德华, 李雪健",
                content = "<p>太阳即将毁灭，人类建造行星发动机，守护共同未来。</p>",
                playFrom = "MP4 直链$$$Apple HLS",
                playUrl = "正片\$$BIG_BUCK_BUNNY\$\$\$正片\$$APPLE_HLS"
            )
        )
    }

    fun getList(typeId: String?, page: Int): List<VodItem> {
        val typeName = categories.find { it.typeId == typeId }?.typeName
        val filtered = if (typeId.isNullOrBlank() || typeName == null) {
            allItems
        } else {
            allItems.filter { it.typeName == typeName }
        }
        return if (page <= 1) filtered else if (page == 2) filtered.take(6).map {
            it.copy(vodId = "${it.vodId}_p2", vodName = "${it.vodName}（典藏版）")
        } else emptyList()
    }

    fun search(keyword: String): List<VodItem> {
        val q = keyword.trim().lowercase()
        if (q.isEmpty()) return emptyList()
        return allItems.filter {
            it.vodName.lowercase().contains(q) ||
                it.typeName.lowercase().contains(q) ||
                it.vodActor.lowercase().contains(q)
        }
    }

    fun getDetail(vodId: String): VodItem? {
        val baseId = vodId.substringBefore("_p")
        return allItems.find { it.vodId == baseId }?.copy(vodId = vodId)
    }
}
