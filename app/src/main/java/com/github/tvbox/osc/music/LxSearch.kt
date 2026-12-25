package com.github.tvbox.osc.music

import android.util.Base64
import com.github.tvbox.osc.util.LOG
import java.net.URLEncoder
import java.security.MessageDigest
import java.util.regex.Pattern
import javax.crypto.Cipher
import javax.crypto.spec.SecretKeySpec
import kotlin.random.Random
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject

/**
 * 洛雪音源搜歌。
 *
 * ⚠ 重要：搜歌不在洛雪脚本里。洛雪本体是「壳调平台接口搜歌，
 * 搜到后把 musicInfo 交给脚本取链」。所以这里必须自己实现各平台搜索。
 *
 * 每首歌的 MusicSong.extra 必须是**洛雪原生 musicInfo**，脚本才认得出。
 * 字段不对 = 能搜到但播不出。
 */
object LxSearch {

    private const val PAGE_SIZE = 30

    private val NOISE_SUFFIX = listOf("(伴奏)", "（伴奏）", "(DJ版)", "(Live)")

    fun search(
        runtime: LxRuntime?,
        platform: String,
        keyword: String,
        page: Int,
        sourceId: String,
        sourceName: String,
    ): MusicSearchPage {
        val platforms = runtime?.sourcePlatforms?.toList().orEmpty()
        val target = platform.ifBlank { platforms.firstOrNull() ?: "kg" }

        if (platforms.isNotEmpty() && target !in platforms) {
            LOG.i("lx-search-skip platform=" + target + " not in " + platforms.joinToString(","))
            return MusicSearchPage(emptyList(), true)
        }
        val qualities = runtime?.qualityMap?.get(target).orEmpty()

        return try {
            val songs = when (target) {
                "kg" -> searchKugou(keyword, page, qualities, sourceId, sourceName)
                "kw" -> searchKuwo(keyword, page, qualities, sourceId, sourceName)
                "mg" -> searchMigu(keyword, page, qualities, sourceId, sourceName)
                "tx" -> searchQQ(keyword, page, qualities, sourceId, sourceName)
                "wy" -> searchNetease(keyword, page, qualities, sourceId, sourceName)
                else -> emptyList()
            }
            MusicSearchPage(songs, songs.size < PAGE_SIZE)
        } catch (th: Throwable) {
            LOG.e("lx-search-failed " + target + " : " + th.message)
            MusicSearchPage(emptyList(), true)
        }
    }

    // ============================================================ 酷狗

    private fun searchKugou(
        keyword: String,
        page: Int,
        qualities: List<String>,
        sourceId: String,
        sourceName: String,
    ): List<MusicSong> {
        val url = "https://songsearch.kugou.com/song_search_v2" +
            "?keyword=" + URLEncoder.encode(keyword, "UTF-8") +
            "&page=" + page +
            "&pagesize=" + PAGE_SIZE +
            "&platform=WebFilter&userid=-1&clientver=2000&iscorrection=1&privilege_filter=0"
        val body = httpGet(url, mapOf("User-Agent" to UA_PC))
        val json = JSONObject(body)
        val lists = json.optJSONObject("data")?.optJSONArray("lists") ?: return emptyList()

        val songs = ArrayList<MusicSong>(lists.length())
        val seen = HashSet<String>()
        for (i in 0 until lists.length()) {
            val item = lists.optJSONObject(i) ?: continue
            val audioId = item.optString("Audioid")
            val hash = item.optString("FileHash")
            if (audioId.isEmpty() || hash.isEmpty()) continue
            if (!seen.add(audioId)) continue

            val extra = JSONObject()
            extra.put("songmid", audioId)
            extra.put("songId", audioId)
            extra.put("audioId", audioId)
            extra.put("id", audioId)
            extra.put("hash", hash)
            extra.put("strMediaMid", item.optString("FileHash"))
            extra.put("source", "kg")
            extra.put("name", item.optString("SongName"))
            extra.put("singer", item.optString("SingerName"))
            extra.put("albumName", item.optString("AlbumName"))
            extra.put("albumId", item.optString("AlbumID"))
            extra.put("interval", item.optString("Duration"))
            extra.put("img", item.optString("Image"))

            // 分档 hash 表：脚本取链时按音质取对应 hash，缺了就播不出
            val types = JSONArray()
            val typesMap = JSONObject()
            fun addType(type: String, h: String) {
                if (h.isEmpty()) return
                types.put(type)
                typesMap.put(type, h)
            }
            addType("128k", hash)
            addType("320k", item.optString("HQFileHash"))
            addType("flac", item.optString("SQFileHash"))
            addType("flac24bit", item.optString("ResFileHash"))
            extra.put("types", types)
            extra.put("_types", typesMap)

            songs.add(
                MusicSong(
                    id = audioId,
                    title = clean(item.optString("SongName")),
                    artist = item.optString("SingerName"),
                    album = item.optString("AlbumName"),
                    artwork = item.optString("Image").replace("/{size}/", "/400/"),
                    durationSec = item.optInt("Duration", 0),
                    platform = "kg",
                    sourceId = sourceId,
                    sourceName = sourceName,
                    qualities = qualities,
                    extra = extra,
                ),
            )
        }
        return songs
    }

