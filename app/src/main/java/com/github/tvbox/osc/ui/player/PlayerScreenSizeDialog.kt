package com.github.tvbox.osc.ui.player

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.unit.dp
import com.github.tvbox.osc.ui.components.AVBoxAlertDialog
import com.github.tvbox.osc.ui.components.LocalSheetDismiss

/**
 * 3.23：屏幕尺寸弹窗，照昏黄截图——标题「屏幕尺寸」、
 * 自动适应屏幕开关、固定尺寸单选（25/30/50/75%）、
 * 右下「取消」。点选/拨开关立即存 KV 生效；点单选同时关
 * 自动适应并关弹窗。详情片名行右边按钮与播放设置行共用。
 */
@Composable
fun PlayerScreenSizeDialog(onDismiss: () -> Unit) {
    AVBoxAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("屏幕尺寸") },
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "自动适应屏幕",
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.weight(1f),
                    )
                    Switch(
                        checked = PlayerScreenSize.auto,
                        onCheckedChange = { PlayerScreenSize.updateAuto(it) },
                    )
                }
                Spacer(Modifier.height(12.dp))
                Text(
                    text = "固定尺寸",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                PlayerScreenSize.PERCENTS.forEach { percent ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .alpha(if (PlayerScreenSize.auto) 0.45f else 1f)
                            .clickable {
                                PlayerScreenSize.updateAuto(false)
                                PlayerScreenSize.updatePercent(percent)
                                onDismiss()
                            }
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(
                            selected = !PlayerScreenSize.auto &&
                                PlayerScreenSize.percent == percent,
                            onClick = {
                                PlayerScreenSize.updateAuto(false)
                                PlayerScreenSize.updatePercent(percent)
                                onDismiss()
                            },
                        )
                        Text(
                            text = "屏幕 $percent%",
                            style = MaterialTheme.typography.bodyLarge,
                        )
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            val dismiss = LocalSheetDismiss.current
            TextButton(onClick = { dismiss() }) {
                Text("取消")
            }
        },
    )
}
