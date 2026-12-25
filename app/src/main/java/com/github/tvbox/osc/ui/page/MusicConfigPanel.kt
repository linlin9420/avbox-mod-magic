package com.github.tvbox.osc.ui.page

import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.material3.Checkbox
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.fongmi.android.tv.music.MusicFreeImport
import com.github.tvbox.osc.R
import com.github.tvbox.osc.music.MusicRepository
import com.github.tvbox.osc.music.MusicScriptParser
import com.github.tvbox.osc.music.MusicFreeScriptProbe
import com.github.tvbox.osc.music.MusicSourceKind
import com.github.tvbox.osc.music.MusicSource
import com.github.tvbox.osc.music.MusicStore
import com.github.tvbox.osc.music.MusicSubscriptions
import com.github.tvbox.osc.player.ui.findActivityOrNull
import com.github.tvbox.osc.ui.components.SettingsCard
import com.github.tvbox.osc.ui.components.SettingsCardPosition
import com.github.tvbox.osc.ui.components.SettingsRow
import com.github.tvbox.osc.ui.components.SettingsSwitch
import com.github.tvbox.osc.util.LOG
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit
import java.util.zip.ZipInputStream

/**
 * 音乐源管理（P1）。
 *
 * 三个动作：
 *  1. 导入音源脚本（洛雪 / MusicFree 自动识别）—— 本地文件 / 粘贴内容 / 链接
 *     （唯一的导入入口；链接与粘贴 MF 插件都从这里走，不再单列入口）
 *  2. 启用停用、删除
 *  3. 点一行 = 激活该源 → 退出配置页即进音乐界面
 *
 * 设计原则（对照 2.68 之前的教训）：
 *  - 脚本全文存 KV，不依赖下载，导入成功必定还在
 *  - 每一行都显示"名字 + 版本 + 作者"，用户能分清哪个是哪个
 *  - 脚本为空的行标红提示，而不是静默变成"搜不到"
 *  - 只有"启用且脚本在"的源能激活
 */
@Composable
fun MusicConfigPanel() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val sources by MusicStore.sources.collectAsState()
    val activeId by MusicStore.activeSourceId.collectAsState()

    var addOpen by remember { mutableStateOf(false) }
    var confirmClearOpen by remember { mutableStateOf(false) }
    var checking by remember { mutableStateOf(false) }
    // 源 id -> 自检结果文字
    var healthMap by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    // 本地文件选择器：就地注册，任意宿主 Activity 都能打开（原来要求 ConfigManageActivity，
    // 从 🎵 音乐页进音源管理时打不开）。
    val launchMusicFiles = rememberMusicImportManyLauncher()

    val enabledCount = sources.count { it.enabled && !it.codeMissing }

    fun toast(text: String) {
        Toast.makeText(context, text, Toast.LENGTH_SHORT).show()
    }

    fun report(results: List<MusicStore.ImportResult>) {
        if (results.isEmpty()) return
        val added = results.count { it is MusicStore.ImportResult.Added }
        val updated = results.count { it is MusicStore.ImportResult.Updated }
        val dup = results.count { it is MusicStore.ImportResult.Duplicated }
        val bad = results.filterIsInstance<MusicStore.ImportResult.Invalid>()

        val parts = ArrayList<String>(3)
        if (added > 0) parts.add("新增 $added")
        if (updated > 0) parts.add("补全 $updated")
        if (dup > 0) parts.add("已存在 $dup")
        if (bad.isNotEmpty()) parts.add("失败 ${bad.size}")

        toast(if (parts.isEmpty()) "没有可导入的内容" else parts.joinToString("，"))

        bad.firstOrNull()?.let { LOG.i("music-import-reject: " + it.reason) }

        // 新加的源顺手测一次：测下来不能用的关开关（见 testNewSources）。
        testNewSources(scope, results, ::toast)
    }

    /**
     * 一键自检：逐个源真加载一遍脚本，报告平台和音质。
     *
     * 这是排查「导入成功但搜不到歌」的关键工具——
     * 能明确区分「脚本加载失败」和「脚本活着但搜不到」。
     */
    fun checkAll() {
        if (checking) return
        checking = true
        healthMap = emptyMap()
        scope.launch {
            val result = HashMap<String, String>()
            val list = MusicStore.searchable()
            withContext(Dispatchers.IO) {
                for (src in list) {
                    val text = probeSourceHealth(src)
                    synchronized(result) { result[src.id] = text }
                }
            }
            healthMap = result
            checking = false
            val ok = result.values.count { it.startsWith("✓") }
            toast("自检完成：$ok/${list.size} 个可用")
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 32.dp),
        verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(12.dp),
    ) {
        item {
            SettingsCard(SettingsCardPosition.SINGLE) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 64.dp)
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .clickable { addOpen = true },
                    ) {
                        Text(
                            text = "音乐源",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = if (sources.isEmpty()) {
                                "还没有音源，点这里导入音源脚本"
                            } else {
                                "共 ${sources.size} 个 · 可用 $enabledCount 个"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 4.dp),
                        )
                    }
                    SettingsSwitch(
                        checked = activeId.isNotEmpty(),
                        onCheckedChange = { on ->
                            if (on) {
                                val target = sources.firstOrNull { it.enabled }
                                if (target == null) {
                                    toast("先启用一个音源")
                                } else {
                                    MusicStore.setActive(target.id)
                                }
                            } else {
                                MusicStore.clearActive()
                            }
                        },
                    )
                }
                if (sources.isNotEmpty()) {
                    SettingsRow(
                        title = "自检全部音源",
                        subtitle = "逐个加载脚本，看平台和音质（排查搜不到歌）",
                        enabled = !checking,
                        valueText = if (checking) "检测中…" else "开始",
                        onClick = { checkAll() },
                    )
                }
                if (sources.isNotEmpty()) {
                    SettingsRow(
                        title = "清空全部音源",
                        subtitle = "会同时退出音乐模式",
                        valueText = "清空",
                        onClick = { confirmClearOpen = true },
                    )
                }
            }
        }

        if (sources.isEmpty()) {
            item {
                Surface(
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(
                            text = "导入一个洛雪音源脚本，壳子就会变成音乐播放器",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = "推荐先试：星海音乐源 / 聚合API接口 / 轻量音源",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }

        items(items = sources, key = { it.id }) { source ->
            MusicSourceRow(
                source = source,
                active = source.id == activeId,
                health = healthMap[source.id].orEmpty(),
                onActivate = {
                    when {
                        source.codeMissing -> toast("脚本为空，请重新导入")
                        !source.enabled -> toast("先启用这个源")
                        else -> {
                            MusicStore.setActive(source.id)
                            toast("已切换：退出配置页进入音乐界面")
                            context.findActivityOrNull()?.finish()
                        }
                    }
                },
                onToggle = { enabled ->
                    MusicStore.setEnabled(source.id, enabled)
                    if (enabled && MusicStore.isMusicMode && !source.codeMissing) {
                        MusicStore.setActive(source.id)
                    }
                },
                onRemove = {
                    MusicStore.remove(source.id)
                    toast("已删除")
                },
            )
        }
    }

    if (addOpen) {
        MusicImportDialog(
            onDismiss = { addOpen = false },
            onPickFiles = { kind ->
                // 批量选：19 个脚本一次框完，不用点 19 次
                launchMusicFiles { items ->
                    val all = ArrayList<Triple<String, String, String>>()
                    for ((name, text, fileUrl) in items) {
                        // 一个文件 = 一个源，不切分（2.21 修正：splitScripts 的 globalThis
                        // 判据会把一份脚本切成碎片——墨澜 8 处 globalThis.lx 被切成 8 条；
                        // 夫子根本没有切分函数）。来源统一记文件名。
                        all.add(Triple(name, text, fileUrl))
                    }
                    // 2.25：导入时就把站源的完整下载地址存进 sourceUrl（文件名带站 id 或名字对上站条目时），长按直接出地址
                    report(importWithLxRetry(completeLocalImportUrls(all, kind, null), kind))
                }
            },
            onPaste = { text, kind ->
                addOpen = false
                report(importWithLxRetry(splitScripts(text), kind))
            },
            onFetchUrl = { raw, kind ->
                scope.launch {
                    val result = runCatching { withContext(Dispatchers.IO) { fetchScripts(raw) } }
                    result.fold(
                        onSuccess = { items -> report(importWithLxRetry(items, kind)) },
                        onFailure = { th ->
                            LOG.e("music-import-url-failed: " + th.message)
                            toast("下载失败：" + (th.message ?: th.javaClass.simpleName))
                        },
                    )
                }
            },
        )
    }

    if (confirmClearOpen) {
        AlertDialog(
            onDismissRequest = { confirmClearOpen = false },
            title = { Text("清空全部音源") },
            text = { Text("将删除 ${sources.size} 个音源并退出音乐模式，此操作不可撤销。") },
            confirmButton = {
                TextButton(onClick = {
                    MusicStore.removeAll()
                    confirmClearOpen = false
                    toast("已清空")
                }) { Text("清空") }
            },
            dismissButton = {
                TextButton(onClick = { confirmClearOpen = false }) { Text("取消") }
            },
        )
    }

}

// wencore 接线：粘贴 MusicFree 插件代码的对话框（走 MusicFreeImport 校验后入库）。
@Composable
private fun MusicFreePasteDialog(
    onDismiss: () -> Unit,
    onSubmit: (String) -> Unit,
) {
    var text by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("粘贴 MusicFree 插件代码") },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                label = { Text("插件代码（.js）") },
                minLines = 6,
                maxLines = 12,
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = {
            TextButton(
                onClick = { if (text.isNotBlank()) onSubmit(text) },
                enabled = text.isNotBlank(),
            ) { Text("导入") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        },
    )
}

// ==================================================================== 行

@Composable
private fun MusicSourceRow(
    source: MusicSource,
    active: Boolean,
    health: String,
    onActivate: () -> Unit,
    onToggle: (Boolean) -> Unit,
    onRemove: () -> Unit,
) {
    val errorColor = MaterialTheme.colorScheme.error
    val broken = source.codeMissing

    Surface(
        shape = MaterialTheme.shapes.large,
        color = if (active) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainerLow
        },
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onActivate),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = source.name,
                        style = MaterialTheme.typography.bodyLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (active) {
                        Spacer(Modifier.size(6.dp))
                        Box(modifier = Modifier.size(6.dp)) {
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(6.dp),
                            ) {}
                        }
                    }
                }
                val subtitle = when {
                    health.isNotBlank() -> health
                    broken -> "脚本为空，请重新导入"
                    source.subtitle.isNotBlank() -> source.subtitle
                    else -> "洛雪音源"
                }
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = when {
                        broken -> errorColor
                        health.startsWith("✓") -> MaterialTheme.colorScheme.primary
                        health.isNotBlank() -> errorColor
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Icon(
                painter = painterResource(R.drawable.ic_delete),
                contentDescription = "删除",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .size(40.dp)
                    .clickable(onClick = onRemove)
                    .padding(10.dp),
            )
            SettingsSwitch(
                checked = source.enabled,
                onCheckedChange = onToggle,
            )
        }
    }
}