    // ============================================================ 酷我
    //
    // 2.39：对标夫子 LxKwSearch（洛雪 kw/musicSearch.js 新参数）。
    // 新接口返回标准 JSON（不用 fixKuwoJson 修引号），pn 是页码不是偏移；
    // N_MINFO 按 bitrate 解析真实档位：4000→flac24bit、2000→flac、320→320k、128→128k。
    // 沙箱实测 2026-12-10：搜「海阔天空」TOTAL 3485，3 条带 DURATION 秒、DC_TARGETID、web_albumpic_short。

    private fun searchKuwo(
        keyword: String,
        page: Int,
        qualities: List<String>,
        sourceId: String,
        sourceName: String,
    ): List<MusicSong> {
        val url = "http://search.kuwo.cn/r.s" +
            "?client=kt&all=" + URLEncoder.encode(keyword, "UTF-8") +
            "&pn=" + (page - 1) + "&rn=" + PAGE_SIZE +
            "&uid=794762570&ver=kwplayer_ar_9.2.2.1" +
            "&vipver=1&show_copyright_off=1&newver=1&ft=music&cluster=0&strategy=2012" +
            "&encoding=utf8&rformat=json&vermerge=1&mobi=1&issubtitle=1"
        val body = httpGet(url, mapOf("User-Agent" to UA_PC))
        // 新接口是标准 JSON；老接口的裸引号问题万一回来，用 fixKuwoJson 兜底
        val json = runCatching { JSONObject(body) }.getOrElse { JSONObject(fixKuwoJson(body)) }
        if (json.optString("TOTAL") != "0" && json.optString("SHOW") == "0") return emptyList()
        val list = json.optJSONArray("abslist") ?: return emptyList()

        val songs = ArrayList<MusicSong>(list.length())
        val seen = HashSet<String>()
        for (i in 0 until list.length()) {
            val item = list.optJSONObject(i) ?: continue
            val rid = item.optString("MUSICRID").replace("MUSIC_", "")
            if (rid.isEmpty() || !seen.add(rid)) continue

            val minfo = item.optString("N_MINFO")
            // N_MINFO 段：level:xx,bitrate:2000,format:flac,size:31.36Mb;...
            val (types, sizes) = parseKuwoMinfo(minfo)

            val extra = JSONObject()
            extra.put("songmid", rid)
            extra.put("songId", rid)
            extra.put("rid", rid)
            extra.put("id", rid)
            extra.put("source", "kw")
            extra.put("name", item.optString("SONGNAME"))
            extra.put("singer", item.optString("ARTIST"))
            extra.put("albumName", item.optString("ALBUM"))
            extra.put("albumId", item.optString("ALBUMID"))
            extra.put("DC_TARGETID", item.optString("DC_TARGETID"))
            extra.put("_qualitys", minfo)
            putTypes(extra, types, sizes)

            songs.add(
                MusicSong(
                    id = rid,
                    title = clean(item.optString("SONGNAME")),
                    artist = clean(item.optString("ARTIST")),
                    album = clean(item.optString("ALBUM")),
                    artwork = item.optString("web_albumpic_short")
                        .takeIf { it.isNotBlank() }
                        ?.let { "https://img2.kuwo.cn/star/albumcover/" + it.replace("120/", "500/") }
                        .orEmpty(),
                    durationSec = item.optInt("DURATION", 0),
                    platform = "kw",
                    sourceId = sourceId,
                    sourceName = sourceName,
                    // 真实档位；解析不到就退回脚本声明档位，别把歌丢了
                    qualities = types.ifEmpty { qualities },
                    extra = extra,
                ),
            )
        }
        return songs
    }

    /** 解析 N_MINFO，返回（档位高→低，档位大小串）。只认 4000/2000/320/128 四档（夫子口径）。 */
    private fun parseKuwoMinfo(minfo: String): Pair<List<String>, List<String>> {
        val pairs = ArrayList<Pair<String, String>>()
        if (minfo.isBlank()) return Pair(emptyList(), emptyList())
        for (segment in minfo.split(";")) {
            val m = KUWO_MINFO.matcher(segment)
            if (!m.find()) continue
            val type = when (m.group(2)) {
                "4000" -> "flac24bit"
                "2000" -> "flac"
                "320" -> "320k"
                "128" -> "128k"
                else -> continue
            }
            if (pairs.any { it.first == type }) continue
            pairs.add(type to m.group(4).orEmpty())
        }
        val sorted = pairs.sortedBy { qualityRank(it.first) }
        return Pair(sorted.map { it.first }, sorted.map { it.second })
    }

    private val KUWO_MINFO =
        Pattern.compile("level:(\\w+),bitrate:(\\d+),format:(\\w+),size:([\\w.]+)")

