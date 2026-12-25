package com.github.tvbox.osc.api

import com.github.catvod.utils.Prefers
import com.github.tvbox.osc.bean.SourceBean

/**
 * 2.59 源管理（借 DrpyHiker 源收藏/屏蔽/tag 思路）：
 * 收藏源在换源列表置顶；屏蔽源不进换源列表、搜索也不搜它（不删源，
 * 随时解除）；tag 按源类型自动归类（py/js/xbpq/xyq/jar/小程序/在线）。
 * 按源 key 存，换配置同 key 仍生效。
 */
object SourceManageStore {

    private const val PREF_FAV = "source_fav_keys"
    private const val PREF_BLOCKED = "source_blocked_keys"

    @Volatile
    private var favCache: Set<String>? = null

    @Volatile
    private var blockedCache: Set<String>? = null

    private fun load(pref: String): Set<String> =
        Prefers.getString(pref)
            .split('\n')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .toSet()

    fun favKeys(): Set<String> = favCache ?: load(PREF_FAV).also { favCache = it }

    fun blockedKeys(): Set<String> =
        blockedCache ?: load(PREF_BLOCKED).also { blockedCache = it }

    fun isFav(key: String?): Boolean = !key.isNullOrEmpty() && key in favKeys()

    fun isBlocked(key: String?): Boolean = !key.isNullOrEmpty() && key in blockedKeys()

    fun setFav(key: String, fav: Boolean) {
        val next = if (fav) favKeys() + key else favKeys() - key
        favCache = next
        Prefers.put(PREF_FAV, next.joinToString("\n"))
    }

    fun setBlocked(key: String, blocked: Boolean) {
        val next = if (blocked) blockedKeys() + key else blockedKeys() - key
        blockedCache = next
        Prefers.put(PREF_BLOCKED, next.joinToString("\n"))
        try {
            ApiConfig.get().invalidateSearchSourceList()
        } catch (_: Throwable) {
        }
    }

    /** 源类型 tag：换源列表筛选行用。 */
    fun tagOf(bean: SourceBean): String {
        val api = (bean.api ?: "").trim()
        val ext = (bean.ext ?: "").trim()
        val name = bean.name ?: ""
        return when {
            api.startsWith("hk://") || name.contains("[hk]") -> "小程序"
            api.endsWith(".py", true) || ext.endsWith(".py", true) ||
                api.contains("py", true) && api.startsWith("csp_") && name.contains("[py]") -> "py"
            name.contains("[py]") -> "py"
            name.contains("xbpq", true) || api.contains("xbpq", true) -> "xbpq"
            name.contains("xyq", true) || api.contains("xyq", true) -> "xyq"
            api.endsWith(".js", true) || name.contains("[js]", true) -> "js"
            bean.type == 3 -> "网页"
            bean.type == 1 -> "采集"
            bean.type == 4 -> "T4"
            else -> "在线"
        }
    }
}