// ==================================================================== 导入弹窗

@Composable
internal fun MusicImportDialog(
    title: String = "导入音乐源",
    onDismiss: () -> Unit,
    onPickFiles: (MusicSourceKind?) -> Unit,
    onPaste: (String, MusicSourceKind?) -> Unit,
    onFetchUrl: (String, MusicSourceKind?) -> Unit,
) {
    var pasteOpen by remember { mutableStateOf(false) }
    var urlOpen by remember { mutableStateOf(false) }
    var text by remember { mutableStateOf("") }
    var kind by remember { mutableStateOf<MusicSourceKind?>(null) }

    if (pasteOpen) {
        val count = remember(text) { if (text.isBlank()) 0 else splitScripts(text).size }
        AlertDialog(
            onDismissRequest = { pasteOpen = false },
            title = { Text("粘贴脚本内容") },
            text = {
                Column {
                    MusicKindSelector(kind) { kind = it }
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = text,
                        onValueChange = { text = it },
                        label = { Text("脚本内容") },
                        minLines = 6,
                        maxLines = 12,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (count > 0) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = "识别到 $count 个脚本",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = { if (text.isNotBlank()) onPaste(text, kind) },
                    enabled = text.isNotBlank(),
                ) { Text("导入") }
            },
            dismissButton = {
                TextButton(onClick = { pasteOpen = false }) { Text("取消") }
            },
        )
        return
    }

    // 链接导入：下载到的全文同样走自动识别（onFetchUrl 内 importWithLxRetry）。
    if (urlOpen) {
        MusicUrlImportDialog(
            onDismiss = { urlOpen = false },
            onSubmit = { raw, urlKind ->
                urlOpen = false
                onFetchUrl(raw, urlKind)
            },
        )
        return
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(10.dp)) {
                MusicKindSelector(kind) { kind = it }
                Text(
                    text = "支持洛雪自定义音源（含 globalThis.lx）与 MusicFree 插件。混淆过的洛雪脚本自动识别不出来时会按洛雪再试一次；还不行再手动选种类。导入后会自动识别名字、版本、作者。",
                    style = MaterialTheme.typography.bodyMedium,
                )
                FilledTonalButton(
                    onClick = { onPickFiles(kind) },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("选择本地 .js 文件") }
                FilledTonalButton(
                    onClick = { urlOpen = true },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("从链接导入") }
                FilledTonalButton(
                    onClick = { pasteOpen = true },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("粘贴脚本内容") }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("关闭") }
        },
    )
}