    /** 酷我老接口返回单引号 JSON，转标准格式 */
    private fun fixKuwoJson(raw: String): String {
        var out = raw.trim()
        // 单引号 -> 双引号
        out = out.replace('\'', '"')
        // 裸 key 加引号：key: -> "key":
        val keyPattern = Pattern.compile("([{,]\\s*)([A-Za-z_][A-Za-z0-9_]*)\\s*:")
        out = keyPattern.matcher(out).replaceAll("$1\"$2\":")
        // 去掉尾随逗号：,} / ,]
        val trailPattern = Pattern.compile(",(\\s*[}\\]]])")
        out = trailPattern.matcher(out).replaceAll("$1")
        // ------------------------------------------------------------------
        // 下面这条是酷我能搜到歌但解析必挂的真正原因。
        //
        // 酷我 API 的 MINFO 字段把二级 JSON 直接塞进字符串值里，而且不转义引号：
        //   "MINFO":"level:ff,"bitrate":2000,"format":flac,"size":23.47Mb;..."
        // 标准 JSON 解析器读到第一个内层 " 就认为字符串结束，
        // 于是报 Unterminated object at character 518（长度随返回内容变化）。
        //
        // 原版洛雪客户端能播，是因为它的脚本用宽松解析；我们走 org.json，
        // 必须先把这些内层引号转成单引号（值本身只拿来显示，不参与取链）。
        // ------------------------------------------------------------------
        out = escapeQuotesInsideField(out, "MINFO")
        out = escapeQuotesInsideField(out, "FORMATS")
        return out
    }

    /**
     * 把某个字段值内部的裸双引号替换成单引号。
     *
     * 只处理 field 之后的那一段字符串值，不动结构上的引号。
     * 例：  "MINFO":"level:ff,"bitrate":2000"   ->   "MINFO":"level:ff,'bitrate':2000"
     */
    private fun escapeQuotesInsideField(json: String, field: String): String {
        val marker = "\"" + field + "\":\""
        var searchFrom = 0
        val sb = StringBuilder(json.length + 64)
        var last = 0
        while (true) {
            val start = json.indexOf(marker, searchFrom)
            if (start < 0) break
            val valueStart = start + marker.length
            // 找到这个值真正的结束引号：后面紧跟 , 或 } 或 ] 的那个
            var i = valueStart
            var end = -1
            while (i < json.length) {
                val c = json[i]
                if (c == '\\') {
                    i += 2
                    continue
                }
                if (c == '"') {
                    val next = json.getOrNull(i + 1)
                    if (next == ',' || next == '}' || next == ']') {
                        end = i
                        break
                    }
                }
                i++
            }
            if (end < 0) break
            sb.append(json, last, valueStart)
            sb.append(json.substring(valueStart, end).replace('"', '\''))
            last = end
            searchFrom = end
        }
        if (last == 0) return json
        sb.append(json, last, json.length)
        return sb.toString()
    }

    // ============================================================ 咪咕
    //
    // 2.39：对标夫子 LxMgSearch（洛雪 mg/musicSearch.js v3 接口）。
    // 签名在请求头：sign = MD5(关键词 + 盐A + "yyapp2" + 盐B + 设备号 + 时间戳毫秒)。
    // 返回 songResultData.resultList 是嵌套数组，双层展开、按 copyrightId 去重；
    // 成功码是字符串 "000000"。duration 是秒。
    // 沙箱实测 2026-12-10：搜「海阔天空」code 000000，totalCount 237，
    // 5 组嵌套，duration 239 秒，audioFormats 带 PQ/HQ/SQ/ZQ24 四档。

