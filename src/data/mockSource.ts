import { CmsCategory, FavoriteRecord, PlayerSettings, VideoSource, VodSummary, WatchHistoryRecord } from '../types';
import { parsePlayRoutes } from '../lib/cmsParser';

export const DEMO_MOCK_SOURCE_ID = 'demo-mock-source';

// 公开合法的测试流媒体地址
export const TEST_STREAMS = {
  appleHls: 'https://devstreaming-cdn.apple.com/videos/streaming/examples/img_bipbop_adv_example_fmp4/master.m3u8',
  bigBuckBunnyMp4: 'https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/BigBuckBunny.mp4',
  elephantsDreamMp4: 'https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/ElephantsDream.mp4',
  sintelMp4: 'https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/Sintel.mp4',
  tearsOfSteelMp4: 'https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/TearsOfSteel.mp4',
  forBiggerBlazesMp4: 'https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/ForBiggerBlazes.mp4',
};

// Stitch 设计稿原始高清海报与剧照
export const STITCH_IMAGES = {
  heroDune:
    'https://lh3.googleusercontent.com/aida/ALJJyrAyTZvgXPrQ94VfxnxlPZBLrJocfJtdVXp5XMylxDHi1TJc9W7vDK1M7z-YpN4ZT4uug4unLBDKHs6u8ZoIAMQoeIgKVrKpf8Kp45vdyIgUzPO5hYAghVZ846lcjRUZXBahmIifeLz1UFe-6cJflfjufA465Y3Vnni81LIHBxbBdKAjbNT3bNGzmSJbKbo1G3acD5O7--V93bJq7VzIrqc-MiGB-27WmAWxdnM8sqf039Uchg',
  posterJoyOfLife:
    'https://lh3.googleusercontent.com/aida/ALJJyrAHCokfYT1Bh_yP5S6dE-LJXy5szPV69L1Of1e7BtWrLspn3uT4QVGsCl-roRT9oaQHRuuTmFm_Lbvp5KwzUgQCeZBCmWsn-BNYGnSAsbsLC3LL4LPWlL4wuOfbnWDH-tkvI3ae4uUQumJSn9YKG60XtWeAWm9QAH-OMtp2HwXAEo-O72m2iTTay3G77l6Epw_p8kRILnfdsnniUi4h1cgdiqzGeF80VXlSY2Sr3t5UNXR9v8yFY1Eel-rXB1o',
  posterBlossoms:
    'https://lh3.googleusercontent.com/aida/ALJJyrBGbKFA5rROU_6oDQ4XxqIHqV3QAaP-Klm91UsfaAgzzDCCbhY8n4gNUI5jXQWD05egpDTd8z0PPUvcxPp5scsZG6O3ErLZSR7JGvWHYdqb6zzt4nQaQYQGu20_q2WDLO_qZ-L8sPgr1mw7pIL0TzFNk1s4zMTf9idOkrSWQXQqbh014dxg6UoitaZk232N2ygrQH4RwBC7YOZUdm759rp5GUP_DMopSwoCVADHU6p-h0MNjxguv9-9hBs',
  posterThreeBody:
    'https://lh3.googleusercontent.com/aida/ALJJyrDUtFQUzs8Ubv5bhf9bnTRfGlw_AI1OUACFjCvyYsQRXS45Uf6NKIEaVoRGgtt-BF2rmNKDSep1eTEDVoTxvCNepHzEgiUPd0xN3pW4gN3Entam5OzpqPxjUWrkBKTMc2-MxIOK5oy2Ly5ymxkAfi2vM3keseNIPTuhlNIq6AIDhU47NbZyDniXdjJHYWBE1_BidKd7_AwPMq4yfkInODYeEsiFegxN6P3J8W_rT8nE_g-qTKXJtjJ3Vejtvg',
  posterOppenheimer:
    'https://lh3.googleusercontent.com/aida/ALJJyrAXupKEvruWwSKiP6b8O0hU1sV6sXZro4PtU_UJwwXg_vacDJNK03hmPALRipo4cT-Q85ImQVuHWzPXkz-C0wKiAc3CCLS602stazu_bQhCzTL47OUl01Uc2A90WqWtGSTJ-nIOozvgpwJyGjUOPAk-9eoT7i_67zPE-6L00_RbH-O12YVd5bLwSAu0de6XFRAYXG8sQt7o9VwyzGaurhLF5TBB7_5XIBD-KwM0Yn0bYD4YDc_L4noMtppTxHU',
  posterSuzume:
    'https://lh3.googleusercontent.com/aida/ALJJyrDJYHnoo9iIbFtd42JNMj_7MKksnJ3AOoBKq8tG2YBy_gQQ6X9j87JJTM_H90XxBrAufHR-XHwRtY3Up8EQLqjZ8UYwu2WV0QXul2hYUNuBUFVWLDIHmqqKT0q9IUf1ENPZA6C6I_GEqzsk3_N39WX5_okZzkcF2J8f3Dxv1WnVRGr1kw3lTYJKUnMYf-3jiFBqTPAXyIkRY6gjJUE8dk_HRQ60qa7gY-4U3eOUntqejmp48OKwd50',
  posterArcane:
    'https://lh3.googleusercontent.com/aida/ALJJyrCIr_on3HjWBEXSeZjSaQyf7C01dgiGGFwb5EjxFBXIAoQSJhZMYnT6G1SDp5FpGNgipqNFZ1IVr6RU61NFZ5AHTpIXLwZfxynzOblbKw-DuuvIUlA2EyOMB8R_SOOf90vH_liAqMAESi_-Z7sE0wFTBwTix8ofSI7MHhPuro-9aOHFSzj8vxi00qegD_j4NPiIxhpTKPbbDl7Hv4LXH-YaJnr8Vna6BjG7b0m4BCPIlHnNJfBGIJZP',
  posterWanderingEarth:
    'https://lh3.googleusercontent.com/aida/ALJJyrC1pmb1eeOIIb3yXMlVcpTYhYLTUJ69i2OFHfw0aIWs6F-TLMq7K21Blv5KBEXTr798Z8yA1mzFNlik0RNtlNfiKlhVf4qlL9hbbZQiHqZsARd7m4DU-ujy5KGYHE2tPktIi-xXXCbrluGqb_5pUsaGraF-eWCHcJBdVB0wL2Pf42LfljTZvKwEeaVUXU_3z7zHPvva9uHm41HO6nyc-qmwuaoi0EM8Y45wK_kqPkvDaaa0ZSgVUxADu1523ypZqLCr',
  posterLongestDay:
    'https://lh3.googleusercontent.com/aida/ALJJyrBk-kSLaXUiQ8wEYBraQxpLTY5tKGNgWGrW-vzdRrQJEBNjEY-nzdh3qZRjUloCwxZZwCKRB4H8YLqcTWHdFAAYUhrjUn9G3LvJLTpLlEVAiXI0WIzHSl1D0oVk1TF7TeQlEQ7CQaZ8IHdW5nOg_aNk-d6XwD6mJlgt6cg0VvIiM2B71T9ToOyqT_oRgMfYFpEUzHLINzUmcH2YMUgmNNvNVGvL3r9ycaTdjuLkBeN0JBPap5VSDiO9l3OHeQ',
  stillPlayerJoy:
    'https://lh3.googleusercontent.com/aida/ALJJyrC2lar8rR6mEwMTv7MusVwjUhinaos-qq97lQc7GTA6ItguuL03BIKeqgFpDrrMP_QBR7FdVbKJ7w60gAEV1Vhl5aFpZ4h9nhNbjAgufsIYc6WikY6J-vemFYM_bluywmHfz8IrpMQUvP_ahbtrmrlJ7NTGpC8woC0ZoDVZ-nDi8_Y6jruEehYPJl4WkcX56HpIL96zeKGs0cydKEhGgBukELDf2osdq666iMpoYvsnTw-V3AVbFT8E6w2K',
  stillInterstellar:
    'https://lh3.googleusercontent.com/aida/ALJJyrAdMXsyU6ZgrGGoj16dX75P2DA2gkccsSh6gbnft9OmBU7qRUceg22QNhVG0POili78ceHeK3ZVEt3V6Tzas1I_wwOxsjoBEkw-foZWV-Q7dsVronJWJxJ0dvv-VPzd5aEdo_Ye74GwpBd4ApBMUDTSwgcW4qHsnnunf7R6ivXZiZkYgizUCMI2T72PcA3elLEk1rg6kJc4ijcF1ldIC1vDpACQB11aOHW9zyYY2Pimk1YpQNg7OaemZ16AkaE',
  stillBlossomsWatch:
    'https://lh3.googleusercontent.com/aida/ALJJyrCi0raNxoHyIAsaNKY0XyCmXdxkg5JUk4GBkkA6GW1_1MinrOZnW98Vfq_SDjC-nrHfmLXIuH0I9og08bbh3yo2opZAFx94gp0MkbqgMCLDNhZjFDnQSN0YdnFRtofl8-IKHQe9iMusnWNxewU_gq5dQjtKW_PrN37ofTGwjUbxhZSWvd24xB9nlg8uPxYi9Wn5XLgbSxj6tgWizHD5ahTxV87hW1-q6Nm1TGwCvJN5QO4Tg0ns-nJlhgIWkEEE',
  stillArcaneWatch:
    'https://lh3.googleusercontent.com/aida/ALJJyrA6TuHG_fNmJBzzBGtEDVvGwOkGQbtwcO-50_QSrKpb_BZCw7cce5CEbG28hI7Dn-j_Q_6Mnnzj_HPH0ieTCdv0u4HXPuN37u_kOQAK3RoF3RA0GmhCxmWcbjnBaMEBg6fOG63zKAJO3jJkF9Loz-15ICU1eAxG6QuY04-niGH-1dTEjX9tPlD3mMLIb6SXWjttocklY2qnMAkRQj87zxl8ENLazvFf5bA2chi9yPwIUvbYviOmKvxFFavYF20',
} as const;