@Composable
private fun MusicKindSelector(
    selected: MusicSourceKind?,
    onSelect: (MusicSourceKind?) -> Unit,
) {
    com.github.tvbox.osc.ui.components.CapsuleSegmentedButton(
        options = listOf(
            com.github.tvbox.osc.ui.components.SegmentOption(
                label = "自动识别",
                value = null,
            ),
            com.github.tvbox.osc.ui.components.SegmentOption(
                label = "洛雪",
                value = MusicSourceKind.LX,
            ),
            com.github.tvbox.osc.ui.components.SegmentOption(
                label = "MusicFree",
                value = MusicSourceKind.MUSIC_FREE,
            ),
        ),
        selectedValue = selected,
        onOptionSelected = onSelect,
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun MusicUrlImportDialog(
    onDismiss: () -> Unit,
    onSubmit: (String, MusicSourceKind?) -> Unit,
) {
    var text by remember { mutableStateOf("") }
    var kind by remember { mutableStateOf<MusicSourceKind?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("从链接导入") },
        text = {
            Column {
                MusicKindSelector(kind) { kind = it }
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    label = { Text("脚本直链（http/https）") },
                    singleLine = false,
                    maxLines = 4,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "多个链接可用换行分隔",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { if (text.isNotBlank()) onSubmit(text, kind) },
                enabled = text.isNotBlank(),
            ) { Text("下载并导入") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        },
    )
}

// ==================================================================== 工具

/**
 * 本地 / 粘贴 / 链接导入的统一入口：先按所选种类（默认自动识别）调 importMany，
 * 自动识别下仍失败的项再以强制洛雪（forcedKind=LX）重试一次——混淆过的洛雪脚本
 * （如 globalThis['\x6c\x78']，字面量里没有 globalThis.lx）自动识别判非法，
 * 但强制种类能直接注册；去重 / 同名替换 / 激活平移全部复用 importMany。
 * 已手动选种类的不再重试（用户已定种类，失败就是真的不对）。
 * 重试只针对“可能是混淆洛雪”的失败项：嗅探认可是洛雪（@name/musicUrl），
 * 或既无 MF 特征也无网页特征；MF 缺方法 / 网页已有明确原因，不重试
 * （否则缺方法的 MF 插件会被硬存成洛雪源）。
 * 文件级：MusicConfigPanel 与 MusicSourceManagePage 两处共用。
 */
/**
 * 导入项 = 三元组（显示名，脚本全文，来源）。
 *
 * 来源：链接导入是下载链接，订阅导入是订阅地址，本地导入是文件名，
 * 粘贴导入没有来源（空串，显示时再从 @update_url 兜底）。
 * 旧版 Pair（名，脚本）已全部换成 Triple，见 importMany / fetchScripts /
 * splitScripts / extractMusicItems。
 */
internal fun importWithLxRetry(items: List<Triple<String, String, String>>, kind: MusicSourceKind?): List<MusicStore.ImportResult> {
    val first = MusicStore.importMany(items, kind)
    if (kind != null) return first
    val failedIndices = ArrayList<Int>()
    for (i in items.indices) {
        if (first.getOrNull(i) !is MusicStore.ImportResult.Invalid) continue
        val code = items[i].second
        val sniff = MusicFreeImport.sniffKind(code)
        val retryable = sniff == MusicFreeImport.Kind.LX ||
            (sniff == MusicFreeImport.Kind.UNKNOWN && !MusicFreeScriptProbe.looksMusicFree(code))
        if (retryable) failedIndices.add(i)
    }
    if (failedIndices.isEmpty()) return first
    val retry = MusicStore.importMany(failedIndices.map { items[it] }, MusicSourceKind.LX)
    val merged = first.toMutableList()
    for ((retryIndex, i) in failedIndices.withIndex()) {
        merged[i] = retry[retryIndex]
    }
    return merged
}

/**
 * 把粘贴进来的多份脚本切开（只用于粘贴路径；文件导入不切分，一个文件 = 一个源）。
 *
 * 切点只认真实脚本边界——每份脚本自带的 @name 头（2.21 修正）：
 * globalThis.lx 在脚本体内反复出现，不是边界。旧判据（24 字内含 "lx" 就切）
 * 会把一份脚本切成碎片：墨澜聚合一份 127kB 脚本含 8 处 globalThis.lx，
 * 被切成 8 条（#1–#8），一次导入就“新增 8”；切出来的块全是碎片（首块约
 * 330 字符就被截断），没有一块是完整脚本。豆包 f600412fe0.js 含 7 处，
 * 旧判据切出 2 条。两个“8”撞在一起才误判成按平台拆分。
 *
 * 每块必须自带 @name 头（MusicScriptParser.parseMeta 能读出非空名才算
 * 一个新脚本）；@name 头之前的文字（无名脚本的前导部分）并进下一块。
 * 只有一份时原样返回；没有 @name 头的整段也原样返回。
 */
internal fun splitScripts(text: String): List<Triple<String, String, String>> {
    val trimmed = text.trim().replace("\r\n", "\n").replace('\r', '\n')
    if (trimmed.isEmpty()) return emptyList()

    fun nameOf(chunk: String): String = MusicScriptParser.parseMeta(chunk).displayName

    // 逐行找 @name 头：@name 必须是注释行（/*! … */ 或 // …）里注释内容的
    // 第一个词；再往上走到注释块开头（/*! 行或连续 // 行的第一行），切点就落在那里。
    val lines = trimmed.lines()
    val lineStarts = IntArray(lines.size)
    var pos = 0
    for (i in lines.indices) {
        lineStarts[i] = pos
        pos += lines[i].length + 1
    }

    fun isCommentLine(line: String): Boolean {
        val t = line.trimStart()
        return t.startsWith("//") || t.startsWith("/*") || t.startsWith("*")
    }

    fun headerValue(line: String): String {
        val t = line.trimStart()
        val content = when {
            t.startsWith("//") -> t.removePrefix("//")
            t.startsWith("/*") -> t.removePrefix("/*")
            t.startsWith("*") -> t.removePrefix("*")
            else -> return ""
        }.trimStart()
        if (!content.startsWith("@name")) return ""
        return content.removePrefix("@name").trim()
            .removePrefix(":").trim().trimEnd(',', ';')
    }

    val starts = ArrayList<Int>()
    for (i in lines.indices) {
        if (headerValue(lines[i]).isEmpty()) continue
        var top = i
        while (top > 0) {
            val prev = lines[top - 1]
            if (prev.isBlank() || isCommentLine(prev)) top-- else break
        }
        val start = lineStarts[top]
        if (starts.isEmpty() || start > starts.last()) starts.add(start)
    }

    if (starts.size <= 1) {
        return listOf(Triple(nameOf(trimmed), trimmed, ""))
    }

    val chunks = ArrayList<Triple<String, String, String>>(starts.size)
    for (i in starts.indices) {
        val start = starts[i]
        val end = if (i + 1 < starts.size) starts[i + 1] else trimmed.length
        val chunk = trimmed.substring(start, end).trim()
        if (chunk.isEmpty()) continue
        chunks.add(Triple(nameOf(chunk), chunk, ""))
    }
    // 首块在第一个 @name 头之前、又读不出 @name：不是独立脚本，并进下一块（名字留下一块的）。
    if (chunks.size >= 2 && MusicScriptParser.parseMeta(chunks[0].second).name.isBlank()) {
        val merged = (chunks[0].second + "\n\n" + chunks[1].second).trim()
        chunks[1] = Triple(chunks[1].first, merged, "")
        chunks.removeAt(0)
    }
    return chunks.ifEmpty { listOf(Triple(nameOf(trimmed), trimmed, "")) }
}


/**
 * 检测站 / 脚本下载共用的 OkHttp 客户端（2.26）。
 * HttpURLConnection 在 Mike 手机到 anhe-player.loc.cc 的链路上 2.25 仍只进 2 个
 * （120 秒读超时 + 4 次重试也没用），说明不是单纯慢，是连接被重置/限流；
 * OkHttp 对代理、重定向、连接复用的处理更稳。超时与 2.25 保持一致：
 * 连接 15 秒、读 120 秒、写 15 秒。
 */
private val stationHttpClient: OkHttpClient by lazy {
    OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .retryOnConnectionFailure(true)
        .build()
}

/** 阻塞下载脚本全文（调用方负责放到 IO 线程）；ConfigManagePage 的音乐导入共用 */
internal fun fetchScripts(raw: String): List<Triple<String, String, String>> {
    val urls = raw.split('\n', '\r')
        .map { it.trim() }
        .filter { it.startsWith("http://") || it.startsWith("https://") }
    if (urls.isEmpty()) throw IllegalArgumentException("没有有效链接")

    val results = ArrayList<Triple<String, String, String>>(urls.size)
    var lastError: Throwable? = null
    for (url in urls) {
        // 慢网重试三次（2.25）：单条脚本 10–60KB，60 秒读超时在 Mike 手机到
        // anhe-player.loc.cc 的慢抖网上仍不够（2.24 体检 12 个导入失败全是这条路）；
        // 读超时 120 秒 + 共 4 次尝试，瞬时抖动也有机会成功。
        // 2.26：下载改用 OkHttp（见 stationHttpClient），HttpURLConnection 在这条
        // 链路上 2.25 仍只进 2 个，怀疑连接被重置/限流。
        // 逐条顺序下载，不并发冲（体检 autoImportFromStation 本来就是逐条 await）。
        for (attempt in 0 until 4) {
            try {
                val request = Request.Builder()
                    .url(url)
                    .header(
                        "User-Agent",
                        "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 " +
                            "(KHTML, like Gecko) Chrome/120.0 Mobile Safari/537.36",
                    )
                    .build()
                stationHttpClient.newCall(request).execute().use { response ->
                    val code = response.code
                    if (code !in 200..299) throw IllegalStateException("HTTP $code")
                    val body = response.body.string()
                    if (body.isBlank()) throw IllegalStateException("内容为空")
                    val fileName = url.substringAfterLast('/').substringBefore('?').substringBefore('#')
                    val itemName = if (fileName.contains(".plugin.", ignoreCase = true)) fileName
                        else MusicScriptParser.parseMeta(body).displayName
                    // 来源就是这个下载链接，长按音源时显示
                    results.add(Triple(itemName, body, url))
                }
                break
            } catch (th: Throwable) {
                lastError = th
                LOG.e(
                    "music-fetch-failed " + url + " : attempt ${attempt + 1}/4: " +
                        downloadFailureKind(th) + "（" + (th.message ?: th.javaClass.simpleName) + "）",
                )
                if (attempt < 3) {
                    try { Thread.sleep(1000) } catch (_: InterruptedException) { /* ignore */ }
                }
            }
        }
    }
    if (results.isEmpty()) {
        throw lastError ?: IllegalStateException("下载失败")
    }
    return results
}

/**
 * 下载失败原因分类（2.25，写进悬浮日志；2.26 汇总里也直接显示）：超时 / HTTP 码 /
 * 域名解析失败 / 连接失败 / 连接被重置 / SSL 握手失败 / 其他。
 * Mike 手机上 2.24 体检 12 个导入失败，悬浮日志只记了 th.message，看不出是超时
 * 还是站方报错；分类后一眼就能区分。2.26 补“连接被重置”：OkHttp 下连接中途被
 * 重置常以 SocketException（Connection reset）或 IOException
 *（unexpected end of stream / broken pipe）的面貌出现，之前会被归进“其他”。
 */
private fun downloadFailureKind(th: Throwable): String {
    return when (th) {
        is java.net.SocketTimeoutException -> "超时"
        is java.net.UnknownHostException -> "域名解析失败"
        is java.net.ConnectException -> "连接失败"
        is javax.net.ssl.SSLException -> "SSL 握手失败"
        is java.net.SocketException -> {
            val m = th.message.orEmpty()
            if (m.contains("reset", ignoreCase = true) || m.contains("ECONNRESET") ||
                m.contains("broken pipe", ignoreCase = true)
            ) "连接被重置" else "连接失败"
        }
        is java.io.IOException -> {
            val m = th.message.orEmpty()
            if (m.contains("reset", ignoreCase = true) || m.contains("ECONNRESET") ||
                m.contains("unexpected end of stream", ignoreCase = true) ||
                m.contains("broken pipe", ignoreCase = true)
            ) "连接被重置" else (th.message ?: "下载失败")
        }
        is IllegalStateException -> {
            val m = Regex("HTTP (\\d{3})").find(th.message.orEmpty())
            if (m != null) "HTTP " + m.groupValues[1] else (th.message ?: "失败")
        }
        else -> th.message ?: th.javaClass.simpleName
    }
}

/**
 * 本地音源文件选择器（宿主无关）：在任意 Activity 里都能打开系统文件选择，
 * 一次选多个 .js（或内含多个 .js 的 .zip），读回文本后回调。
 *
 * 之前三处都写死 `context.findActivityOrNull() as? ConfigManageActivity`，
 * 再调 `host.launchMusicImportMany`——从 🎵 音乐页（MainActivity 宿主）进音源管理
 * 时 cast 为 null，直接弹“无法打开文件选择”，选择器根本没打开。
 * 这里用 rememberLauncherForActivityResult 就地注册，不再要求特定宿主；
 * 读文件 / 解 zip 的逻辑与 ConfigManageActivity.launchMusicImportMany 逐字一致
 * （一次多选、zip 按条目拆 .js，一个文件 = 一个源，不切分；粘贴路径才由 splitScripts 按 @name 头切）。
 * MusicConfigPanel 与 ConfigManagePage 的音乐导入共用。
 */
@Composable
internal fun rememberMusicImportManyLauncher(): ((List<Triple<String, String, String>>) -> Unit) -> Unit {
    val context = LocalContext.current
    var pendingResult by remember { mutableStateOf<((List<Triple<String, String, String>>) -> Unit)?>(null) }
    val launcher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments(),
    ) { uris ->
        val onResult = pendingResult
        pendingResult = null
        if (uris.isNullOrEmpty() || onResult == null) return@rememberLauncherForActivityResult
        Thread {
            val items = ArrayList<Triple<String, String, String>>()
            val failures = ArrayList<String>()
            val resolver = context.contentResolver
            for (uri in uris) {
                runCatching {
                    val name = queryMusicDisplayName(resolver, uri)
                        ?: uri.lastPathSegment?.substringAfterLast('/')
                        ?: "music"
                    val bytes = resolver.openInputStream(uri)?.use { it.readBytes() }
                        ?: throw IllegalStateException("empty file")
                    val extracted = extractMusicItems(name, bytes)
                    if (extracted.isEmpty()) throw IllegalStateException("zip 里没有 .js：" + name)
                    items.addAll(extracted)
                }.onFailure { th ->
                    LOG.e("ConfigManage-music-import-many", th)
                    failures.add(th.message ?: th.javaClass.simpleName)
                }
            }
            Handler(Looper.getMainLooper()).post {
                if (items.isEmpty()) {
                    Toast.makeText(
                        context,
                        "一个文件都没读成功" + if (failures.isNotEmpty()) "：" + failures.first() else "",
                        Toast.LENGTH_LONG,
                    ).show()
                } else {
                    onResult(items)
                }
            }
        }.start()
    }
    return { onResult ->
        pendingResult = onResult
        try {
            launcher.launch(
                arrayOf(
                    "application/javascript",
                    "application/zip",
                    "text/*",
                    "application/octet-stream",
                    "*/*",
                ),
            )
        } catch (th: Throwable) {
            pendingResult = null
            LOG.e("ConfigManage-music-import-many", th)
            Toast.makeText(
                context,
                context.getString(
                    R.string.config_pick_local_launch_failed,
                    th.message ?: th.javaClass.simpleName,
                ),
                Toast.LENGTH_LONG,
            ).show()
        }
    }
}

private fun queryMusicDisplayName(resolver: ContentResolver, uri: Uri): String? =
    resolver.query(uri, null, null, null, null)?.use { cursor ->
        val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
        if (index >= 0 && cursor.moveToFirst()) cursor.getString(index) else null
    }

/**
 * 音乐源文件解包：.zip 按文件名后缀或 PK magic（0x50 0x4B）识别，ZipInputStream 逐条目读 UTF-8 文本，
 * 只取 .js 条目；条目名带目录前缀的取最后一段。非 zip 原样当单个 .js 文本返回。
 * 与 ConfigManageActivity.extractMusicItems 同一套逻辑。
 */
internal fun extractMusicItems(fileName: String, bytes: ByteArray): List<Triple<String, String, String>> {
    val isZip = fileName.endsWith(".zip", ignoreCase = true) ||
        (bytes.size >= 2 && bytes[0] == 0x50.toByte() && bytes[1] == 0x4B.toByte())
    if (!isZip) return listOf(Triple(fileName, bytes.toString(Charsets.UTF_8), fileName))
    val out = ArrayList<Triple<String, String, String>>()
    ZipInputStream(bytes.inputStream()).use { zin ->
        var entry = zin.nextEntry
        while (entry != null) {
            if (!entry.isDirectory) {
                val entryName = entry.name.substringAfterLast('/')
                val text = zin.readBytes().toString(Charsets.UTF_8)
                if (entryName.lowercase().endsWith(".js") && text.isNotBlank()) {
                    // zip 里每条的来源就是条目文件名
                    out.add(Triple(entryName, text, entryName))
                }
            }
            entry = zin.nextEntry
        }
    }
    return out
}


/**
 * 单个源的健康探测（阻塞调用，调用方放 IO 线程）：真加载一遍脚本，报告平台和音质。
 * MusicConfigPanel 的自检和新版源管理页的“体检”共用。
 */
internal fun probeSourceHealth(src: MusicSource): String {
    return try {
        if (src.kind == MusicSourceKind.MUSIC_FREE) {
            if (!MusicStore.musicFreeEnabled.value) {
                val plat = MusicFreeScriptProbe.guessPlatform(src.code)
                val platName = com.github.tvbox.osc.music.MusicPlatformNames.properName(plat)
                    ?: plat.ifBlank { src.name }
                "插件[" + platName + "] 未启用（开关关闭）"
            } else {
                val host = com.github.tvbox.osc.music.MusicFreeHost.obtain(src)
                // 插件启动是异步的，这里等一下
                var waited = 0
                while (!host.isReady && host.lastError.isBlank() && waited < 8_000) {
                    Thread.sleep(50)
                    waited += 50
                }
                when {
                    !host.isReady -> "加载失败：" + host.lastError.ifBlank { "超时" }
                    host.supportedMethods.isEmpty() -> "已加载，但没导出方法"
                    else -> "✓ 插件[" + host.platform.ifBlank { "?" } + "] " +
                        host.supportedMethods.joinToString("/")
                }
            }
        } else {
            val rt = com.github.tvbox.osc.music.LxRuntime.obtain(src)
            when {
                rt == null -> "加载失败(null)"
                !rt.isReady -> "加载失败：" + rt.lastError.ifBlank { "未知" }
                rt.sourcePlatforms.isEmpty() -> "已加载，但没声明平台"
                else -> "✓ 洛雪 " + rt.sourcePlatforms.joinToString("/") +
                    " · " + rt.qualityMap.entries.joinToString(" ") {
                        it.key + ":" + it.value.joinToString(",")
                    }
            }
        }
    } catch (th: Throwable) {
        "异常：" + (th.message ?: th.javaClass.simpleName)
    }
}

/**
 * 本地体检探针是否“完全不可用”（2.23）：脚本加载失败 / 加载后无平台无方法 / 探针异常。
 * 开关关闭（“未启用”）不算——只是没开，不删；“✓ …”开头是可用，不删。
 * 2.24：这个判断只用来决定“关开关”，不再用来删源——删源只认站方明确判 unavailable。
 */
private fun isProbeUnusable(text: String): Boolean {
    if (text.startsWith("✓")) return false
    if (text.contains("未启用")) return false
    return true
}

/**
 * 新导入源的可用性测试：导入成功后顺手测一次（2.36：5 大平台逐个测），测下来
 * 不能用的把开关关掉并告诉用户；测完把每个平台能不能用写进 KV
 * （music_health_<源 id>），音乐首页立刻只显示能用的平台。
 *
 * 只测新加的（Added/Updated）；每平台搜“周杰伦”一页、8 秒封顶，平台之间顺序测、
 * 多源并行，跑在后台不卡界面；失败不影响已导入的其它源。关开关走现有的
 * MusicStore.setEnabled，不另起一套。注意：这是一次性测试＋关开关，和长期健康账
 * （体检/检测站）是两回事，别混成一套逻辑。
 */
internal fun testNewSources(
    scope: kotlinx.coroutines.CoroutineScope,
    results: List<MusicStore.ImportResult>,
    toast: (String) -> Unit,
) {
    val added = results.mapNotNull { result ->
        when (result) {
            is MusicStore.ImportResult.Added -> result.source
            is MusicStore.ImportResult.Updated -> result.source
            else -> null
        }
    }
    if (added.isEmpty()) return
    scope.launch {
        val dead = withContext(Dispatchers.IO) {
            added.map { src -> async { src to MusicRepository.testSourcePlatforms(src) } }
                .awaitAll()
                .onEach { (src, platforms) ->
                    // 2.36：逐个平台测完就把结果写 KV，音乐首页立刻只显示能用的平台
                    if (src.kind != MusicSourceKind.MUSIC_FREE && platforms.isNotEmpty()) {
                        com.github.tvbox.osc.util.KV.put(
                            "music_health_" + src.id,
                            platforms.entries.joinToString(",") { (k, ok) -> "$k:${if (ok) 1 else 0}" },
                        )
                    }
                }
                .filter { (_, platforms) -> platforms.values.none { it } }
                .map { it.first }
        }
        if (dead.isEmpty()) return@launch
        dead.forEach { MusicStore.setEnabled(it.id, false) }
        toast("测下来不能用，已帮你关掉：" + dead.joinToString("、") { it.name })
    }
}


// ---------------------------------------------------------------------------
// 源管理页（订阅 + 已装源）
// ---------------------------------------------------------------------------

/**
 * 音源管理（简单版）。
 *
 * 一眼能看懂：上面三个导入入口，下面是已导入列表。
 *
 *   导入音源（顺序固定：订阅 → 链接 → 本地）
 *     1. MusicFree 订阅导入：粘贴 plugins.json 订阅地址，批量添加插件
 *     2. 脚本/插件链接导入：粘贴洛雪脚本或 MusicFree 插件的下载链接
 *     3. 本地文件导入：选择本地的洛雪脚本或 MusicFree 插件文件（.js）
 *   已导入（N）：全部已导入的源在一个列表里，每行源名 + 启用开关 + 删除；
 *     无源时显示“暂无音源，请从上方导入”。
 *   右上角“体检”：逐个源真加载一遍脚本，报告平台和音质（复用 probeSourceHealth）；
 *     体检跑完自动把检测站的好源导入并覆盖本地（2.23），不用逐条点导入/更新。
 *
 * 导入成功后留在本页（列表实时更新），点左上角返回退出。
 * 后端全部复用现有逻辑：MusicStore.importMany / importScript、
 * MusicSubscriptions（订阅拉取 + 批量安装）、fetchScripts（链接下载）。
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@androidx.compose.runtime.Composable
internal fun MusicSourceManagePage(
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val sources by MusicStore.sources.collectAsState()

    var subOpen by remember { mutableStateOf(false) }
    var urlOpen by remember { mutableStateOf(false) }
    var checking by remember { mutableStateOf(false) }
    // 长按的源：不为空时弹“源位置”对话框
    var urlTarget by remember { mutableStateOf<MusicSource?>(null) }
    // 长按解析出的完整下载链接（2.24）：本地文件导入的源只存了文件名，
    // 长按时去检测站数据里按 ID 找对应的 sourceUrl/originUrl 补全；
    // null = 还没解析出 / 没有可用的下载链接
    var urlTargetResolved by remember { mutableStateOf<String?>(null) }
    // 长按链接解析是否已完成（区分“还在找”和“找完确认没有”）
    var urlTargetDone by remember { mutableStateOf(false) }
    // 源 id -> 体检结果文字
    var healthMap by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    // 批量管理（2.20）：勾选态；退出批量模式时清空
    var batchMode by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf<Set<String>>(emptySet()) }
    var confirmDeleteOpen by remember { mutableStateOf(false) }
    // 检测站推荐（2.20）：体检拉到检测站数据后才有内容；2.23 起体检后自动导入，不再逐条点
    var stationEntries by remember { mutableStateOf<List<StationEntry>>(emptyList()) }
    // 体检后“全不全”排序（2.23）：源 id -> 能用的平台数；没体检过的没有，排最后
    var healthRank by remember { mutableStateOf<Map<String, Int>>(emptyMap()) }
    // 本地文件选择器：就地注册，任意宿主 Activity 都能打开（原来要求 ConfigManageActivity，
    // 从 🎵 音乐页进音源管理时打不开）。
    val launchMusicFiles = rememberMusicImportManyLauncher()

    // 长按解析完整链接（2.24）：urlTarget 变化时解析一次。
    // 本地文件导入的源 sourceUrl 只是文件名（比如“豆包定制[聚合音源]_f600412fe0.js”），
    // 直接显示/复制它没法下载；先用已有的站数据（体检后有）按 ID/名字找对应的
    // sourceUrl/originUrl 补全，没有站数据时现拉一份再解析。
    LaunchedEffect(urlTarget) {
        val src = urlTarget ?: return@LaunchedEffect
        urlTargetResolved = null
        urlTargetDone = false
        val quick = resolveFullSourceUrl(src, stationEntries)
        if (quick != null) {
            urlTargetResolved = quick
            urlTargetDone = true
            return@LaunchedEffect
        }
        if (stationEntries.isEmpty()) {
            val st = withContext(Dispatchers.IO) { fetchStationStatus() }
            if (st != null) {
                stationEntries = st
                urlTargetResolved = resolveFullSourceUrl(src, st)
            }
        }
        urlTargetDone = true
    }

    fun toast(text: String) {
        Toast.makeText(context, text, Toast.LENGTH_SHORT).show()
    }

    fun report(results: List<MusicStore.ImportResult>) {
        if (results.isEmpty()) return
        val added = results.count { it is MusicStore.ImportResult.Added }
        val updated = results.count { it is MusicStore.ImportResult.Updated }
        val dup = results.count { it is MusicStore.ImportResult.Duplicated }
        val bad = results.filterIsInstance<MusicStore.ImportResult.Invalid>()
        val parts = ArrayList<String>(3)
        if (added > 0) parts.add("新增 $added")
        if (updated > 0) parts.add("补全 $updated")
        if (dup > 0) parts.add("已存在 $dup")
        if (bad.isNotEmpty()) parts.add("失败 ${bad.size}")
        toast(if (parts.isEmpty()) "没有可导入的内容" else parts.joinToString("，"))
        bad.firstOrNull()?.let { LOG.i("music-import-reject: " + it.reason) }

        // 新加的源顺手测一次：测下来不能用的关开关（见 testNewSources）。
        testNewSources(scope, results, ::toast)
    }

    /**
     * 体检：先拉安禾检测站（10 秒超时，失败静默回落本地）；匹配上的源用检测站 verdict，
     * 没匹配上的走本地测试。本地 0 个源时体检也跑（2.24）：不拦着，拉站数据自动导入好源。
     * 体检跑完：①只有站方明确判 unavailable 的才删（2.24；部分可用永远不删；
     * 拉不到站数据、或源不在站内时一律不自动删——慢网下站数据拉不到、本地探测
     * 也可能全失败，不能凭这个删源）；②没站方结论但本地探测说不能用的，只关开关
     * 不删（沿用以前的做法）；③检测站的好源（available / partial）后台自动导入
     * 并覆盖本地同名/同源；④已导入列表按“全不全”排（能用的平台数从多到少）。
     * 导完给汇总提示，失败的也提示。拉不到检测站数据时不自动导入。
     */
    fun checkAll() {
        if (checking) return
        // 2.24：本地 0 个源时体检也要能跑——拉检测站数据，有好源就自动导入进来；
        // 再拦着就死循环（源被删光 → 体检跑不起来 → 自动导入触发不了）。
        checking = true
        healthMap = emptyMap()
        scope.launch {
            val result = HashMap<String, String>()
            val ranks = HashMap<String, Int>()
            val list = MusicStore.searchable()
            val toDelete = ArrayList<String>()
            // 没站方结论但本地探测说不能用的：只关开关，不删（2.24）
            val toDisable = ArrayList<String>()
            val station = withContext(Dispatchers.IO) {
                // 检测站数据：拉不到 / 解析失败就静默回落本地测试，不报错打断体检
                val st = fetchStationStatus()
                for (src in list) {
                    val entry = st?.let { matchStationEntry(src, it) }
                    val text: String
                    val rank: Int
                    if (entry != null) {
                        text = stationVerdictText(entry)
                        // 2.33：体检平台 verdict 共享给音乐首页（平台 chip 的 ✓/✗）：
                        // KV 键 music_health_<sourceId>，值 "tx:1,wy:0,kw:0,kg:1,mg:0"
                        com.github.tvbox.osc.util.KV.put(
                            "music_health_" + src.id,
                            entry.platforms.joinToString(",") { (k, ok) -> "$k:${if (ok) 1 else 0}" },
                        )
                        if (entry.status == "unavailable") {
                            toDelete.add(src.id)
                            rank = -1
                        } else {
                            rank = entry.platforms.count { it.second }
                        }
                    } else {
                        // 没站方结论（拉不到站数据、或源不在站内）：一律不自动删（2.24）。
                        // 本地探测说不能用，只关开关，不删——慢网下站数据拉不到、
                        // 本地探测也可能全失败，不能凭这个删源。
                        text = probeSourceHealth(src)
                        if (isProbeUnusable(text)) {
                            toDisable.add(src.id)
                            rank = -1
                        } else if (src.kind == MusicSourceKind.LX) {
                            // 本地探测只验加载，不逐平台测；用声明的平台数作“全不全”的近似
                            val rt = com.github.tvbox.osc.music.LxRuntime.obtain(src)
                            rank = (rt?.sourcePlatforms?.size ?: 1).coerceAtLeast(1)
                        } else {
                            rank = 1
                        }
                    }
                    synchronized(result) { result[src.id] = text }
                    synchronized(ranks) { ranks[src.id] = rank }
                }
                st
            }
            // 拉到检测站数据才刷新推荐区；拉不到时保留上一次的（行里带检测时间，不会误认成新的）
            if (station != null) stationEntries = station
            // 完全不可用的直接删掉（2.23，2.24 收紧）：只有站方明确判 unavailable 的；
            // 部分可用的不动；没站方结论的（拉不到站数据、或源不在站内）一律不删，
            // 只关开关（见 toDisable）。不弹确认。先删再自动导入——删掉的坏源若检测站
            // 有好版本，自动导入会重新导进来。MusicStore.remove 会清激活态、释放运行时。
            val deletedCount = toDelete.size
            toDelete.forEach { MusicStore.remove(it) }
            // 本地探测不能用但无站方结论的，只关开关不删（2.24，沿用以前的做法）
            val disabledCount = toDisable.size
            toDisable.forEach { MusicStore.setEnabled(it, false) }
            healthMap = result
            val ok = result.values.count { it.startsWith("✓") }
            // 体检后自动导入（2.23）：只用刚拉到的这份检测站数据；拉不到就不导。
            // 在后台协程里逐条导，不卡界面；checking 保持 true 直到导完，防重复点体检。
            var autoText = ""
            var failedText = ""
            if (station != null) {
                val outcomes = autoImportFromStation(station)
                val imported = outcomes.count { it is StationImportOutcome.Imported }
                // “更新”含已是最新（Current）：12 个还好的源内容没变时会判重复，
                // 不计进来汇总就显示更新 0，和 14-2+3=15 的算式对不上（2.24 增量场景）。
                val updated = outcomes.count { it is StationImportOutcome.Updated || it is StationImportOutcome.Current }
                val failed = outcomes.filterIsInstance<StationImportOutcome.Failed>()
                val parts = ArrayList<String>()
                if (imported > 0) parts.add("自动导入 $imported 个")
                if (updated > 0) parts.add("更新 $updated 个")
                if (deletedCount > 0) parts.add("已删完全不可用 $deletedCount 个")
                if (disabledCount > 0) parts.add("已关掉 $disabledCount 个")
                if (parts.isNotEmpty()) autoText = "；" + parts.joinToString("，")
                if (failed.isNotEmpty()) {
                    // 2.26：每个失败的源后面跟上具体原因（超时 / HTTP 码 / 域名解析失败 /
                    // 连接失败 / 连接被重置），Mike 一眼就能看到是哪种错，不用再导日志
                    val detail = failed.joinToString("、") { "${it.name}（${it.reason}）" }
                    failedText = "导入失败 ${failed.size} 个：$detail"
                    LOG.e("music-station-auto-import-failed: " +
                        failed.joinToString("; ") { "${it.name}: ${it.reason}" })
                }
            } else if (disabledCount > 0) {
                // 拉不到站数据时不删源；本地探测说不能用的只关了开关，照实告诉用户
                autoText = "；已关掉 $disabledCount 个"
            }
            // 刷新“全不全”排序（2.23）：自动导入可能新增/替换了源，按最新列表重算一次；
            // 站源按实测 OK 数，本地源沿用体检时的 rank；删掉的源不在列表里，不影响显示。
            val finalRanks = HashMap<String, Int>(ranks)
            if (station != null) {
                for (src in MusicStore.sources.value) {
                    val e = matchStationEntry(src, station)
                    if (e != null && e.status != "unavailable") {
                        finalRanks[src.id] = e.platforms.count { it.second }
                    }
                }
            }
            healthRank = finalRanks
            checking = false
            toast("体检完成：$ok/${list.size} 个可用$autoText")
            if (failedText.isNotEmpty()) toast(failedText)
        }
    }

    /** 本地文件导入：直接调系统文件选择（批量选 .js），不用中间弹窗。 */
    fun pickLocalFiles() {
        launchMusicFiles { items ->
            val all = ArrayList<Triple<String, String, String>>()
            for ((name, text, fileUrl) in items) {
                // 一个文件 = 一个源，不切分（2.21 修正：见 MusicConfigPanel 文件导入处）。
                all.add(Triple(name, text, fileUrl))
            }
            // 2.25：导入时就把站源的完整下载地址存进 sourceUrl（文件名带站 id 或名字对上站条目时），长按直接出地址，不用事后再去站数据里找
            report(importWithLxRetry(completeLocalImportUrls(all, null, stationEntries), null))
        }
    }

    /** 导出（2.20）：清单写成 JSON 文件，调系统分享发出去（只含来源链接，不含脚本全文）。 */
    fun exportSources() {
        if (sources.isEmpty()) {
            toast("还没有音源，先从上方导入")
            return
        }
        runCatching {
            val json = buildSourcesExportJson(sources)
            val date = SimpleDateFormat("yyyyMMdd", Locale.getDefault()).format(Date())
            val file = File(
                context.getExternalFilesDir(null)
                    ?: throw IllegalStateException("拿不到存储目录"),
                "avbox-music-sources-$date.json",
            )
            file.writeText(json)
            val uri = FileProvider.getUriForFile(
                context,
                context.packageName + ".fileprovider",
                file,
            )
            val share = Intent(Intent.ACTION_SEND).apply {
                type = "application/json"
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(Intent.createChooser(share, "导出音源"))
        }.onFailure { th ->
            LOG.e("music-export-failed: " + th.message)
            toast("导出失败：" + (th.message ?: th.javaClass.simpleName))
        }
    }

    // 体检后按“全不全”排（2.23）：能用的平台数从多到少；没体检过的排最后；
    // 同数保持原有顺序（sortedWith 是稳定排序）。只改展示顺序，不改仓库顺序。
    val displaySources = remember(sources, healthRank) {
        sources.sortedWith(compareByDescending { healthRank[it.id] ?: Int.MIN_VALUE })
    }

    androidx.compose.material3.Scaffold(
        topBar = {
            androidx.compose.material3.TopAppBar(
                title = { Text("音源管理") },
                navigationIcon = {
                    androidx.compose.material3.IconButton(onClick = {
                        // 批量模式下返回先退出批量（清空勾选），再按一次才退出本页
                        if (batchMode) {
                            batchMode = false
                            selected = emptySet()
                        } else {
                            onDismiss()
                        }
                    }) {
                        Icon(
                            androidx.compose.material.icons.Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "返回",
                        )
                    }
                },
                actions = {
                    TextButton(onClick = { checkAll() }, enabled = !checking) {
                        Text(if (checking) "检测中…" else "体检")
                    }
                    TextButton(onClick = { exportSources() }) {
                        Text("导出")
                    }
                    TextButton(onClick = {
                        if (batchMode) {
                            batchMode = false
                            selected = emptySet()
                        } else {
                            batchMode = true
                        }
                    }) {
                        Text(if (batchMode) "取消" else "批量")
                    }
                },
            )
        },
        // 批量管理底栏（2.20）：只在批量模式下出现
        bottomBar = {
            if (batchMode) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        TextButton(onClick = { selected = sources.map { it.id }.toSet() }) {
                            Text("全选")
                        }
                        TextButton(onClick = {
                            val all = sources.map { it.id }.toSet()
                            selected = all - selected
                        }) {
                            Text("反选")
                        }
                        Spacer(Modifier.weight(1f))
                        Text(
                            text = "已选 ${selected.size} 个",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.size(8.dp))
                        FilledTonalButton(
                            onClick = { if (selected.isNotEmpty()) confirmDeleteOpen = true },
                            enabled = selected.isNotEmpty(),
                        ) {
                            Text("删除")
                        }
                    }
                }
            }
        },
    ) { inner ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(inner),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 40.dp),
            verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(10.dp),
        ) {
            item { SourceSectionHeader("导入音源") }
            // 顺序固定：订阅 → 链接 → 本地
            item {
                ImportEntryRow(
                    icon = R.drawable.ic_subscribe_add,
                    title = "MusicFree 订阅导入",
                    subtitle = "粘贴 plugins.json 订阅地址，批量添加插件",
                    onClick = { subOpen = true },
                )
            }
            item {
                ImportEntryRow(
                    icon = R.drawable.ic_web_source,
                    title = "脚本/插件链接导入",
                    subtitle = "粘贴洛雪脚本或 MusicFree 插件的下载链接",
                    onClick = { urlOpen = true },
                )
            }
            item {
                ImportEntryRow(
                    icon = R.drawable.ic_folder_open,
                    title = "本地文件导入",
                    subtitle = "选择本地的洛雪脚本或 MusicFree 插件文件（.js）",
                    onClick = { pickLocalFiles() },
                )
            }

            item { SourceSectionHeader("已导入（${sources.size}）") }
            if (sources.isEmpty()) {
                item { SourceEmptyHint("暂无音源，请从上方导入") }
            } else {
                items(displaySources, key = { it.id }) { src ->
                    val health = healthMap[src.id].orEmpty()
                    InstalledSourceRow(
                        name = src.name,
                        version = src.version,
                        subtitle = if (health.isNotBlank()) health else src.subtitle,
                        enabled = src.enabled,
                        onToggle = { MusicStore.setEnabled(src.id, !src.enabled) },
                        onDelete = {
                            MusicStore.remove(src.id)
                            toast("已删除")
                        },
                        onLongClick = {
                            if (!batchMode) {
                                urlTarget = src
                                urlTargetResolved = null
                                urlTargetDone = false
                            }
                        },
                        // 批量模式：行首变勾选框，开关和删除隐藏，点行切换勾选
                        checked = if (batchMode) src.id in selected else null,
                        onCheckedChange = {
                            selected = if (src.id in selected) selected - src.id else selected + src.id
                        },
                    )
                }
            }

            // 检测站推荐（2.20）：体检拉到数据后才出现；只列可用/部分可用。
            // 2.23：体检跑完已自动导入并覆盖本地，这里只展示，不再逐条点导入/更新。
            // 推荐区也按“全不全”排：可用的在前，部分可用的按 OK 平台数从多到少；同数保原序。
            val recommend = stationEntries.filter {
                it.id.isNotBlank() && (it.status == "available" || it.status == "partial")
            }.sortedWith(
                compareBy<StationEntry> { if (it.status == "available") 0 else 1 }
                    .thenByDescending { it.platforms.count { p -> p.second } }
            )
            if (recommend.isNotEmpty()) {
                item { SourceSectionHeader("检测站推荐（已自动导入）") }
                items(recommend, key = { it.id }) { entry ->
                    StationRecommendRow(entry = entry)
                }
            }
        }
    }

    if (subOpen) {
        MusicSubscribeDialog(
            onDismiss = { subOpen = false },
            onImported = { results ->
                subOpen = false
                report(results)
            },
        )
    }

    if (urlOpen) {
        MusicUrlImportDialog(
            onDismiss = { urlOpen = false },
            onSubmit = { raw, kind ->
                urlOpen = false
                scope.launch {
                    val result = runCatching { withContext(Dispatchers.IO) { fetchScripts(raw) } }
                    result.fold(
                        onSuccess = { items -> report(importWithLxRetry(items, kind)) },
                        onFailure = { th ->
                            LOG.e("music-import-url-failed: " + th.message)
                            toast("下载失败：" + (th.message ?: th.javaClass.simpleName))
                        },
                    )
                }
            },
        )
    }

    // 长按音源弹“源位置”：标题是源名，内容是完整下载链接，复制 / 取消。
    // 2.24：显示和复制的必须是完整可用的全 URL（比如豆包定制
    // https://anhe-player.loc.cc/sources/f600412fe0.js），不是文件名；
    // 本地文件导入的源没有存 URL 时现去检测站数据里补全，实在没有也不给文件名。
    if (urlTarget != null) {
        val src = urlTarget!!
        val resolved = urlTargetResolved
        AlertDialog(
            onDismissRequest = { urlTarget = null },
            title = { Text(src.name) },
            text = {
                when {
                    resolved != null -> Text("源位置：" + resolved)
                    !urlTargetDone -> Text("正在查找下载链接…")
                    else -> Text("本地文件，无下载链接")
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val url = urlTargetResolved ?: return@TextButton
                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        cm.setPrimaryClip(ClipData.newPlainText(src.name, url))
                        toast("已复制")
                        urlTarget = null
                    },
                    enabled = resolved != null,
                ) { Text("复制") }
            },
            dismissButton = {
                TextButton(onClick = { urlTarget = null }) { Text("取消") }
            },
        )
    }

    // 批量删除确认（2.20）：走单删同一条路 MusicStore.remove（清激活态 + 释放运行时）
    if (confirmDeleteOpen) {
        val ids = selected.intersect(sources.map { it.id }.toSet()).toList()
        AlertDialog(
            onDismissRequest = { confirmDeleteOpen = false },
            title = { Text("删除选中的音源") },
            text = { Text("确定删除选中的 ${ids.size} 个音源？此操作不可撤销。") },
            confirmButton = {
                TextButton(onClick = {
                    confirmDeleteOpen = false
                    ids.forEach { MusicStore.remove(it) }
                    selected = emptySet()
                    batchMode = false
                    toast("已删除 ${ids.size} 个音源")
                }) { Text("删除") }
            },
            dismissButton = {
                TextButton(onClick = { confirmDeleteOpen = false }) { Text("取消") }
            },
        )
    }
}