    private fun searchMigu(
        keyword: String,
        page: Int,
        qualities: List<String>,
        sourceId: String,
        sourceName: String,
    ): List<MusicSong> {
        val timestamp = System.currentTimeMillis().toString()
        val sign = md5Hex(keyword + MG_SIGN_SALT_A + MG_SIGN_APP + MG_SIGN_SALT_B + MG_DEVICE_ID + timestamp)
        val url = "https://jadeite.migu.cn/music_search/v3/search/searchAll" +
            "?isCorrect=0&isCopyright=1&searchSwitch=" + MG_SEARCH_SWITCH_ENCODED +
            "&pageSize=" + PAGE_SIZE + "&text=" + URLEncoder.encode(keyword, "UTF-8") +
            "&pageNo=" + page + "&sort=0&sid=USS"
        val body = httpGet(
            url,
            mapOf(
                "uiVersion" to MG_UI_VERSION,
                "deviceId" to MG_DEVICE_ID,
                "timestamp" to timestamp,
                "sign" to sign,
                "channel" to MG_CHANNEL,
                "User-Agent" to MG_UA,
            ),
        )
        val json = JSONObject(body)
        if (json.optString("code") != "000000") return emptyList()
        val songResultData = json.optJSONObject("songResultData") ?: return emptyList()
        val resultList = songResultData.optJSONArray("resultList") ?: return emptyList()

        val songs = ArrayList<MusicSong>(resultList.length())
        val seen = HashSet<String>()
        for (g in 0 until resultList.length()) {
            // v3 是嵌套数组（每组多个候选）；老接口是平铺对象，两种都接
            val group = resultList.opt(g) ?: continue
            val items: List<JSONObject> = when (group) {
                is JSONArray -> (0 until group.length()).mapNotNull { group.optJSONObject(it) }
                is JSONObject -> listOf(group)
                else -> continue
            }
            for (item in items) {
                val songId = item.optString("songId")
                val copyrightId = item.optString("copyrightId")
                if (songId.isEmpty() || copyrightId.isEmpty() || !seen.add(copyrightId)) continue

                val singers = item.optJSONArray("singerList")
                val singerNames = buildList {
                    if (singers != null) {
                        for (s in 0 until singers.length()) {
                            singers.optJSONObject(s)?.optString("name")
                                ?.takeIf { it.isNotBlank() }?.let { add(it) }
                        }
                    }
                }.joinToString("、")

                // audioFormats：PQ→128k、HQ→320k、SQ→flac、ZQ24→flac24bit
                val types = ArrayList<String>()
                val sizes = ArrayList<String>()
                val formats = item.optJSONArray("audioFormats")
                if (formats != null) {
                    for (f in 0 until formats.length()) {
                        val fmt = formats.optJSONObject(f) ?: continue
                        val type = when (fmt.optString("formatType")) {
                            "PQ" -> "128k"
                            "HQ" -> "320k"
                            "SQ" -> "flac"
                            "ZQ24" -> "flac24bit"
                            else -> continue
                        }
                        if (types.contains(type)) continue
                        var size = fmt.optLong("asize", 0)
                        if (size == 0L) size = fmt.optLong("isize", 0)
                        types.add(type)
                        sizes.add(sizeFormat(size))
                    }
                }
                val ordered = types.zip(sizes).sortedBy { qualityRank(it.first) }
                val orderedTypes = ordered.map { it.first }
                val orderedSizes = ordered.map { it.second }

                val artwork = firstNonEmpty(
                    item.optString("img3"),
                    item.optString("img2"),
                    item.optString("img1"),
                ).let { if (it.isNotBlank() && !it.startsWith("http")) "http://d.musicapp.migu.cn" + it else it }

                val extra = JSONObject()
                extra.put("songmid", songId)
                extra.put("songId", songId)
                extra.put("copyrightId", copyrightId)
                extra.put("id", copyrightId)
                extra.put("source", "mg")
                extra.put("name", item.optString("name"))
                extra.put("singer", singerNames)
                extra.put("albumName", item.optString("album"))
                extra.put("albumId", item.optString("albumId"))
                extra.put("lrcUrl", item.optString("lrcUrl"))
                putTypes(extra, orderedTypes, orderedSizes)

                songs.add(
                    MusicSong(
                        id = copyrightId,
                        title = clean(item.optString("name")),
                        artist = clean(singerNames),
                        album = clean(item.optString("album")),
                        artwork = artwork,
                        durationSec = item.optInt("duration", 0),
                        platform = "mg",
                        sourceId = sourceId,
                        sourceName = sourceName,
                        qualities = orderedTypes.ifEmpty { qualities },
                        extra = extra,
                    ),
                )
            }
        }
        return songs
    }

    // ============================================================ QQ
    //
    // 2.39：对标夫子 LxTxSearch（洛雪 tx/musicSearch.js + tx/utils/crypto.js 的 zzcSign）。
    // zzc 是纯变换签名（SHA1 后按固定下标表抽字 + 固定字节表 XOR 后 Base64 去符号），无密钥；
    // 请求体 comm 里的登录令牌恒为空串（匿名搜索），字段顺序与洛雪一致（签名是对整串算的）。
    // 命门字段 strMediaMid（file.media_mid）必须带走，缺它的条目直接丢弃。
    // 沙箱实测 2026-12-10：搜「海阔天空」code 0，total 984，5 条带 media_mid、interval 秒、
    // size_128mp3/size_320mp3/size_flac 真实档位大小。

