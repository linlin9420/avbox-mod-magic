package com.github.tvbox.osc.api

import com.github.tvbox.osc.bean.SourceBean
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject

/**
 * 2.60 源测试（借 DrpyHiker ruleTest 思路）：对单个源跑
 * 首页 → 分类 → 详情 → 搜索 → 播放 全链路，逐步报告哪一步断。
 * 每步独立超时，失败不阻断后续能跑的步骤（搜索独立跑）。
 */
object SourceTester {

    enum class Status { OK, FAIL, SKIP }

    data class Step(val name: String, val status: Status, val detail: String, val costMs: Long)

    private const val STEP_TIMEOUT_MS = 20_000L

    suspend fun test(bean: SourceBean): List<Step> = withContext(Dispatchers.IO) {
        val steps = ArrayList<Step>()
        val spider = try {
            ApiConfig.get().getCSP(bean)
        } catch (e: Throwable) {
            steps.add(Step("加载蜘蛛", Status.FAIL, e.message ?: "失败", 0))
            return@withContext steps
        }
        steps.add(Step("加载蜘蛛", Status.OK, bean.api ?: "", 0))

        var firstTid: String? = null
        var firstVodId: String? = null
        var firstVodName: String? = null

        // 首页
        val home = runStep("首页", steps) { spider.homeContent(true) }
        if (home != null) {
            val obj = runCatching { JSONObject(home) }.getOrNull()
            val classes = obj?.optJSONArray("class")
            val list = obj?.optJSONArray("list")
            firstTid = classes?.optJSONObject(0)?.optString("type_id")
            firstVodId = list?.optJSONObject(0)?.optString("vod_id")
            firstVodName = list?.optJSONObject(0)?.optString("vod_name")
            steps.add(
                Step(
                    "首页数据",
                    if ((classes?.length() ?: 0) > 0 || (list?.length() ?: 0) > 0) Status.OK else Status.FAIL,
                    "分类 ${classes?.length() ?: 0} 个，推荐 ${list?.length() ?: 0} 条",
                    0,
                ),
            )
        }

        // 分类
        val tid = firstTid
        if (!tid.isNullOrEmpty()) {
            val cat = runStep("分类", steps) {
                spider.categoryContent(tid, "1", true, HashMap())
            }
            if (cat != null) {
                val list = runCatching { JSONObject(cat) }.getOrNull()?.optJSONArray("list")
                if (firstVodId.isNullOrEmpty()) {
                    firstVodId = list?.optJSONObject(0)?.optString("vod_id")
                    firstVodName = list?.optJSONObject(0)?.optString("vod_name")
                }
                steps.add(
                    Step(
                        "分类数据",
                        if ((list?.length() ?: 0) > 0) Status.OK else Status.FAIL,
                        "第一页 ${list?.length() ?: 0} 条",
                        0,
                    ),
                )
            }
        } else {
            steps.add(Step("分类", Status.SKIP, "首页没拿到分类", 0))
        }

        // 详情
        var playFlag: String? = null
        var episodeUrl: String? = null
        val vodId = firstVodId
        if (!vodId.isNullOrEmpty()) {
            val detail = runStep("详情", steps) { spider.detailContent(listOf(vodId)) }
            if (detail != null) {
                val vod = runCatching { JSONObject(detail) }.getOrNull()
                    ?.optJSONArray("list")?.optJSONObject(0)
                val from = vod?.optString("vod_play_from").orEmpty()
                val url = vod?.optString("vod_play_url").orEmpty()
                playFlag = from.split("$$$").firstOrNull()
                episodeUrl = url.split("$$$").firstOrNull()
                    ?.split("#")?.firstOrNull()
                    ?.substringAfter("$", "")
                    ?.takeIf { it.isNotEmpty() }
                steps.add(
                    Step(
                        "详情数据",
                        if (vod != null && url.isNotEmpty()) Status.OK else Status.FAIL,
                        "线路 ${from.split("$$$").filter { it.isNotEmpty() }.size} 条",
                        0,
                    ),
                )
            }
        } else {
            steps.add(Step("详情", Status.SKIP, "没拿到影片 id", 0))
        }

        // 搜索（独立跑，关键词用首页第一部片名，没有就用通用词）
        val keyword = firstVodName?.takeIf { it.isNotBlank() } ?: "电影"
        val search = runStep("搜索「$keyword」", steps) {
            spider.searchContent(keyword, false)
        }
        if (search != null) {
            val list = runCatching { JSONObject(search) }.getOrNull()?.optJSONArray("list")
            steps.add(
                Step(
                    "搜索数据",
                    if ((list?.length() ?: 0) > 0) Status.OK else Status.FAIL,
                    "结果 ${list?.length() ?: 0} 条",
                    0,
                ),
            )
        }

        // 播放取链
        val flag = playFlag
        val ep = episodeUrl
        if (!flag.isNullOrEmpty() && !ep.isNullOrEmpty()) {
            val play = runStep("播放取链", steps) {
                spider.playerContent(flag, ep, ApiConfig.get().getVipParseFlags())
            }
            if (play != null) {
                val obj = runCatching { JSONObject(play) }.getOrNull()
                val url = obj?.optString("url").orEmpty()
                steps.add(
                    Step(
                        "播放地址",
                        if (url.isNotEmpty()) Status.OK else Status.FAIL,
                        if (url.isNotEmpty()) "parse=${obj?.optString("parse", "")}" else "空地址",
                        0,
                    ),
                )
            }
        } else {
            steps.add(Step("播放取链", Status.SKIP, "详情没拿到集数地址", 0))
        }

        steps
    }

    private suspend fun runStep(
        name: String,
        steps: MutableList<Step>,
        block: () -> String?,
    ): String? {
        val start = System.currentTimeMillis()
        val result = try {
            withTimeoutOrNull(STEP_TIMEOUT_MS) {
                withContext(Dispatchers.IO) { block() }
            }
        } catch (e: Throwable) {
            steps.add(Step(name, Status.FAIL, e.message ?: e.javaClass.simpleName, System.currentTimeMillis() - start))
            return null
        }
        val cost = System.currentTimeMillis() - start
        return if (result.isNullOrEmpty()) {
            steps.add(Step(name, Status.FAIL, if (result == null) "超时/无返回" else "空返回", cost))
            null
        } else {
            steps.add(Step(name, Status.OK, "${result.length} 字符", cost))
            result
        }
    }
}