/**
 * 长按音源时显示的来源。
 *
 * 优先用导入时记的 sourceUrl（链接 / 订阅地址 / 文件名）；
 * 老源没有这个字段时，从脚本头 @update_url 兜底；再没有就显示“未知来源”，
 * 不留空、不崩。
 */
private fun sourceUrlDisplay(src: MusicSource): String {
    val stored = src.sourceUrl.trim()
    // 字面 "null" 当空处理（2.25）：旧导入可能把 null 存成字符串，显示/复制出来就是 "null"，Mike 已实拍确认这是错误
    if (stored.isNotBlank() && !stored.equals("null", ignoreCase = true)) return stored
    val update = MusicScriptParser.parseUpdateUrl(src.code)
    if (update.isNotBlank()) return update
    return "未知来源"
}

/**
 * 长按要显示/复制的完整下载链接（2.24；2.25 加文件名嵌站 id 匹配 + 字面 "null" 防护）。
 *
 * 优先用导入时记的 sourceUrl（链接 / 订阅 / 站内导入记的是完整 URL；2.25 起本地文件
 * 导入时站源也直接记完整 URL）；本地文件导入的 sourceUrl 只是文件名（比如
 * “豆包定制[聚合音源]_f600412fe0.js”），直接复制它没法下载——按文件名里嵌的站 id
 * （_650f22588d.js）或 ID/名字去检测站数据里找对应的 sourceUrl/originUrl 补全
 * （比如豆包定制应为 https://anhe-player.loc.cc/sources/f600412fe0.js，
 * Hello World 应为 https://anhe-player.loc.cc/sources/650f22588d.js）；
 * 再没有就从脚本头 @update_url 兜底；实在没有返回 null（调用方显示“无下载链接”，
 * 不复制文件名，绝不显示 "null"）。
 */