    private fun searchQQ(
        keyword: String,
        page: Int,
        qualities: List<String>,
        sourceId: String,
        sourceName: String,
    ): List<MusicSong> {
        val body = buildTxBody(keyword, page, PAGE_SIZE)
        val url = TX_SEARCH_URL + "?sign=" + zzcSign(body)
        val resp = httpPost(
            url,
            body,
            "application/json; charset=utf-8",
            mapOf("User-Agent" to TX_UA),
        )
        val json = JSONObject(resp)
        if (json.optInt("code", -1) != 0) return emptyList()
        val svc = json.optJSONObject("music.search.SearchCgiService")
            ?: json.optJSONObject("req") ?: return emptyList()
        if (svc.optInt("code", -1) != 0) return emptyList()
        val list = svc.optJSONObject("data")?.optJSONObject("body")
            ?.optJSONObject("song")?.optJSONArray("list") ?: return emptyList()

        val songs = ArrayList<MusicSong>(list.length())
        val seen = HashSet<String>()
        for (i in 0 until list.length()) {
            val item = list.optJSONObject(i) ?: continue
            val mid = item.optString("mid")
            if (mid.isEmpty() || !seen.add(mid)) continue
            // 命门字段：缺 strMediaMid 的条目取不了链，直接丢
            val file = item.optJSONObject("file") ?: JSONObject()
            val strMediaMid = file.optString("media_mid")
            if (strMediaMid.isEmpty()) continue

            val singers = item.optJSONArray("singer")
            var firstSingerMid = ""
            val singerNames = buildList {
                if (singers != null) {
                    for (s in 0 until singers.length()) {
                        val sg = singers.optJSONObject(s) ?: continue
                        sg.optString("name").takeIf { it.isNotBlank() }?.let { add(it) }
                        if (firstSingerMid.isEmpty()) firstSingerMid = sg.optString("mid")
                    }
                }
            }.joinToString("、")

            val album = item.optJSONObject("album")
            val albumMid = album?.optString("mid").orEmpty()
            val artwork = if (albumMid.isBlank() || albumMid == "空") {
                if (firstSingerMid.isNotBlank()) {
                    "https://y.gtimg.cn/music/photo_new/T001R500x500M000" + firstSingerMid + ".jpg"
                } else {
                    ""
                }
            } else {
                "https://y.gtimg.cn/music/photo_new/T002R500x500M000" + albumMid + ".jpg"
            }

            // 真实档位：按文件大小判定（0 = 该档没有）
            val types = ArrayList<String>()
            val sizes = ArrayList<String>()
            fun addType(type: String, size: Long) {
                if (size == 0L) return
                types.add(type)
                sizes.add(sizeFormat(size))
            }
            addType("128k", file.optLong("size_128mp3", 0))
            addType("320k", file.optLong("size_320mp3", 0))
            addType("flac", file.optLong("size_flac", 0))
            addType("flac24bit", file.optLong("size_hires", 0))
            val ordered = types.zip(sizes).sortedBy { qualityRank(it.first) }
            val orderedTypes = ordered.map { it.first }
            val orderedSizes = ordered.map { it.second }

            val extra = JSONObject()
            extra.put("songmid", mid)
            extra.put("songId", item.opt("id")?.toString().orEmpty())
            extra.put("id", mid)
            extra.put("source", "tx")
            extra.put("name", item.optString("title"))
            extra.put("singer", singerNames)
            extra.put("albumName", album?.optString("name").orEmpty())
            extra.put("albumMid", albumMid)
            extra.put("albumId", albumMid)
            extra.put("strMediaMid", strMediaMid)
            extra.put("interval", item.optInt("interval", 0))
            putTypes(extra, orderedTypes, orderedSizes)

            songs.add(
                MusicSong(
                    id = mid,
                    title = clean(item.optString("title")),
                    artist = clean(singerNames),
                    album = clean(album?.optString("name").orEmpty()),
                    artwork = artwork,
                    durationSec = item.optInt("interval", 0),
                    platform = "tx",
                    sourceId = sourceId,
                    sourceName = sourceName,
                    qualities = orderedTypes.ifEmpty { qualities },
                    extra = extra,
                ),
            )
        }
        return songs
    }

    /** QQ musicu 请求体 JSON 原文（字段顺序与洛雪一致，签名按此串计算，手工拼串保证顺序）。 */
    private fun buildTxBody(keyword: String, page: Int, limit: Int): String {
        val sb = StringBuilder()
        sb.append("{\"comm\":{")
        sb.append("\"_channelid\":\"0\",\"_os_version\":\"6.2.9200-2\",\"ct\":\"19\",\"cv\":\"2151\",")
        sb.append("\"guid\":\"").append(TX_COMM_GUID).append("\",\"patch\":\"118\",")
        sb.append("\"psrf_access_token_expiresAt\":0,")
        sb.append("\"psrf_qqaccess_token\":\"\",\"psrf_qqopenid\":\"\",\"psrf_qqunionid\":\"\",")
        sb.append("\"tmeAppID\":\"qqmusic\",\"tmeLoginType\":0,\"uin\":\"0\",")
        sb.append("\"wid\":\"").append(TX_COMM_WID).append("\"},")
        sb.append("\"music.search.SearchCgiService\":{")
        sb.append("\"module\":\"music.search.SearchCgiService\",")
        sb.append("\"method\":\"DoSearchForQQMusicDesktop\",\"param\":{")
        sb.append("\"grp\":1,\"num_per_page\":").append(limit)
        sb.append(",\"page_num\":").append(page)
        sb.append(",\"query\":").append(JSONObject.quote(keyword))
        sb.append(",\"remoteplace\":\"txt.newclient.top\",\"search_type\":0,")
        sb.append("\"searchid\":\"").append(newTxSearchId()).append("\"}}}")
        return sb.toString()
    }