export const MOCK_CATEGORIES: CmsCategory[] = [
  { type_id: '', type_name: '最新' },
  { type_id: '1', type_name: '电影' },
  { type_id: '2', type_name: '剧集' },
  { type_id: '3', type_name: '动漫' },
  { type_id: '4', type_name: '综艺' },
];

export const INITIAL_SOURCES: VideoSource[] = [
  {
    id: DEMO_MOCK_SOURCE_ID,
    name: 'Demo Mock Source（内置演示）',
    apiUrl: 'mock://libreplay.local/api.php/provide/vod',
    enabled: true,
    isMock: true,
    latencyMs: 28,
    status: 'online',
    lastChecked: '刚刚',
  },
  {
    id: 'hongniu',
    name: '红牛资源（主力/无插播）',
    apiUrl: 'https://www.hongniuzy2.com/api.php/provide/vod',
    enabled: true,
    isMock: false,
    latencyMs: null,
    status: undefined,
    lastChecked: '待测速',
  },
  {
    id: 'jinying',
    name: '金鹰资源（主力/无插播）',
    apiUrl: 'https://jyzyapi.com/provide/vod',
    enabled: true,
    isMock: false,
    latencyMs: null,
    status: undefined,
    lastChecked: '待测速',
  },
  {
    id: 'maotai',
    name: '茅台资源（Web直连可用）',
    apiUrl: 'https://caiji.maotaizy.cc/api.php/provide/vod',
    enabled: false,
    isMock: false,
    latencyMs: null,
    status: undefined,
    lastChecked: '待测速',
  },
  {
    id: 'modu',
    name: '魔都资源（备用）',
    apiUrl: 'https://caiji.moduapi.cc/api.php/provide/vod',
    enabled: false,
    isMock: false,
    latencyMs: null,
    status: undefined,
    lastChecked: '待测速',
  },
];

