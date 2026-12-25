package com.github.tvbox.osc.ui.components

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import com.github.tvbox.osc.util.Translator

/**
 * 壳子翻译的 Compose 显示钩子：先显示原文，译文回来再替换（见 [Translator]）。
 * 只改显示文字——点击、搜索、历史、收藏仍用数据对象里的原名，调用方不要拿这里返回的译文去搜索/记录。
 * 设置里开关翻译时，已显示的文字立刻跟着翻/还原（收集 [Translator.onFlow]）。
 */
@Composable
fun rememberTranslatedText(raw: String?): String {
    val text = raw ?: ""
    val on by Translator.onFlow.collectAsState()
    var shown by remember(text, on) { mutableStateOf(if (on) Translator.cached(text) ?: text else text) }
    LaunchedEffect(text, on) {
        if (on && shown == text) {
            val out = Translator.translate(text)
            if (out != null) shown = out
        }
    }
    return shown
}

/**
 * 只翻 [full] 里的 [part]（播放页标题里的片名），其余（集名等）不动；先显示原文整串。
 */
@Composable
fun rememberTranslatedPart(full: String?, part: String?): String {
    val all = full ?: ""
    val on by Translator.onFlow.collectAsState()
    var shown by remember(all, part, on) { mutableStateOf(all) }
    LaunchedEffect(all, part, on) {
        if (on) {
            val out = Translator.translatePart(all, part)
            if (out != all) shown = out
        }
    }
    return shown
}

/** 显示位直接替换 Text 用：参数与常用 Text 子集一致，文字自动走壳子翻译。 */
@Composable
fun TranslatedText(
    raw: String?,
    modifier: Modifier = Modifier,
    style: TextStyle = TextStyle.Default,
    color: Color = Color.Unspecified,
    fontWeight: FontWeight? = null,
    textAlign: TextAlign? = null,
    maxLines: Int = Int.MAX_VALUE,
    overflow: TextOverflow = TextOverflow.Clip,
) {
    Text(
        text = rememberTranslatedText(raw),
        modifier = modifier,
        style = style,
        color = color,
        fontWeight = fontWeight,
        textAlign = textAlign,
        maxLines = maxLines,
        overflow = overflow,
    )
}
