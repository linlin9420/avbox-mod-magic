package com.github.tvbox.osc.player.ui

import android.content.res.Configuration
import android.widget.Toast
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.github.tvbox.osc.R
import com.github.tvbox.osc.player.state.PlayerActions
import com.github.tvbox.osc.player.state.PlayerUiState

private const val OSD_BG_ALPHA = 0.62f

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun BoxScope.PlayerInfoOsd(state: PlayerUiState, actions: PlayerActions, maxWidth: Dp) {
    val visible = state.infoOsdVisible
    val edge = playerEdgePadding()
    val landscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current
    // 3.18：长按复制播放地址。原 detectTapGestures 在 verticalScroll
    // 里面长按被滚动手势抢走、且复制了也没提示；改 combinedClickable
    // onLongClick 写剪贴板并 Toast 提示，点按关闭不变。
    val urlLine = state.infoOsdLeft.lastOrNull { it.contains("http") }
        ?.substringAfter("http")?.let { ("http" + it).trim() } ?: ""
    val tapModifier = if (visible) {
        Modifier.combinedClickable(
            onClick = { actions.onInfoOsdClicked() },
            onLongClick = {
                if (urlLine.isNotEmpty()) {
                    clipboard.setText(AnnotatedString(urlLine))
                    Toast.makeText(context, "已复制播放链接", Toast.LENGTH_SHORT).show()
                }
            },
        )
    } else {
        Modifier
    }
    if (!landscape) {
        if (!visible) return
        // 3.15：竖屏简版信息改居中 Dialog 卡片。原 align(Center) 在淡入
        // 容器按内容收缩时贴顶、被状态栏盖；Dialog 按整屏居中，
        // 左右留 32dp，圆角 24dp，颜色跟随主题，长按复制、点按关闭。
        androidx.compose.ui.window.Dialog(
            onDismissRequest = { actions.onInfoOsdClicked() },
            properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false),
        ) {
            BoxWithConstraints(
                modifier = Modifier.padding(horizontal = 32.dp, vertical = 48.dp).fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier
                        .heightIn(max = maxHeight)
                        .verticalScroll(rememberScrollState())
                        .background(
                            androidx.compose.material3.MaterialTheme.colorScheme.surface,
                            RoundedCornerShape(24.dp),
                        )
                        .then(tapModifier)
                        .padding(24.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    state.infoOsdLeft.forEach { line ->
                        Text(
                            text = line,
                            color = androidx.compose.material3.MaterialTheme.colorScheme.onSurface,
                            fontSize = 17.sp,
                            lineHeight = 24.sp,
                        )
                    }
                }
            }
        }
        return
    }
    BoxWithConstraints(
        modifier = Modifier
            .align(Alignment.TopStart)
            .padding(start = edge, end = edge)
            .widthIn(max = maxWidth - edge * 2),
    ) {
        Column(
            modifier = Modifier
                .heightIn(max = maxHeight * 0.85f)
                .verticalScroll(rememberScrollState())
                .background(
                    Color.Black.copy(alpha = OSD_BG_ALPHA),
                    RoundedCornerShape(
                        bottomStart = playerDim(R.dimen.vs_8),
                        bottomEnd = playerDim(R.dimen.vs_8),
                    ),
                )
                .then(tapModifier)
                .padding(
                    start = playerDim(R.dimen.vs_12),
                    end = playerDim(R.dimen.vs_12),
                    top = playerDim(R.dimen.vs_10),
                    bottom = playerDim(R.dimen.vs_10),
                ),
            verticalArrangement = Arrangement.spacedBy(playerDim(R.dimen.vs_5)),
        ) {
        if (landscape) {
            Row(horizontalArrangement = Arrangement.spacedBy(playerDim(R.dimen.vs_30))) {
                Column(verticalArrangement = Arrangement.spacedBy(playerDim(R.dimen.vs_5))) {
                    state.infoOsdLeft.forEach { OsdLine(it) }
                }
                Column(verticalArrangement = Arrangement.spacedBy(playerDim(R.dimen.vs_5))) {
                    state.infoOsdRight.forEach { OsdLine(it) }
                }
            }
        } else {
            state.infoOsdLeft.forEach { OsdLine(it) }
            state.infoOsdRight.forEach { OsdLine(it) }
        }
        if (state.infoOsdFooter.isNotEmpty()) {
            OsdLine(state.infoOsdFooter)
        }
        }
    }
}

@Composable
private fun OsdLine(text: String) {
    val wrapUrl = text.startsWith(stringResource(R.string.osd_play_url) + " ")
    Text(
        text = text,
        color = overlayTextColor(),
        fontSize = playerTextSize(R.dimen.ts_18),
        maxLines = if (wrapUrl) Int.MAX_VALUE else 1,
        overflow = if (wrapUrl) TextOverflow.Visible else TextOverflow.Ellipsis,
    )
}