private fun resolveFullSourceUrl(src: MusicSource, station: List<StationEntry>?): String? {
    // 字面 "null" 当空处理（2.25）：旧导入可能把 null 存成字符串，直接返回它长按就显示 "null"
    val stored = src.sourceUrl.trim().takeUnless { it.equals("null", ignoreCase = true) }.orEmpty()
    if (stored.startsWith("http://", ignoreCase = true) || stored.startsWith("https://", ignoreCase = true)) {
        return stored
    }
    if (station != null) {
        val entry = matchStationEntry(src, station)
        if (entry != null) {
            val url = stationDownloadUrl(entry)
            if (url.isNotBlank()) return url
        }
    }
    val update = MusicScriptParser.parseUpdateUrl(src.code).trim()
    if (update.startsWith("http://", ignoreCase = true) || update.startsWith("https://", ignoreCase = true)) {
        return update
    }
    return null
}

/**
 * 导出清单 JSON（2.20）：只含名字 / 种类 / 版本 / 作者 / 来源链接 / 启用状态，
 * 不含脚本全文——文件小，拿着来源链接就能重新导入。
 */
private fun buildSourcesExportJson(sources: List<MusicSource>): String {
    val array = JSONArray()
    for (src in sources) {
        val obj = JSONObject()
        obj.put("name", src.name)
        obj.put("kind", if (src.kind == MusicSourceKind.MUSIC_FREE) "MusicFree" else "洛雪")
        obj.put("version", src.version)
        obj.put("author", src.author)
        obj.put("enabled", src.enabled)
        val url = sourceUrlDisplay(src)
        if (url != "未知来源") obj.put("url", url)
        array.put(obj)
    }
    val root = JSONObject()
    root.put("app", "AVBox")
    root.put("exportedAt", SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date()))
    root.put("count", sources.size)
    root.put("sources", array)
    return root.toString(2)
}