function buildMultiEpisodeUrl(urls: string[], count: number, prefix = '第', suffix = '集'): string {
  return Array.from({ length: count }, (_, i) => {
    const ep = String(i + 1).padStart(2, '0');
    const url = urls[i % urls.length];
    return `${prefix}${ep}${suffix}$${url}`;
  }).join('#');
}

const RAW_MOCK_VODS: Array<Omit<VodSummary, 'sourceId' | 'sourceName' | 'routes'>> = [
  {
    vodId: 'mock-dune-2',
    vodName: '沙丘 2',
    vodPic: STITCH_IMAGES.heroDune,
    vodStill: STITCH_IMAGES.heroDune,
    vodRemarks: '4K HDR',
    typeName: '电影',
    typeId: '1',
    vodYear: '2024',
    vodArea: '美国',
    vodScore: '8.9',
    vodDirector: '丹尼斯·维伦纽瓦',
    vodActor: '提莫西·查拉梅, 赞达亚, 丽贝卡·弗格森',
    vodContent:
      '<p>保罗·厄崔迪与契妮以及弗雷曼人联手，踏上复仇之路，对抗毁灭他家族的阴谋者。</p><p>面对一生挚爱与已知宇宙命运之间的抉择，他必须阻止只有他能预见的可怕未来。</p>',
    vodPlayFrom: 'Apple HLS 蓝光$$$MP4 直链线路$$$网页备用',
    vodPlayUrl: [
      `正片 4K$${TEST_STREAMS.appleHls}#幕后花絮$${TEST_STREAMS.tearsOfSteelMp4}`,
      `正片 1080P$${TEST_STREAMS.bigBuckBunnyMp4}#预告片$${TEST_STREAMS.forBiggerBlazesMp4}`,
      `备用网页播放$https://example.com/player/dune2.html`,
    ].join('$$$'),
    latencyMs: 28,
  },
  {
    vodId: 'mock-joy-2',
    vodName: '庆余年 第二季',
    vodPic: STITCH_IMAGES.posterJoyOfLife,
    vodStill: STITCH_IMAGES.stillPlayerJoy,
    vodRemarks: '更新至14集',
    typeName: '剧集',
    typeId: '2',
    vodYear: '2024',
    vodArea: '中国大陆',
    vodScore: '9.1',
    vodDirector: '孙皓',
    vodActor: '张若昀, 李沁, 陈道明, 吴刚',
    vodContent:
      '<p>范闲率领使团回归京都，面对二皇子与长公主的连环设局，在朝堂与江湖间破局前行。</p><br/><p>假死风波余波未平，抱月楼迷局、春闱舞弊与内库亏空接踵而至，真正的棋局刚刚拉开帷幕。</p>',
    vodPlayFrom: '非凡 m3u8$$$量子直链$$$暴风 MP4$$$网页解析(过滤)',
    vodPlayUrl: [
      buildMultiEpisodeUrl([TEST_STREAMS.appleHls, TEST_STREAMS.bigBuckBunnyMp4], 15),
      buildMultiEpisodeUrl([TEST_STREAMS.bigBuckBunnyMp4, TEST_STREAMS.elephantsDreamMp4], 15),
      buildMultiEpisodeUrl([TEST_STREAMS.sintelMp4, TEST_STREAMS.tearsOfSteelMp4], 15),
      '第01集$https://example.com/watch/1.html#第02集$https://example.com/watch/2.html',
    ].join('$$$'),
    latencyMs: 28,
  },
  {
    vodId: 'mock-blossoms',
    vodName: '繁花',
    vodPic: STITCH_IMAGES.posterBlossoms,
    vodStill: STITCH_IMAGES.stillBlossomsWatch,
    vodRemarks: '4K HDR',
    typeName: '剧集',
    typeId: '2',
    vodYear: '2023',
    vodArea: '中国大陆',
    vodScore: '8.7',
    vodDirector: '王家卫',
    vodActor: '胡歌, 马伊琍, 唐嫣, 辛芷蕾',
    vodContent:
      '<p>九十年代初的上海黄河路，阿宝在爷叔的指点下乘着时代东风崛起为宝总，与玲子、汪小姐、李李在霓虹灯影与资本博弈中书写各自命运。</p>',
    vodPlayFrom: 'Apple HLS$$$MP4 高清',
    vodPlayUrl: [
      buildMultiEpisodeUrl([TEST_STREAMS.appleHls, TEST_STREAMS.sintelMp4], 12),
      buildMultiEpisodeUrl([TEST_STREAMS.tearsOfSteelMp4, TEST_STREAMS.bigBuckBunnyMp4], 12),
    ].join('$$$'),
    latencyMs: 31,
  },
  {
    vodId: 'mock-three-body',
    vodName: '三体',
    vodPic: STITCH_IMAGES.posterThreeBody,
    vodStill: STITCH_IMAGES.stillInterstellar,
    vodRemarks: 'HD',
    typeName: '剧集',
    typeId: '2',
    vodYear: '2023',
    vodArea: '中国大陆',
    vodScore: '8.7',
    vodDirector: '杨磊',
    vodActor: '张鲁一, 于和伟, 陈瑾, 王子文',
    vodContent:
      '<p>2007年，地球基础科学出现异常扰动，纳米材料学家汪淼与刑警史强联手调查“科学边界”组织，逐步揭开三体文明与红岸基地的尘封往事。</p>',
    vodPlayFrom: 'HLS 直链$$$MP4 备用',
    vodPlayUrl: [
      buildMultiEpisodeUrl([TEST_STREAMS.appleHls], 10),
      buildMultiEpisodeUrl([TEST_STREAMS.elephantsDreamMp4, TEST_STREAMS.bigBuckBunnyMp4], 10),
    ].join('$$$'),
    latencyMs: 34,
  },
  {
    vodId: 'mock-oppenheimer',
    vodName: '奥本海默',
    vodPic: STITCH_IMAGES.posterOppenheimer,
    vodStill: STITCH_IMAGES.heroDune,
    vodRemarks: '4K',
    typeName: '电影',
    typeId: '1',
    vodYear: '2023',
    vodArea: '美国',
    vodScore: '8.8',
    vodDirector: '克里斯托弗·诺兰',
    vodActor: '基里安·墨菲, 艾米莉·布朗特, 马特·达蒙',
    vodContent:
      '<p>聚焦“原子弹之父”罗伯特·奥本海默在二战期间领导曼哈顿计划的辉煌与战后听证会上的道德拷问。</p>',
    vodPlayFrom: 'MP4 原盘$$$Apple HLS',
    vodPlayUrl: [
      TEST_STREAMS.tearsOfSteelMp4,
      `正片$${TEST_STREAMS.appleHls}`,
    ].join('$$$'),
    latencyMs: 26,
  },
  {
    vodId: 'mock-suzume',
    vodName: '铃芽之旅',
    vodPic: STITCH_IMAGES.posterSuzume,
    vodStill: STITCH_IMAGES.stillArcaneWatch,
    vodRemarks: 'HD',
    typeName: '动漫',
    typeId: '3',
    vodYear: '2022',
    vodArea: '日本',
    vodScore: '7.9',
    vodDirector: '新海诚',
    vodActor: '原菜乃华, 松村北斗',
    vodContent:
      '<p>生活在九州宁静小镇的少女铃芽偶遇追寻“门”的青年草太，意外打开了引发灾祸的废墟之门，二人由此展开横跨日本的关门与治愈之旅。</p>',
    vodPlayFrom: 'MP4 动画专线$$$HLS 线路',
    vodPlayUrl: [
      `正片$${TEST_STREAMS.sintelMp4}`,
      `正片$${TEST_STREAMS.appleHls}`,
    ].join('$$$'),
    latencyMs: 30,
  },
  {
    vodId: 'mock-arcane-2',
    vodName: '双城之战 第二季',
    vodPic: STITCH_IMAGES.posterArcane,
    vodStill: STITCH_IMAGES.stillArcaneWatch,
    vodRemarks: '更新至09集',
    typeName: '动漫',
    typeId: '3',
    vodYear: '2024',
    vodArea: '美国',
    vodScore: '9.2',
    vodDirector: '帕斯卡·查鲁',
    vodActor: '海莉·斯坦菲尔德, 艾拉·珀内尔',
    vodContent:
      '<p>金克丝对皮尔特沃夫议会发动袭击后，双城之间的冲突彻底失控。蔚与凯特琳站在秩序一边，而底城在暗流涌动中迎来命运的终极对决。</p>',
    vodPlayFrom: 'Apple HLS$$$MP4 高清',
    vodPlayUrl: [
      buildMultiEpisodeUrl([TEST_STREAMS.appleHls, TEST_STREAMS.bigBuckBunnyMp4], 9),
      buildMultiEpisodeUrl([TEST_STREAMS.elephantsDreamMp4, TEST_STREAMS.sintelMp4], 9),
    ].join('$$$'),
    latencyMs: 29,
  },
  {
    vodId: 'mock-wandering-2',
    vodName: '流浪地球 2',
    vodPic: STITCH_IMAGES.posterWanderingEarth,
    vodStill: STITCH_IMAGES.stillInterstellar,
    vodRemarks: 'HD',
    typeName: '电影',
    typeId: '1',
    vodYear: '2023',
    vodArea: '中国大陆',
    vodScore: '8.3',
    vodDirector: '郭帆',
    vodActor: '吴京, 刘德华, 李雪健',
    vodContent:
      '<p>太阳即将毁灭，人类在地球表面建造出巨大的推进器，寻找新的家园。在太空电梯危机与月球坠落危机接连爆发之际，全球人类携手守护共同未来。</p>',
    vodPlayFrom: 'MP4 直链$$$HLS 备用',
    vodPlayUrl: [
      `正片$${TEST_STREAMS.bigBuckBunnyMp4}#加长片段$${TEST_STREAMS.forBiggerBlazesMp4}`,
      `正片$${TEST_STREAMS.appleHls}`,
    ].join('$$$'),
    latencyMs: 25,
  },
  {
    vodId: 'mock-longest-day',
    vodName: '长安十二时辰',
    vodPic: STITCH_IMAGES.posterLongestDay,
    vodStill: STITCH_IMAGES.stillPlayerJoy,
    vodRemarks: '全48集',
    typeName: '剧集',
    typeId: '2',
    vodYear: '2019',
    vodArea: '中国大陆',
    vodScore: '8.2',
    vodDirector: '曹盾',
    vodActor: '雷佳音, 易烊千玺',
    vodContent:
      '<p>上元节前夕，长安城混入可疑人员，靖安司李必受命在十二个时辰内与死囚张小敬携手，于万家灯火之中化解危及全城的惊天阴谋。</p>',
    vodPlayFrom: 'HLS 蓝光$$$MP4 专线',
    vodPlayUrl: [
      buildMultiEpisodeUrl([TEST_STREAMS.appleHls, TEST_STREAMS.tearsOfSteelMp4], 12),
      buildMultiEpisodeUrl([TEST_STREAMS.bigBuckBunnyMp4], 12),
    ].join('$$$'),
    latencyMs: 36,
  },
  {
    vodId: 'mock-interstellar',
    vodName: '星际穿越',
    vodPic: STITCH_IMAGES.stillInterstellar,
    vodStill: STITCH_IMAGES.stillInterstellar,
    vodRemarks: '4K IMAX',
    typeName: '电影',
    typeId: '1',
    vodYear: '2014',
    vodArea: '美国',
    vodScore: '9.4',
    vodDirector: '克里斯托弗·诺兰',
    vodActor: '马修·麦康纳, 安妮·海瑟薇, 杰西卡·查斯坦',
    vodContent:
      '<p>近未来地球遭遇严重生态危机，前宇航员库珀告别家人，穿越土星附近的虫洞，前往遥远星系寻找适合人类居住的新家园。</p>',
    vodPlayFrom: '非凡 m3u8$$$MP4 原盘',
    vodPlayUrl: [
      `正片$${TEST_STREAMS.appleHls}#花絮 01$${TEST_STREAMS.tearsOfSteelMp4}`,
      `正片$${TEST_STREAMS.tearsOfSteelMp4}`,
    ].join('$$$'),
    latencyMs: 24,
  },
  {
    vodId: 'mock-variety-blossoms',
    vodName: '繁花主创圆桌派',
    vodPic: STITCH_IMAGES.stillBlossomsWatch,
    vodStill: STITCH_IMAGES.stillBlossomsWatch,
    vodRemarks: '全4期',
    typeName: '综艺',
    typeId: '4',
    vodYear: '2024',
    vodArea: '中国大陆',
    vodScore: '8.6',
    vodDirector: '纪实访谈组',
    vodActor: '胡歌, 马伊琍, 唐嫣',
    vodContent:
      '<p>台前幕后主创齐聚，畅聊九十年代上海风貌复原、胶片级布光美学与经典角色塑造背后的故事。</p>',
    vodPlayFrom: 'MP4 直链',
    vodPlayUrl: buildMultiEpisodeUrl([TEST_STREAMS.forBiggerBlazesMp4, TEST_STREAMS.bigBuckBunnyMp4], 4, '第', '期'),
    latencyMs: 32,
  },
  {
    vodId: 'mock-doc-joy',
    vodName: '庆余年 幕后制作特辑',
    vodPic: STITCH_IMAGES.posterThreeBody,
    vodStill: STITCH_IMAGES.stillPlayerJoy,
    vodRemarks: '全6期',
    typeName: '综艺',
    typeId: '4',
    vodYear: '2024',
    vodArea: '中国大陆',
    vodScore: '8.5',
    vodDirector: '创作纪录组',
    vodActor: '张若昀, 李沁, 主创团队',
    vodContent:
      '<p>深度揭秘服化道工艺、实景搭建以及主创团队的幕后创作历程，完整记录多个名场面的拍摄调度。</p>',
    vodPlayFrom: 'HLS 直链',
    vodPlayUrl: buildMultiEpisodeUrl([TEST_STREAMS.appleHls, TEST_STREAMS.sintelMp4], 6, '第', '期'),
    latencyMs: 35,
  },
];

