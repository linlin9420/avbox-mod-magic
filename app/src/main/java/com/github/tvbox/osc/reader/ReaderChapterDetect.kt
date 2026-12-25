package com.github.tvbox.osc.reader

import com.github.tvbox.osc.bean.VodInfo

/**
 * 2.58 小说/漫画阅读模式：详情层章节识别（借 DrpyHiker AiMatching 思路）。
 * 播放结果分类器（ReaderContentClassifier）是事后判断；这里按集名/类型
 * 提前判断这部内容是不是小说/漫画，详情页给阅读入口，播放取链时对
 * 章节型内容强制探针（parse=1 的章节网页也能进阅读器，不再黑屏）。
 */
object ReaderChapterDetect {

    enum class Kind { NONE, NOVEL, COMIC }

    // 线路名/画质名不是章节，统计时排除
    private val lineNameWords = listOf(
        "高清", "蓝光", "超清", "标清", "原画", "线路", "播放", "视频", "影视",
        "4K", "1080", "720", "HD", "BD", "DVD", "TC", "TS",
    )

    private val novelChapter = Regex(
        """第\s*[0-9零一二三四五六七八九十百千万两]+\s*[章节回卷部篇]|^\s*[0-9]+\s*[.、]\s*.{2,}|番外|楔子|序章|尾声|后记|上架感言""",
    )
    private val comicChapter = Regex(
        """第\s*[0-9零一二三四五六七八九十百千万两]+\s*[话話回卷]|^\s*[0-9]+\s*话|番外篇|特典""",
    )
    // 集/期/季是视频，不算章节
    private val videoEpisode = Regex("""第\s*[0-9零一二三四五六七八九十百千万两]+\s*[集期季]|EP\s*[0-9]+""", RegexOption.IGNORE_CASE)

    fun detect(vod: VodInfo?): Kind {
        if (vod == null) return Kind.NONE
        val typeText = (vod.type ?: "") + " " + (vod.name ?: "")
        val typeNovel = typeText.contains("小说") || typeText.contains("有声") ||
            typeText.contains("听书") || typeText.contains("阅读")
        val typeComic = typeText.contains("漫画") || typeText.contains("漫畫") ||
            typeText.contains("comic", ignoreCase = true)
        // 0.09：类型明示影视（电影/电视剧/综艺/短剧…）直接判非阅读，
        // 集名带"章/番外"也不翻案。
        val typeOnly = vod.type ?: ""
        val typeVideo = listOf("电影", "电视剧", "综艺", "纪录片", "短剧", "剧集", "影视", "动漫", "动画")
            .any { typeOnly.contains(it) }
        if (typeVideo && !typeNovel && !typeComic) return Kind.NONE

        val episodes = vod.seriesMap?.get(vod.playFlag)
            ?: vod.seriesMap?.values?.firstOrNull()
            ?: return if (typeNovel) Kind.NOVEL else if (typeComic) Kind.COMIC else Kind.NONE
        val names = episodes.mapNotNull { it.name?.trim() }.filter { it.isNotEmpty() }
        if (names.isEmpty()) {
            return if (typeNovel) Kind.NOVEL else if (typeComic) Kind.COMIC else Kind.NONE
        }
        var novelHits = 0
        var comicHits = 0
        var videoHits = 0
        for (name in names) {
            if (lineNameWords.any { name.equals(it, ignoreCase = true) }) continue
            when {
                videoEpisode.containsMatchIn(name) -> videoHits++
                comicChapter.containsMatchIn(name) && name.contains("话") -> comicHits++
                novelChapter.containsMatchIn(name) -> novelHits++
                comicChapter.containsMatchIn(name) -> comicHits++
            }
        }
        val total = names.size
        // 多数章节型才算，避免个别集名带"章"字误判整部剧
        val novelRatio = novelHits.toFloat() / total
        val comicRatio = comicHits.toFloat() / total
        val videoRatio = videoHits.toFloat() / total
        if (videoRatio > 0.5f) return Kind.NONE
        return when {
            comicRatio > 0.5f || (typeComic && comicHits > 0) -> Kind.COMIC
            novelRatio > 0.5f || (typeNovel && novelHits > 0) -> Kind.NOVEL
            typeComic && total >= 3 && videoHits == 0 -> Kind.COMIC
            typeNovel && total >= 3 && videoHits == 0 -> Kind.NOVEL
            else -> Kind.NONE
        }
    }

    /**
     * 0.09：影视意图——集名多数是第X集/期/季，或线路名带画质词
     * （1080P-官方V 这类）且没有章节型集名。影视源点集走播放器，
     * 播放地址就算返回一张 jpg 图片也不进阅读器。
     */
    fun isVideoIntent(vod: VodInfo?): Boolean {
        if (vod == null) return false
        val episodes = vod.seriesMap?.get(vod.playFlag)
            ?: vod.seriesMap?.values?.firstOrNull()
        val names = episodes?.mapNotNull { it.name?.trim() }?.filter { it.isNotEmpty() }
            ?: emptyList()
        var videoHits = 0
        var chapterHits = 0
        for (name in names) {
            when {
                videoEpisode.containsMatchIn(name) -> videoHits++
                novelChapter.containsMatchIn(name) || comicChapter.containsMatchIn(name) -> chapterHits++
            }
        }
        if (videoHits > 0 && videoHits >= chapterHits) return true
        val typeOnly = vod.type ?: ""
        if (listOf("电影", "电视剧", "综艺", "纪录片", "短剧", "剧集", "影视", "动漫", "动画")
                .any { typeOnly.contains(it) } &&
            !typeOnly.contains("小说") && !typeOnly.contains("漫画")
        ) return true
        val flag = vod.playFlag ?: ""
        val qualityFlag = listOf("1080", "720", "480", "4K", "蓝光", "高清", "超清", "原画", "官方")
            .any { flag.contains(it, ignoreCase = true) }
        return qualityFlag && chapterHits == 0
    }
}