// ---------------------------------------------------------------------------
// 安禾检测站（2.20）：体检先拉公开状态 JSON，用站点的 verdict 代替本地测试。
// https://anhe-player.loc.cc/sources-status.json ，每 4 小时自动测一次。
// 拉不到 / 解析失败都静默返回 null，体检回落本地测试，不报错打断体检。
// ---------------------------------------------------------------------------

private const val ANHE_STATUS_URL = "https://anhe-player.loc.cc/sources-status.json"

/** 检测站一条源：只取体检要用的字段。 */
private data class StationEntry(
    val id: String,
    val name: String,
    val title: String,
    /** available | partial | unavailable */
    val status: String,
    /** ISO UTC，如 2026-12-07T08:15:09.086Z */
    val checkedAt: String,
    /** 已测平台：key -> 是否可用 */
    val platforms: List<Pair<String, Boolean>>,
    /** 站方给的真实下载地址（remote 条目有；站内源常为 null，导入时才拼站内地址） */
    val sourceUrl: String,
    val originUrl: String,
)

/** 拉检测站 JSON（阻塞调用，调用方放 IO 线程）：慢网也要能拉到。
 * 站方 JSON 约 240KB，10 秒读超时在慢网下必失败 → 站数据为 null → 自动导入
 * 整个跳过（2.23 在 Mike 手机上 0 导入的根因）。2.24：读超时 60 秒 + 最多 3 次
 * 重试；任何失败都静默返回 null（体检不被打断）。
 * 2.26：下载改用 OkHttp（与 fetchScripts 共用 stationHttpClient，读超时 120 秒），
 * 失败原因分类写进日志，不再只记原始 message。 */
private fun fetchStationStatus(): List<StationEntry>? {
    for (attempt in 0 until 3) {
        try {
            val request = Request.Builder()
                .url(ANHE_STATUS_URL)
                .header(
                    "User-Agent",
                    "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 " +
                        "(KHTML, like Gecko) Chrome/120.0 Mobile Safari/537.36",
                )
                .build()
            stationHttpClient.newCall(request).execute().use { response ->
                if (response.code !in 200..299) return null
                val body = response.body.string()
                return parseStationStatus(body)
            }
        } catch (th: Throwable) {
            LOG.i(
                "music-station-fetch-failed: attempt ${attempt + 1}/3: " +
                    downloadFailureKind(th) + "（" + (th.message ?: th.javaClass.simpleName) + "）",
            )
            if (attempt < 2) {
                try { Thread.sleep(1000) } catch (_: InterruptedException) { /* ignore */ }
            }
        }
    }
    return null
}

private fun parseStationStatus(body: String): List<StationEntry>? {
    return try {
        val root = JSONObject(body)
        val arr = root.optJSONArray("sources") ?: return null
        val out = ArrayList<StationEntry>(arr.length())
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val plats = ArrayList<Pair<String, Boolean>>()
            val parr = obj.optJSONArray("platforms")
            if (parr != null) {
                for (j in 0 until parr.length()) {
                    val p = parr.optJSONObject(j) ?: continue
                    if (!p.optBoolean("tested", false)) continue
                    plats.add(p.optString("key") to p.optBoolean("ok", false))
                }
            }
            out.add(
                StationEntry(
                    id = obj.optString("id"),
                    name = obj.optString("name"),
                    title = obj.optString("title"),
                    status = obj.optString("status"),
                    checkedAt = obj.optString("checkedAt"),
                    platforms = plats,
                    sourceUrl = obj.optString("sourceUrl"),
                    originUrl = obj.optString("originUrl"),
                ),
            )
        }
        out
    } catch (th: Throwable) {
        LOG.i("music-station-parse-failed: " + th.message)
        null
    }
}

/** 单个已导入源与单个检测站条目是否同一源：链接含站点 id，或名字归一化后相等/一方包含另一方。 */
private fun stationMatches(src: MusicSource, e: StationEntry): Boolean =
    stationMatchesByUrl(src, e) || stationMatchesByName(src, e)

private fun stationMatchesByUrl(src: MusicSource, e: StationEntry): Boolean {
    if (e.id.isBlank()) return false
    val urls = listOf(src.sourceUrl, MusicScriptParser.parseUpdateUrl(src.code))
        .filter { it.isNotBlank() }
    return urls.any { url -> url.contains(e.id, ignoreCase = true) }
}

private fun stationMatchesByName(src: MusicSource, e: StationEntry): Boolean {
    val mine = normalizeSourceName(src.name)
    if (mine.isEmpty()) return false
    return listOf(e.name, e.title).any { other ->
        val n = normalizeSourceName(other)
        n.isNotEmpty() && (n == mine || n.contains(mine) || mine.contains(n))
    }
}

/**
 * 从文件名里抠检测站 id（2.25）。
 *
 * 站内源文件名形如 xxx_<8~12 位 hex>.js（如 𝖧_ᥣᥣ𝗈Ԝ𝗈ᗯ_650f22588d.js → 650f22588d）；
 * remote 条目形如 xxx_remote-<slug>.js（如 全豆要_聚合音源__remote-qdy.js → remote-qdy）。
 * 这是 ASCII 码，比花体 Unicode 名字可靠——Hello World 的花体名在文件 @name 和站条目
 * 里用的码位不一样，归一化后也对不上，但文件名里嵌的 650f22588d 不会变。
 */
