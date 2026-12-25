package com.github.tvbox.osc.sourcedata

import java.util.concurrent.ConcurrentHashMap

/**
* 长句补搜（照搬 muse SearchRetry 的换词逻辑，执行层在 SearchViewModel 里）。
* 顺序：① 原样整段搜；② 该站 0 条 → 从原文提取番号（SSIS-123）或第一个全角括号里的片名再搜；
* ③ 仍 0 条 → 按空格拆开取最长一段（≥2 字）再搜。只补第 1 页；翻页沿用第 1 页出结果的那个词。
* 整段恰好是一个全角括号词 → 第一次直接搜里面的词。
* 认全角《》「」『』〖〗（下面用 \u 转义写，避免编辑器吞字），半角 [] 不认（片名常带 [中字]/[1080P]）。
*/
object SearchRetry {

private val CODE = Regex("(?<![A-Za-z])([A-Za-z]{2,6})[-_]?(\\d{2,5})(?!\\d)")
// OPEN = 》」』〗 ，BR = 《》「」『』〖〗
private const val OPEN = "\u3010\u300A\u300C\u300E\u3016"
private const val CLOSE = "\u3011\u300B\u300D\u300F\u3017"
private const val BR = "\u3010\u3011\u300A\u300B\u300C\u300D\u300E\u300F\u3016\u3017"
private val TITLE = Regex(
"\u3010([^\u3010\u3011\u300A\u300B\u300C\u300D\u300E\u300F\u3016\u3017]{1,80})\u3011" +
"|\u300A([^\u3010\u3011\u300A\u300B\u300C\u300D\u300E\u300F\u3016\u3017]{1,80})\u300B" +
"|\u300C([^\u3010\u3011\u300A\u300B\u300C\u300D\u300E\u300F\u3016\u3017]{1,80})\u300D" +
"|\u300E([^\u3010\u3011\u300A\u300B\u300C\u300D\u300E\u300F\u3016\u3017]{1,80})\u300F" +
"|\u3016([^\u3010\u3011\u300A\u300B\u300C\u300D\u300E\u300F\u3016\u3017]{1,80})\u3017",
)
private val NOT_CODE = setOf(
"HD", "FHD", "UHD", "SD", "BD", "DVD", "WEB", "MP", "AAC", "DTS", "AVC", "HEVC", "FPS", "EP", "TV", "VOL", "NO", "PART", "CD", "PT", "SP",
)
private val SPACE = Regex("[\\s\\u3000]+")

private val used = ConcurrentHashMap<String, String>()

@Volatile
private var lastKeyword = ""

private fun key(siteKey: String, keyword: String) = siteKey + "\u0001" + keyword

/** 记下该站该原词实际出结果的词（null = 用原词）；换关键词时整表清空。 */
@Synchronized
fun remember(siteKey: String, keyword: String, word: String?) {
if (keyword!= lastKeyword) {
used.clear()
lastKeyword = keyword
}
if (word == null) used.remove(key(siteKey, keyword)) else used[key(siteKey, keyword)] = word
}

/** 翻页用的词：记下的获胜词 → 括号内词 → 原词。 */
@Synchronized
fun wordFor(siteKey: String, keyword: String): String {
if (keyword!= lastKeyword) return wholeBracket(keyword).ifEmpty { keyword}
used[key(siteKey, keyword)]?.let { return it}
return wholeBracket(keyword).ifEmpty { keyword}
}

/** 整段（trim 后）恰好是一个配对的全角括号词且内部非空、不再含括号 → 返回里面的词；否则空串。 */
fun wholeBracket(keyword: String?): String {
if (keyword == null) return ""
val k = keyword.trim()
if (k.length < 3) return ""
val o = OPEN.indexOf(k[0])
if (o < 0 || k[k.length - 1]!= CLOSE[o]) return ""
val inner = k.substring(1, k.length - 1)
for (c in inner) if (BR.indexOf(c) >= 0) return ""
return inner.trim()
}

/** 番号（字母 2–6 位 + 可选 -/_ + 数字 2–5 位，取第一个，规范成 大写-数字）优先，否则按出现顺序第一个全角括号里的非空内容；都没有返回空串。 */
fun extract(keyword: String?): String {
if (keyword == null) return ""
var m = CODE.find(keyword)
while (m!= null) {
val letters = m.groupValues[1].uppercase()
if (!NOT_CODE.contains(letters)) return letters + "-" + m.groupValues[2]
m = CODE.find(keyword, m.range.last + 1)
}
val t = TITLE.find(keyword)?: return ""
for (g in 1..t.groupValues.size - 1) {
val s = t.groupValues[g].trim()
if (s.isNotEmpty()) return s
}
return ""
}

/** 按半角/全角空格拆开取最长一段（同长取靠前；跳过已试过的词），不足 2 字返回空串。 */
fun longestPart(keyword: String?, skip: List<String>?): String {
if (keyword == null) return ""
var best = ""
for (p in SPACE.split(keyword.trim())) {
if (p.length < 2 || (skip!= null && skip.contains(p))) continue
if (p.length > best.length) best = p
}
return best
}

/** 补搜候选（按顺序：① 番号/括号片名；② 空格拆出的最长段，与原文及①不同）。 */
fun candidates(keyword: String): List<String> {
val out = ArrayList<String>()
val k = keyword.trim()
val a = extract(k)
if (a.isNotEmpty() && a!= k) out.add(a)
val skip = ArrayList(out)
skip.add(k)
if (a.isNotEmpty()) skip.add(a)
val b = longestPart(k, skip)
if (b.isNotEmpty() &&!out.contains(b)) out.add(b)
return out
}
}
