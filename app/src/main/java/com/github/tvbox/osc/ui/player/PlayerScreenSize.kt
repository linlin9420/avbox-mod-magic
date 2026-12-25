package com.github.tvbox.osc.ui.player

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.Dp
import com.github.tvbox.osc.util.HawkConfig
import com.github.tvbox.osc.util.KV

/**
 * 3.23：详情竖屏播放器屏幕尺寸，照昏黄截图弹窗。
 *
 * - 自动适应开：播放区高 = 全宽 16:9 画面高（totalW * 9/16），
 *   16:9 画面上下无黑边。
 * - 自动适应关：固定尺寸百分比（25/30/50/75，0.06 去掉 100% 档），
 *   播放区先按屏高百分比，再把超出 16:9 画面高的部分减半——
 *   即上下两条黑边各自减小一半（默认 30% 档就是原黑边减半）。
 *   百分比不高于画面高时按百分比原样（无上下黑边可减）。
 * - 选择存 KV 记住，下次进详情仍生效；状态是 Compose state，
 *   设置里改完返回详情立即重组生效。
 */
object PlayerScreenSize {

    val PERCENTS = listOf(25, 30, 50, 75)

    var auto by mutableStateOf(loadAuto())
        private set

    var percent by mutableStateOf(loadPercent())
        private set

    private fun loadAuto(): Boolean = try {
        KV.get(HawkConfig.PLAYER_SCREEN_AUTO, false)
    } catch (e: Throwable) {
        false
    }

    private fun loadPercent(): Int = try {
        KV.get(HawkConfig.PLAYER_SCREEN_PERCENT, 30).takeIf { it in PERCENTS } ?: 30
    } catch (e: Throwable) {
        30
    }

    fun updateAuto(value: Boolean) {
        auto = value
        KV.put(HawkConfig.PLAYER_SCREEN_AUTO, value)
    }

    fun updatePercent(value: Int) {
        if (value !in PERCENTS) return
        percent = value
        KV.put(HawkConfig.PLAYER_SCREEN_PERCENT, value)
    }

    /** 合屏播放区高（竖屏/横屏都走这里，3.23；全屏不走）。 */
    fun portraitHeight(totalW: Dp, totalH: Dp): Dp {
        val videoH = totalW * 9f / 16f
        if (auto) return minOf(videoH, totalH)
        val base = totalH * (percent / 100f)
        return if (base > videoH) (base + videoH) / 2f else base
    }
}