private fun stationIdFromFilename(fileName: String): String? {
    Regex("remote-([a-z0-9]+)", RegexOption.IGNORE_CASE).find(fileName)
        ?.groupValues?.getOrNull(1)?.takeIf { it.isNotBlank() }?.lowercase()?.let { return "remote-$it" }
    Regex("_([0-9a-f]{8,12})\\.js$", RegexOption.IGNORE_CASE).find(fileName)
        ?.groupValues?.getOrNull(1)?.takeIf { it.isNotBlank() }?.lowercase()?.let { return it }
    return null
}

/** 按站 id 拿下载地址：站数据里有就用站方给的 sourceUrl/originUrl，没有就按站内地址拼出来。 */
private fun stationDownloadUrlForId(id: String, station: List<StationEntry>?): String? {
    if (id.isBlank()) return null
    val entry = station?.firstOrNull { it.id.equals(id, ignoreCase = true) }
    if (entry != null) return stationDownloadUrl(entry).takeIf { it.isNotBlank() }
    // 站数据还没拉到时，站内源（hex id）也能直接拼出地址；remote 条目拼不出来，等站数据
    if (id.matches(Regex("[0-9a-f]{8,12}", RegexOption.IGNORE_CASE))) {
        return "https://anhe-player.loc.cc/sources/${id.lowercase()}.js"
    }
    return null
}

/** 按显示名找站条目（2.25，本地文件导入时用）：名字归一化后相等或一方包含另一方。 */
private fun matchStationEntryByName(name: String, entries: List<StationEntry>): StationEntry? {
    val mine = normalizeSourceName(name)
    if (mine.isEmpty()) return null
    return entries.firstOrNull { e ->
        listOf(e.name, e.title).any { other ->
            val n = normalizeSourceName(other)
            n.isNotEmpty() && (n == mine || n.contains(mine) || mine.contains(n))
        }
    }
}

/**
 * 已导入源 ↔ 检测站条目匹配，优先级：
 *  ① sourceUrl 里嵌的站 id（2.25）：本地文件导入的 sourceUrl 只是文件名，
 *     如 xxx_650f22588d.js，里面就带站 id，直接按 id 找，比名字可靠
 *     （花体 Unicode 名字归一化也可能对不上；子串包含也可能误撞别家 id）
 *  ② 导入源的下载链接（sourceUrl，空时用脚本头 @update_url）里含有站点的 id
 *     （如链接 https://anhe-player.loc.cc/sources/f600412fe0.js 含 f600412fe0；
 *     注意站点的 sourceUrl/originUrl 常为 null，不能只靠 URL 匹配）
 *  ③ 名字归一化（去空格、忽略大小写）后相等或一方包含另一方
 */
private fun matchStationEntry(src: MusicSource, entries: List<StationEntry>): StationEntry? {
    stationIdFromFilename(src.sourceUrl)?.let { id ->
        entries.firstOrNull { it.id.equals(id, ignoreCase = true) }?.let { return it }
    }
    for (e in entries) {
        if (stationMatchesByUrl(src, e)) return e
    }
    for (e in entries) {
        if (stationMatchesByName(src, e)) return e
    }
    return null
}

private fun normalizeSourceName(name: String): String =
    name.replace("\\s".toRegex(), "").lowercase()

/** 检测站 verdict 显示：状态 + 各平台 ok 与否 + 检测时间（本地时间）。 */
private fun stationVerdictText(e: StationEntry): String {
    val mark = when (e.status) {
        "available" -> "✓ 可用"
        "partial" -> "◐ 部分可用"
        "unavailable" -> "✗ 不可用"
        else -> "检测站：" + e.status.ifBlank { "未知" }
    }
    val plats = if (e.platforms.isEmpty()) {
        ""
    } else {
        " · " + e.platforms.joinToString(" ") { (k, ok) -> k + if (ok) "✓" else "✗" }
    }
    val at = formatCheckedAt(e.checkedAt)
    val time = if (at.isBlank()) "" else " · $at"
    return "$mark（检测站）$plats$time"
}

/** 检测站 checkedAt（ISO UTC）→ 本地时间 MM-dd HH:mm；解析失败就原样截一段。 */
private fun formatCheckedAt(iso: String): String {
    if (iso.isBlank()) return ""
    val cleaned = iso.substringBefore('.').removeSuffix("Z")
    return try {
        val parser = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US).apply {
            timeZone = java.util.TimeZone.getTimeZone("UTC")
        }
        val date = parser.parse(cleaned) ?: return iso.take(16).replace('T', ' ')
        SimpleDateFormat("MM-dd HH:mm", Locale.getDefault()).format(date)
    } catch (th: Throwable) {
        iso.take(16).replace('T', ' ')
    }
}

/** 检测站单条导入结果（2.23 体检后自动导入汇总用）。 */
private sealed class StationImportOutcome {
    data class Imported(val name: String) : StationImportOutcome()
    data class Updated(val name: String) : StationImportOutcome()
    /** 已是检测站版本，无需改动 */
    data class Current(val name: String) : StationImportOutcome()
    data class Failed(val name: String, val reason: String) : StationImportOutcome()
}

/**
 * 检测站条目的真实下载地址（2.23，修 404）：优先站方 sourceUrl/originUrl——
 * remote 条目在站内根本没有 <id>.js 文件，固定拼站内地址会 404（remote-qdy /
 * remote-xinghai 实测：站内 404，真地址在 raw.githubusercontent.com 上）；
 * 站内源的 sourceUrl 常为 null，没有才拼站内 https://anhe-player.loc.cc/sources/<id>.js。
 */
private fun stationDownloadUrl(entry: StationEntry): String {
    // 2.27：站方 sourceUrl/originUrl 不一定是完整链接——可能是字面 "null"、裸文件名或相对路径，
    // 直接拿去下载就会报“没有有效链接”（2.26 体检 14 个部分可用源全挂就是这么来的）。
    // 只有 http(s) 开头的才认，否则一律按站内地址拼（站内源 id 拼出的地址实测可用）。
    val direct = entry.sourceUrl.trim().ifBlank { entry.originUrl.trim() }
    if (direct.startsWith("http://", ignoreCase = true) ||
        direct.startsWith("https://", ignoreCase = true)
    ) return direct
    return "https://anhe-player.loc.cc/sources/${entry.id}.js"
}

/**
 * 本地文件导入时就把完整下载地址存进 sourceUrl（2.25）。
 *
 * 之前只存文件名，长按只能靠事后去检测站数据里补：站数据拉不到、或名字对不上
 * （Hello World 花体 Unicode），就显示 null/无链接——Mike 已实拍确认这是错误。
 * 现在导入时就补全：文件名里带站 id（_650f22588d.js / remote-qdy）或显示名能
 * 对上站条目的，直接写站方下载地址；站数据还没拉到时 hex id 也能直接拼出站内地址。
 * 只动洛雪脚本：MF 插件的 id 语义依赖 sourceUrl 是链接还是文件名，不能乱改；
 * 强制指定 MF 种类时也不动。
 */
private fun completeLocalImportUrls(
    items: List<Triple<String, String, String>>,
    kind: MusicSourceKind?,
    station: List<StationEntry>?,
): List<Triple<String, String, String>> {
    if (kind == MusicSourceKind.MUSIC_FREE) return items
    return items.map { (name, text, fileUrl) ->
        val completed = resolveLocalImportUrl(name, text, fileUrl, station)
        if (completed != null) Triple(name, text, completed) else Triple(name, text, fileUrl)
    }
}

private fun resolveLocalImportUrl(
    fileName: String,
    code: String,
    fileUrl: String,
    station: List<StationEntry>?,
): String? {
    val stored = fileUrl.trim()
    // 已经是完整链接就不用补；字面 "null" 当空处理，往下重新解析
    if (stored.startsWith("http://", ignoreCase = true) || stored.startsWith("https://", ignoreCase = true)) return null
    // MF 插件不动：它的 id 由 sourceUrl 是链接还是文件名决定
    if (MusicFreeImport.sniffKind(code) == MusicFreeImport.Kind.MF) return null
    // ① 文件名里嵌的站 id（最准，不依赖名字）：_650f22588d.js / remote-qdy
    stationIdFromFilename(fileName.ifBlank { stored })?.let { id ->
        stationDownloadUrlForId(id, station)?.let { return it }
    }
    // ② 显示名对上站条目（需要站数据）
    if (station != null) {
        val displayName = MusicScriptParser.parseMeta(code).displayName.ifBlank { fileName }
        matchStationEntryByName(displayName, station)?.let { entry ->
            stationDownloadUrl(entry).takeIf { it.isNotBlank() }?.let { return it }
        }
    }
    return null
}

/**
 * 检测站单条导入（2.20 一键导入，2.23 改为挂起函数供体检后自动导入调用）。
 * 走现有链接导入同一条路（fetchScripts + importWithLxRetry），不另写一套导入逻辑。
 *
 * 导入策略（只针对检测站导入，不改手动链接/本地导入）：以检测站为主，导入可覆盖本地——
 * 手机上已有同一个源（按体检匹配同一套办法认出来）时不跳过、不建重复项，直接用检测站的
 * 版本覆盖（先导新版，再删匹配到的旧本地源；激活态平移到新版）；覆盖前不弹确认。
 * 返回结果供汇总；逐条 toast 已去掉，失败由汇总提示，不静默失败。
 */