    /** zzc 签名（夫子 LxTxSearch.zzcSign 的 Kotlin 版）：SHA1 → 下标抽字 + 扰码 XOR → Base64 去符号。 */
    private fun zzcSign(text: String): String {
        val hash = sha1Hex(text)
        fun pick(indexes: IntArray): String {
            val sb = StringBuilder()
            for (i in indexes) {
                if (i in hash.indices) sb.append(hash[i])
            }
            return sb.toString()
        }
        val scrambled = ByteArray(TX_ZZC_SCRAMBLE.size) { i ->
            val hashByte = hash.substring(i * 2, i * 2 + 2).toInt(16)
            (TX_ZZC_SCRAMBLE[i] xor hashByte).toByte()
        }
        val b64 = Base64.encodeToString(scrambled, Base64.NO_WRAP)
            .replace("/", "").replace("+", "").replace("=", "").replace("\\", "")
        return ("zzc" + pick(TX_ZZC_PART1_INDEXES) + b64 + pick(TX_ZZC_PART2_INDEXES))
            .lowercase()
    }

    /** searchid：32 位大写十六进制 + 5 位补零随机数（洛雪 getSearchId 的形状）。 */
    private fun newTxSearchId(): String {
        val sb = StringBuilder()
        repeat(32) { sb.append(Random.nextInt(16).toString(16)) }
        sb.append("%05d".format(Random.nextInt(100000)))
        return sb.toString().uppercase()
    }

    // ============================================================ 网易
    //
    // 2.39：对标夫子 LxWySearch（洛雪 wy/musicSearch.js + wy/utils/crypto.js 的 eapi）。
    // eapi 报文：参数 JSON 先按 `nobody<路径>use<参数JSON>md5forencrypt` 做 MD5，
    // 再把 `<路径>-36cd479b6b5-<参数JSON>-36cd479b6b5-<摘要>` 整串 AES-128-ECB 加密转十六进制大写。
    // 参数 JSON 的字段顺序会影响摘要，按洛雪 musicSearch 里的字面顺序固定拼装。
    // 老接口 https://music.163.com/api/search/get/web 已坏（返回加密串搜不出歌），废弃。
    // 沙箱实测 2026-12-10：搜「海阔天空」code 200，totalCount 306，
    // 5 条 simpleSongData，dt 毫秒、maxbr 999000、sq/h/l 档位大小齐全。

    private fun searchNetease(
        keyword: String,
        page: Int,
        qualities: List<String>,
        sourceId: String,
        sourceName: String,
    ): List<MusicSong> {
        val paramJson = buildWyParamJson(keyword, page, PAGE_SIZE)
        val params = eapiParams(WY_SEARCH_PATH, paramJson)
        val resp = httpPost(
            WY_EAPI_URL,
            "params=" + params,
            "application/x-www-form-urlencoded",
            mapOf("User-Agent" to WY_UA, "origin" to WY_ORIGIN),
        )
        val json = JSONObject(resp)
        if (json.optInt("code", -1) != 200) return emptyList()
        val data = json.optJSONObject("data") ?: return emptyList()
        val resources = data.optJSONArray("resources") ?: return emptyList()

        val songs = ArrayList<MusicSong>(resources.length())
        val seen = HashSet<String>()
        for (i in 0 until resources.length()) {
            val item = resources.optJSONObject(i)?.optJSONObject("baseInfo")
                ?.optJSONObject("simpleSongData") ?: continue
            val id = item.opt("id")?.toString().orEmpty()
            if (id.isEmpty() || !seen.add(id)) continue

            val privilege = item.optJSONObject("privilege") ?: JSONObject()
            // 音质判定照洛雪的 switch 穿越写法：999000 连带补 flac/320k/128k 三档
            val types = ArrayList<String>()
            val sizes = ArrayList<String>()
            fun sizeOf(key: String): String {
                val tier = item.optJSONObject(key) ?: return ""
                return if (tier.has("size")) sizeFormat(tier.optLong("size", 0)) else ""
            }
            if (privilege.optString("maxBrLevel") == "hires") {
                types.add("flac24bit")
                sizes.add(sizeOf("hr"))
            }
            when (privilege.optLong("maxbr", 0)) {
                999000L -> {
                    types.add("flac"); sizes.add(sizeOf("sq"))
                    types.add("320k"); sizes.add(sizeOf("h"))
                    types.add("128k"); sizes.add(sizeOf("l"))
                }
                320000L -> {
                    types.add("320k"); sizes.add(sizeOf("h"))
                    types.add("128k"); sizes.add(sizeOf("l"))
                }
                192000L, 128000L -> {
                    types.add("128k"); sizes.add(sizeOf("l"))
                }
            }
            val ordered = types.zip(sizes).sortedBy { qualityRank(it.first) }
            val orderedTypes = ordered.map { it.first }
            val orderedSizes = ordered.map { it.second }

            val artists = item.optJSONArray("ar")
            val singerNames = buildList {
                if (artists != null) {
                    for (s in 0 until artists.length()) {
                        artists.optJSONObject(s)?.optString("name")
                            ?.takeIf { it.isNotBlank() }?.let { add(it) }
                    }
                }
            }.joinToString("、")

            val album = item.optJSONObject("album") ?: JSONObject()
            val extra = JSONObject()
            extra.put("songmid", id)
            extra.put("songId", id)
            extra.put("id", id)
            extra.put("source", "wy")
            extra.put("name", item.optString("name"))
            extra.put("singer", singerNames)
            extra.put("albumName", album.optString("name"))
            extra.put("albumId", album.opt("id")?.toString().orEmpty())
            putTypes(extra, orderedTypes, orderedSizes)

            songs.add(
                MusicSong(
                    id = id,
                    title = clean(item.optString("name")),
                    artist = clean(singerNames),
                    album = clean(album.optString("name")),
                    artwork = album.optString("picUrl"),
                    durationSec = (item.optLong("dt", 0) / 1000).toInt(),
                    platform = "wy",
                    sourceId = sourceId,
                    sourceName = sourceName,
                    qualities = orderedTypes.ifEmpty { qualities },
                    extra = extra,
                ),
            )
        }
        return songs
    }