export function getMockVodList(typeId?: string, page = 1): VodSummary[] {
  const sourceName = 'Demo Mock Source';
  const filtered = typeId
    ? RAW_MOCK_VODS.filter((item) => item.typeId === typeId)
    : RAW_MOCK_VODS;

  // 第一页返回所有匹配项；翻页时模拟加载更多数据（带独立后缀，防止 key 冲突）
  if (page <= 1) {
    return filtered.map((v) => ({
      ...v,
      sourceId: DEMO_MOCK_SOURCE_ID,
      sourceName,
      routes: parsePlayRoutes(v.vodPlayFrom, v.vodPlayUrl),
    }));
  }

  if (page > 2) return [];
  return filtered.slice(0, 6).map((v) => ({
    ...v,
    vodId: `${v.vodId}-p${page}`,
    vodName: `${v.vodName}（典藏版）`,
    sourceId: DEMO_MOCK_SOURCE_ID,
    sourceName,
    routes: parsePlayRoutes(v.vodPlayFrom, v.vodPlayUrl),
  }));
}

export function searchMockVods(keyword: string): VodSummary[] {
  const q = keyword.trim().toLowerCase();
  if (!q) return [];
  return getMockVodList('', 1).filter(
    (v) =>
      v.vodName.toLowerCase().includes(q) ||
      v.typeName.toLowerCase().includes(q) ||
      (v.vodActor || '').toLowerCase().includes(q) ||
      (v.vodDirector || '').toLowerCase().includes(q)
  );
}