private suspend fun importFromStation(entry: StationEntry): StationImportOutcome {
    val displayName = entry.name.ifBlank { entry.title }.ifBlank { entry.id }
    if (entry.id.isBlank()) {
        return StationImportOutcome.Failed(displayName, "站点数据缺少 id")
    }
    val url = stationDownloadUrl(entry)
    val result = runCatching { withContext(Dispatchers.IO) { fetchScripts(url) } }
    return result.fold(
        onSuccess = { items ->
            // 增量场景（2.24）：导之前先记一下本地有没有同站源。
            // 有 = 这次是刷新/覆盖旧源（内容变了是替换、内容没变是已是最新），汇总记“更新”；
            // 没有 = 全新源，汇总记“新增”。这样 14-2+3=15 的算式在汇总里对得上。
            val existedBefore = MusicStore.sources.value.any { stationMatches(it, entry) }
            val imported = importWithLxRetry(items, null)
            val first = imported.firstOrNull()
            val newSource = first?.source
            if (newSource == null) {
                val reason = (first as? MusicStore.ImportResult.Invalid)?.reason ?: "导入失败"
                StationImportOutcome.Failed(displayName, reason)
            } else {
                // 覆盖本地：删掉匹配到的旧本地源（排除刚导进来的这个）；
                // 同名同内容时 import 已判重复，不用删
                val matchedOld = MusicStore.sources.value.filter {
                    it.id != newSource.id && stationMatches(it, entry)
                }
                val wasActive = matchedOld.any { it.id == MusicStore.activeSourceId.value }
                matchedOld.forEach { MusicStore.remove(it.id) }
                if (wasActive) MusicStore.setActive(newSource.id)
                when (first) {
                    // 已有旧源被刷新/替换 = 原地更新，不是全新新增（2.24 增量场景）
                    is MusicStore.ImportResult.Added ->
                        if (existedBefore) StationImportOutcome.Updated(newSource.name)
                        else StationImportOutcome.Imported(newSource.name)
                    is MusicStore.ImportResult.Updated -> StationImportOutcome.Updated(newSource.name)
                    is MusicStore.ImportResult.Duplicated -> StationImportOutcome.Current(newSource.name)
                    else ->
                        if (existedBefore) StationImportOutcome.Updated(newSource.name)
                        else StationImportOutcome.Imported(newSource.name)
                }
            }
        },
        onFailure = { th ->
            // 2.26：失败原因用分类后的 kind（超时 / HTTP 码 / 域名解析失败 / 连接失败 /
            // 连接被重置 / SSL 握手失败），汇总里直接显示，不再只写原始 message；
            // 下载失败时本地已有的源留着不动
            val reason = downloadFailureKind(th)
            LOG.e(
                "music-station-import-failed: " + displayName + " " + reason +
                    "（" + (th.message ?: th.javaClass.simpleName) + "）",
            )
            StationImportOutcome.Failed(displayName, reason)
        },
    )
}

/**
 * 体检后自动导入（2.23）：检测站的好源（available / partial）逐条导入并覆盖本地，
 * 在调用方的后台协程里跑，不卡界面。返回每条结果供汇总；失败的也如实返回，不静默跳过。
 */
private suspend fun autoImportFromStation(entries: List<StationEntry>): List<StationImportOutcome> {
    val outcomes = ArrayList<StationImportOutcome>()
    var first = true
    for (entry in entries) {
        if (entry.id.isBlank()) continue
        if (entry.status != "available" && entry.status != "partial") continue
        // 2.26：逐条之间停 500ms，避免被站方限流（2.25 的 12 个失败怀疑是限流/连接重置）
        if (!first) delay(500)
        first = false
        outcomes.add(importFromStation(entry))
    }
    return outcomes
}

/** 导入入口一行：图标 + 标题 + 副标题，整行可点。 */
@Composable
private fun ImportEntryRow(
    icon: Int,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
) {
    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.primaryContainer,
                modifier = Modifier.size(48.dp),
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.fillMaxSize(),
                ) {
                    Icon(
                        painter = painterResource(icon),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(26.dp),
                    )
                }
            }
            Spacer(Modifier.size(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/**
 * MusicFree 订阅导入弹窗：粘贴 plugins.json 订阅地址 → 拉取清单 → 勾选批量安装。
 *
 * 两步都在一个弹窗里：先输地址拉取，拉到清单后变勾选列表（默认全选），点“安装选中”批量装。
 * 拉取/安装都走 MusicSubscriptions（并发下载 + 镜像竞速），结果交给 onImported 汇报。
 */
@Composable
private fun MusicSubscribeDialog(
    onDismiss: () -> Unit,
    onImported: (List<MusicStore.ImportResult>) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var urlText by remember { mutableStateOf(MusicSubscriptions.url()) }
    var catalog by remember { mutableStateOf<MusicSubscriptions.Catalog?>(null) }
    var picked by remember { mutableStateOf<Set<String>>(emptySet()) }
    var loading by remember { mutableStateOf(false) }
    var installing by remember { mutableStateOf(false) }
    var progress by remember { mutableStateOf("") }

    fun toast(text: String) {
        Toast.makeText(context, text, Toast.LENGTH_LONG).show()
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (catalog == null) "MusicFree 订阅导入" else "选择要安装的插件") },
        text = {
            Column {
                if (loading) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 24.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        androidx.compose.material3.CircularProgressIndicator(
                            modifier = Modifier.size(26.dp),
                        )
                    }
                } else if (installing) {
                    Text(
                        text = progress.ifBlank { "安装中…" },
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(vertical = 12.dp),
                    )
                } else if (catalog == null) {
                    OutlinedTextField(
                        value = urlText,
                        onValueChange = { urlText = it },
                        label = { Text("plugins.json 订阅地址") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "粘贴 plugins.json 订阅地址，批量添加插件",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    val cat = catalog!!
                    Text(
                        text = "共 ${cat.entries.size} 个插件（默认全选）",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(8.dp))
                    Row {
                        TextButton(onClick = { picked = cat.entries.map { it.url }.toSet() }) {
                            Text("全选")
                        }
                        TextButton(onClick = { picked = emptySet() }) { Text("清空") }
                    }
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 320.dp)
                            .verticalScroll(androidx.compose.foundation.rememberScrollState()),
                    ) {
                        for (entry in cat.entries) {
                            val checked = entry.url in picked
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        picked = if (checked) picked - entry.url else picked + entry.url
                                    },
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Checkbox(
                                    checked = checked,
                                    onCheckedChange = { next ->
                                        picked = if (next) picked + entry.url else picked - entry.url
                                    },
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = entry.name,
                                        style = MaterialTheme.typography.bodyLarge,
                                    )
                                    if (entry.subtitle.isNotBlank()) {
                                        Text(
                                            text = entry.subtitle,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            if (catalog == null) {
                TextButton(
                    enabled = urlText.isNotBlank() && !loading,
                    onClick = {
                        loading = true
                        scope.launch {
                            MusicSubscriptions.setUrl(urlText)
                            val cat = MusicSubscriptions.fetch(force = true)
                            loading = false
                            if (cat.isEmpty) {
                                toast("拉取失败：没拿到插件清单，检查订阅地址或网络")
                            } else {
                                catalog = cat
                                picked = cat.entries.map { it.url }.toSet()
                            }
                        }
                    },
                ) { Text("拉取订阅") }
            } else {
                TextButton(
                    enabled = picked.isNotEmpty() && !installing,
                    onClick = {
                        val targets = catalog!!.entries.filter { it.url in picked }
                        if (targets.isEmpty()) return@TextButton
                        scope.launch {
                            installing = true
                            progress = "准备安装 ${targets.size} 个插件…"
                            val results = MusicSubscriptions.install(targets) { done, total, name ->
                                progress = if (name.isBlank()) {
                                    "完成 $done/$total"
                                } else {
                                    "下载 $name（${done + 1}/$total）"
                                }
                            }
                            installing = false
                            progress = ""
                            val okCount = results.count { it != null }
                            val failCount = results.size - okCount
                            if (okCount == 0 && failCount > 0) {
                                toast("下载失败：$failCount 个插件都取不到脚本（检查网络）")
                            } else if (failCount > 0) {
                                toast("成功 $okCount 个，失败 $failCount 个")
                            }
                            onImported(results.filterNotNull())
                        }
                    },
                ) { Text("安装 ${picked.size} 个") }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        },
    )
}

/** 分组标题 */
@androidx.compose.runtime.Composable
private fun SourceSectionHeader(title: String, actionText: String = "") {
    androidx.compose.foundation.layout.Row(
        modifier = androidx.compose.ui.Modifier.padding(top = 6.dp),
        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
    ) {
        androidx.compose.material3.Text(
            text = title,
            style = androidx.compose.material3.MaterialTheme.typography.titleSmall,
            modifier = androidx.compose.ui.Modifier.weight(1f),
        )
        if (actionText.isNotBlank()) {
            androidx.compose.material3.Text(
                text = actionText,
                style = androidx.compose.material3.MaterialTheme.typography.labelSmall,
                color = androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** 空分组提示 */
@androidx.compose.runtime.Composable
private fun SourceEmptyHint(text: String) {
    androidx.compose.material3.Text(
        text = text,
        style = androidx.compose.material3.MaterialTheme.typography.bodySmall,
        color = androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = androidx.compose.ui.Modifier.padding(start = 4.dp, top = 2.dp, bottom = 2.dp),
    )
}

/** 已装源一行：名称 + 版本 + 启用开关 + 删除；批量模式时行首变勾选框 */
@androidx.compose.runtime.Composable
private fun InstalledSourceRow(
    name: String,
    version: String,
    subtitle: String,
    enabled: Boolean,
    onToggle: () -> Unit,
    onDelete: () -> Unit,
    onLongClick: () -> Unit,
    // 批量管理（2.20）：非 null = 批量模式，行点按切换勾选，开关和删除隐藏
    checked: Boolean? = null,
    onCheckedChange: (() -> Unit)? = null,
) {
    androidx.compose.material3.Card(
        modifier = androidx.compose.ui.Modifier
            .fillMaxWidth()
            .combinedClickable(
                onClick = { if (checked != null) onCheckedChange?.invoke() },
                onLongClick = onLongClick,
            ),
    ) {
        androidx.compose.foundation.layout.Row(
            modifier = androidx.compose.ui.Modifier.padding(start = 12.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
        ) {
            if (checked != null) {
                androidx.compose.material3.Checkbox(
                    checked = checked,
                    onCheckedChange = { onCheckedChange?.invoke() },
                )
            }
            androidx.compose.foundation.layout.Column(
                modifier = androidx.compose.ui.Modifier.weight(1f),
            ) {
                androidx.compose.material3.Text(
                    text = name,
                    style = androidx.compose.material3.MaterialTheme.typography.bodyLarge,
                )
                val line = subtitle.ifBlank {
                    if (version.isBlank()) "" else version
                }
                if (line.isNotBlank()) {
                    androidx.compose.material3.Text(
                        text = line,
                        style = androidx.compose.material3.MaterialTheme.typography.labelSmall,
                        color = androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (checked == null) {
                androidx.compose.material3.Switch(
                    checked = enabled,
                    onCheckedChange = { onToggle() },
                )
                androidx.compose.material3.IconButton(onClick = onDelete) {
                    androidx.compose.material3.Icon(
                        painter = androidx.compose.ui.res.painterResource(android.R.drawable.ic_menu_delete),
                        contentDescription = "删除",
                    )
                }
            }
        }
    }
}

/** 检测站推荐一行（2.20）：名字 + 检测站 verdict；2.23 起只展示，导入由体检后自动完成，不再放逐条按钮。 */
@androidx.compose.runtime.Composable
private fun StationRecommendRow(
    entry: StationEntry,
) {
    androidx.compose.material3.Card(
        modifier = androidx.compose.ui.Modifier.fillMaxWidth(),
    ) {
        androidx.compose.foundation.layout.Column(
            modifier = androidx.compose.ui.Modifier.padding(start = 12.dp, end = 12.dp, top = 10.dp, bottom = 10.dp),
        ) {
            androidx.compose.material3.Text(
                text = entry.name.ifBlank { entry.title },
                style = androidx.compose.material3.MaterialTheme.typography.bodyLarge,
            )
            androidx.compose.material3.Text(
                text = stationVerdictText(entry),
                style = androidx.compose.material3.MaterialTheme.typography.labelSmall,
                color = androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