    /** eapi 的 params 值（夫子 LxWySearch.eapiParams 的 Kotlin 版）。 */
    private fun eapiParams(apiPath: String, paramJson: String): String {
        val digest = md5Hex("nobody" + apiPath + "use" + paramJson + "md5forencrypt")
        val data = apiPath + "-" + WY_EAPI_SALT + "-" + paramJson + "-" + WY_EAPI_SALT + "-" + digest
        val cipher = Cipher.getInstance("AES/ECB/PKCS5Padding")
        cipher.init(
            Cipher.ENCRYPT_MODE,
            SecretKeySpec(WY_EAPI_KEY.toByteArray(Charsets.UTF_8), "AES"),
        )
        val encrypted = cipher.doFinal(data.toByteArray(Charsets.UTF_8))
        val hex = StringBuilder(encrypted.size * 2)
        for (b in encrypted) hex.append("%02X".format(b.toInt() and 0xFF))
        return hex.toString()
    }

    /** 参数 JSON 原文（字段顺序与洛雪一致：keyword/needCorrect/channel/offset/scene/total/limit）。 */
    private fun buildWyParamJson(keyword: String, page: Int, limit: Int): String {
        return "{\"keyword\":" + JSONObject.quote(keyword) +
            ",\"needCorrect\":\"1\",\"channel\":\"typing\"" +
            ",\"offset\":" + (limit * (page - 1)) +
            ",\"scene\":\"normal\",\"total\":" + (page == 1) +
            ",\"limit\":" + limit + "}"
    }

    // ============================================================ 工具

    private fun clean(name: String): String {
        var out = decodeName(name)
        for (suffix in NOISE_SUFFIX) {
            if (out.endsWith(suffix)) out = out.removeSuffix(suffix).trim()
        }
        return out.replace("<em>", "").replace("</em>", "")
    }

    /** HTML 实体解码（夫子 LxSearchText.decodeName 的 Kotlin 版，覆盖实际出现的实体）。 */
    private fun decodeName(str: String): String {
        if (str.isEmpty() || !str.contains('&')) return str
        val sb = StringBuilder(str.length)
        var i = 0
        while (i < str.length) {
            val c = str[i]
            if (c == '&') {
                val semi = str.indexOf(';', i + 1)
                if (semi > i + 1 && semi - i <= 12) {
                    val decoded = decodeEntity(str.substring(i + 1, semi))
                    if (decoded != null) {
                        sb.append(decoded)
                        i = semi + 1
                        continue
                    }
                }
            }
            sb.append(c)
            i++
        }
        return sb.toString()
    }

    private fun decodeEntity(entity: String): String? = when (entity) {
        "amp" -> "&"
        "lt" -> "<"
        "gt" -> ">"
        "quot" -> "\""
        "apos" -> "'"
        "nbsp" -> " "
        else -> runCatching {
            when {
                entity.startsWith("#x") || entity.startsWith("#X") ->
                    String(Character.toChars(entity.substring(2).toInt(16)))
                entity.startsWith("#") ->
                    String(Character.toChars(entity.substring(1).toInt()))
                else -> null
            }
        }.getOrNull()
    }

    /** 档位等级（高→低：flac24bit/flac/320k/128k；未知档排最后）。 */
    private fun qualityRank(type: String): Int {
        val order = listOf("flac24bit", "flac", "320k", "128k")
        val idx = order.indexOf(type)
        return if (idx < 0) Int.MAX_VALUE else idx
    }

    /**
     * 往 extra 里写 types/_types（AVBox 既有口径，别改格式——脚本认这套）：
     * types 是档位名字符串数组（高→低），_types 是档位 → 大小串映射。
     */
    private fun putTypes(extra: JSONObject, types: List<String>, sizes: List<String>) {
        val typesArr = JSONArray()
        val typesMap = JSONObject()
        for (i in types.indices) {
            val type = types[i]
            val size = if (i < sizes.size) sizes[i] else ""
            typesArr.put(type)
            typesMap.put(type, size)
        }
        extra.put("types", typesArr)
        extra.put("_types", typesMap)
    }

    /** 文件大小格式化（夫子 sizeFormat：1024 进制、两位小数）。 */
    private fun sizeFormat(size: Long): String {
        if (size <= 0) return "0 B"
        val units = arrayOf("B", "KiB", "MiB", "GiB", "TiB")
        var number = (kotlin.math.ln(size.toDouble()) / kotlin.math.ln(1024.0)).toInt()
        if (number < 0) number = 0
        if (number >= units.size) number = units.size - 1
        val value = size / Math.pow(1024.0, number.toDouble())
        return String.format(java.util.Locale.US, "%.2f %s", value, units[number])
    }