export function getMockVodDetail(vodId: string): VodSummary | null {
  const baseId = vodId.replace(/-p\d+$/, '');
  const found = RAW_MOCK_VODS.find((v) => v.vodId === baseId);
  if (!found) return null;
  return {
    ...found,
    vodId,
    sourceId: DEMO_MOCK_SOURCE_ID,
    sourceName: 'Demo Mock Source',
    routes: parsePlayRoutes(found.vodPlayFrom, found.vodPlayUrl),
  };
}

export const INITIAL_HISTORY: WatchHistoryRecord[] = [
  {
    sourceId: DEMO_MOCK_SOURCE_ID,
    sourceName: 'Demo Mock Source',
    vodId: 'mock-blossoms',
    vodName: '繁花',
    vodPic: STITCH_IMAGES.posterBlossoms,
    vodStill: STITCH_IMAGES.stillBlossomsWatch,
    episodeIndex: 7,
    episodeTitle: '第08集',
    routeIndex: 0,
    positionMs: (32 * 60 + 10) * 1000,
    durationMs: 47 * 60 * 1000,
    updatedAt: Date.now() - 1000 * 60 * 30,
  },
  {
    sourceId: DEMO_MOCK_SOURCE_ID,
    sourceName: 'Demo Mock Source',
    vodId: 'mock-arcane-2',
    vodName: '双城之战 第二季',
    vodPic: STITCH_IMAGES.posterArcane,
    vodStill: STITCH_IMAGES.stillArcaneWatch,
    episodeIndex: 2,
    episodeTitle: '第03集',
    routeIndex: 0,
    positionMs: (14 * 60 + 25) * 1000,
    durationMs: 43 * 60 * 1000,
    updatedAt: Date.now() - 1000 * 60 * 90,
  },
];

