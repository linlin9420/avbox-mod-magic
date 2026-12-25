package com.github.tvbox.osc.music

/**
 * 换源同曲匹配：本源取不到链时，拿歌名去其它平台搜同一首歌再试。
 * 只负责「一堆候选里哪一首是同一首歌」，不做搜索、不做取链。
 *
 * 判定三关：
 *  1. 歌名归一（小写、只留字母/数字/汉字）后相等，或短边 ≥3 字时互含；
 *  2. 歌手有交集（任一侧歌手为空时免检）；
 *  3. 时长都在时差 ≤6 秒。
 * 多首命中取时长差最小者，再同分取搜索序在前者。
 */
object MusicToggleMatch {

    /** 换源时按这个顺序逐平台找，跳过本平台。 */
    val PLATFORM_ORDER = listOf("kw", "kg", "tx", "wy", "mg")

    /** 时长容差：两边都有时长时差须 ≤6 秒（平台时长多为整秒取整，留足舍入余量）。 */
    private const val DURATION_TOLERANCE_MS = 6_000L

    /** 歌名互含认定的短边最短长度：太短的互含（如「爱」含于「爱情」）误认风险高，不认。 */
    private const val MIN_CONTAIN_LENGTH = 3

    /** 从候选里挑同一首歌；无命中返回 null。原歌歌名为空、候选为空一律 null。 */
    fun pick(origin: MusicSong, candidates: List<MusicSong>): MusicSong? {
        val originTitle = normalize(origin.title)
        if (originTitle.isEmpty() || candidates.isEmpty()) return null
        var best: MusicSong? = null
        var bestDiff = Long.MAX_VALUE
        for (candidate in candidates) {
            if (!titleMatches(originTitle, normalize(candidate.title))) continue
            if (!artistOverlaps(origin.artist, candidate.artist)) continue
            val diff = durationDiff(origin.durationSec * 1000L, candidate.durationSec * 1000L)
            if (diff < 0) continue
            if (diff < bestDiff) {
                bestDiff = diff
                best = candidate
            }
        }
        return best
    }

    /** 时长差：任一侧无时长（≤0）视为不设限记 0；两边都有时超容差返回 -1（淘汰）。 */
    internal fun durationDiff(originMs: Long, candidateMs: Long): Long {
        if (originMs <= 0 || candidateMs <= 0) return 0
        val diff = kotlin.math.abs(originMs - candidateMs)
        return if (diff <= DURATION_TOLERANCE_MS) diff else -1
    }

    /** 歌名是否同一首：归一后相等，或短边长度达标时互含（容「海阔天空」与「海阔天空live」这类后缀差）。 */
    internal fun titleMatches(normalizedA: String, normalizedB: String): Boolean {
        if (normalizedA.isEmpty() || normalizedB.isEmpty()) return false
        if (normalizedA == normalizedB) return true
        val shorter = if (normalizedA.length <= normalizedB.length) normalizedA else normalizedB
        val longer = if (shorter == normalizedA) normalizedB else normalizedA
        return shorter.length >= MIN_CONTAIN_LENGTH && longer.contains(shorter)
    }

    /**
     * 歌手是否有交集：按常见分隔符切分后逐词归一比对（相等或互含）。
     * 原歌手为空（搜索结果常缺歌手）时免检放行；候选歌手为空同理放行。
     */
    internal fun artistOverlaps(artistA: String, artistB: String): Boolean {
        val tokensA = artistTokens(artistA)
        val tokensB = artistTokens(artistB)
        if (tokensA.isEmpty() || tokensB.isEmpty()) return true
        for (a in tokensA) {
            for (b in tokensB) {
                if (a == b || (a.length >= 2 && b.contains(a)) || (b.length >= 2 && a.contains(b))) return true
            }
        }
        return false
    }

    internal fun artistTokens(artist: String): List<String> {
        val tokens = ArrayList<String>()
        if (artist.isBlank()) return tokens
        for (part in artist.split('/', '、', ',', '，', '&', '·', ';', '；', '+', '＋')) {
            val token = normalize(part)
            if (token.isNotEmpty()) tokens.add(token)
        }
        if (tokens.isEmpty()) {
            val whole = normalize(artist)
            if (whole.isNotEmpty()) tokens.add(whole)
        }
        return tokens
    }

    /** 归一：小写＋只留字母/数字/汉字（空格、标点、括号一律去掉），让排版差异不挡匹配。 */
    internal fun normalize(text: String): String {
        val lower = text.lowercase()
        val sb = StringBuilder(lower.length)
        for (c in lower) {
            if (c.isLetterOrDigit()) sb.append(c)
        }
        return sb.toString()
    }
}