    private fun firstNonEmpty(vararg values: String): String {
        for (v in values) if (v.isNotEmpty()) return v
        return ""
    }

    private fun md5Hex(text: String): String = digestHex("MD5", text)

    private fun sha1Hex(text: String): String = digestHex("SHA-1", text)

    private fun digestHex(alg: String, text: String): String {
        val md = MessageDigest.getInstance(alg)
        val bytes = md.digest(text.toByteArray(Charsets.UTF_8))
        val sb = StringBuilder(bytes.size * 2)
        for (b in bytes) sb.append("%02x".format(b.toInt() and 0xFF))
        return sb.toString()
    }

    private fun httpGet(url: String, headers: Map<String, String>): String {
        val client = com.github.tvbox.osc.net.OkGoHelper.getDefaultClient()
            ?: throw IllegalStateException("http client not ready")
        val builder = okhttp3.Request.Builder().url(url).tag(MusicRequestScope.requestTag())
        headers.forEach { (k, v) -> runCatching { builder.header(k, v) } }
        client.newCall(builder.build()).execute().use { resp ->
            if (!resp.isSuccessful) throw IllegalStateException("HTTP " + resp.code)
            return resp.body?.string().orEmpty()
        }
    }

    private fun httpPost(
        url: String,
        body: String,
        contentType: String,
        headers: Map<String, String>,
    ): String {
        val client = com.github.tvbox.osc.net.OkGoHelper.getDefaultClient()
            ?: throw IllegalStateException("http client not ready")
        val builder = okhttp3.Request.Builder().url(url).tag(MusicRequestScope.requestTag())
        headers.forEach { (k, v) -> runCatching { builder.header(k, v) } }
        val mediaType = contentType.toMediaType()
        builder.post(body.toRequestBody(mediaType))
        client.newCall(builder.build()).execute().use { resp ->
            if (!resp.isSuccessful) throw IllegalStateException("HTTP " + resp.code)
            return resp.body?.string().orEmpty()
        }
    }

    private const val UA_PC =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 " +
            "(KHTML, like Gecko) Chrome/120.0 Safari/537.36"

    // ---- tx QQ（洛雪 tx/musicSearch.js + tx/utils/crypto.js）----
    private const val TX_SEARCH_URL = "https://u.y.qq.com/cgi-bin/musics.fcg"
    private const val TX_UA = "QQMusic 14090508(android 12)"
    private const val TX_COMM_GUID = "1F70E520B2EAA7D25E11760783C53CA9"
    private const val TX_COMM_WID = "7223299733393904640"
    private val TX_ZZC_PART1_INDEXES = intArrayOf(23, 14, 6, 36, 16, 40, 7, 19)
    private val TX_ZZC_PART2_INDEXES = intArrayOf(16, 1, 32, 12, 19, 27, 8, 5)
    private val TX_ZZC_SCRAMBLE = intArrayOf(
        89, 39, 179, 150, 218, 82, 58, 252, 177, 52,
        186, 123, 120, 64, 242, 133, 143, 161, 121, 179,
    )

    // ---- wy 网易（洛雪 wy/utils/crypto.js 的 eapiKey 与分隔盐）----
    private const val WY_EAPI_URL = "http://interface.music.163.com/eapi/batch"
    private const val WY_SEARCH_PATH = "/api/search/song/list/page"
    private const val WY_UA =
        "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 " +
            "(KHTML, like Gecko) Chrome/60.0.3112.90 Safari/537.36"
    private const val WY_ORIGIN = "https://music.163.com"
    private const val WY_EAPI_KEY = "e82ckenh8dichen8"
    private const val WY_EAPI_SALT = "36cd479b6b5"

    // ---- mg 咪咕（洛雪 mg/musicSearch.js 的 createSignature 与 musicSearch）----
    private const val MG_DEVICE_ID = "963B7AA0D21511ED807EE5846EC87D20"
    private const val MG_SIGN_SALT_A = "6cdc72a439cef99a3418d2a78aa28c73"
    private const val MG_SIGN_SALT_B = "d16148780a1dcc7408e06336b98cfd50"
    private const val MG_SIGN_APP = "yyapp2"
    private const val MG_CHANNEL = "0146921"
    private const val MG_UI_VERSION = "A_music_3.6.1"
    private const val MG_UA =
        "Mozilla/5.0 (Linux; U; Android 11.0.0; zh-cn; MI 11 Build/OPR1.170623.032) " +
            "AppleWebKit/534.30 (KHTML, like Gecko) Version/4.0 Mobile Safari/534.30"
    private const val MG_SEARCH_SWITCH_ENCODED =
        "%7B%22song%22%3A1%2C%22album%22%3A0%2C%22singer%22%3A0%2C%22tagSong%22%3A1%2C%22mvSong%22%3A0%2C%22bestShow%22%3A1%2C%22songlist%22%3A0%2C%22lyricSong%22%3A0%7D"
}