export const INITIAL_FAVORITES: FavoriteRecord[] = [
  {
    sourceId: DEMO_MOCK_SOURCE_ID,
    sourceName: 'Demo Mock Source',
    vodId: 'mock-joy-2',
    vodName: '庆余年 第二季',
    vodPic: STITCH_IMAGES.posterJoyOfLife,
    vodRemarks: '更新至14集',
    vodYear: '2024',
    vodScore: '9.1',
    savedAt: Date.now() - 1000 * 60 * 60,
  },
  {
    sourceId: DEMO_MOCK_SOURCE_ID,
    sourceName: 'Demo Mock Source',
    vodId: 'mock-interstellar',
    vodName: '星际穿越',
    vodPic: STITCH_IMAGES.stillInterstellar,
    vodRemarks: '4K IMAX',
    vodYear: '2014',
    vodScore: '9.4',
    savedAt: Date.now() - 1000 * 60 * 180,
  },
];

export const INITIAL_SEARCH_HISTORY = ['庆余年', '沙丘', '星际穿越', '三体', '双城之战'];

export const INITIAL_SETTINGS: PlayerSettings = {
  adFilterEnabled: true,
  autoPlayNext: true,
  defaultSpeed: 1.0,
  skipIntroSec: 90,
  skipOutroSec: 120,
};

export const SAMPLE_IMPORT_JSON = JSON.stringify(
  [
    {
      name: '360资源（备用）',
      api: 'https://360zy.com/api.php/provide/vod',
    },
    {
      name: '非凡资源（备用）',
      api: 'https://cj.ffzyapi.com/api.php/provide/vod',
    },
  ],
  null,
  2
);
