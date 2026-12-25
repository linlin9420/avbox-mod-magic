package com.github.tvbox.osc.player.imagesearch

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import com.github.tvbox.osc.util.AppContextHolder
import com.github.tvbox.osc.util.LOG
import java.io.ByteArrayOutputStream
import java.io.File
import org.json.JSONArray
import org.json.JSONObject

/**
 * 找图出处反搜历史：每次反搜成功记一条（时间、首条标题、服务概况、完整结果
 * 列表、原图小缩略图），存在 App 私有目录 reverse_search_history.json，
 * 最多留 20 条，新的在前面。点一条回看当时的结果（不重新搜，不耗额度）。
 * 读写都在后台线程，别在主线程调 saveAsync 以外的任何方法。
 */
object ReverseSearchHistory {

    data class Entry(
        val timeMs: Long,
        val title: String,
        val summary: String,
        val topUrl: String,
        val thumbBase64: String,
        val results: List<ReverseImageApi.ReverseMatch>,
    )

    private const val FILE_NAME = "reverse_search_history.json"
    private const val MAX_ENTRIES = 20

    private fun file(): File? {
        return try {
            val ctx = AppContextHolder.context() ?: return null
            File(ctx.filesDir, FILE_NAME)
        } catch (e: Exception) {
            null
        }
    }

    fun load(): List<Entry> {
        val f = file() ?: return emptyList()
        return try {
            if (!f.exists()) return emptyList()
            val arr = JSONArray(f.readText())
            val out = ArrayList<Entry>()
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val results = ArrayList<ReverseImageApi.ReverseMatch>()
                val rarr = o.optJSONArray("results")
                if (rarr != null) {
                    for (j in 0 until rarr.length()) {
                        val r = rarr.optJSONObject(j) ?: continue
                        results.add(
                            ReverseImageApi.ReverseMatch(
                                title = r.optString("title", ""),
                                url = r.optString("url", ""),
                                similarity = r.optDouble("sim", 0.0),
                                service = r.optString("service", ""),
                                thumb = r.optString("thumb", ""),
                                extra = r.optString("extra", ""),
                            ),
                        )
                    }
                }
                out.add(
                    Entry(
                        timeMs = o.optLong("t", 0L),
                        title = o.optString("title", ""),
                        summary = o.optString("summary", ""),
                        topUrl = o.optString("topUrl", ""),
                        thumbBase64 = o.optString("thumb", ""),
                        results = results,
                    ),
                )
            }
            out
        } catch (e: Exception) {
            LOG.i("[revsrch] history load fail " + e.message)
            emptyList()
        }
    }

    /** 后台线程存一条；results 为空不记。 */
    fun saveAsync(results: List<ReverseImageApi.ReverseMatch>, jpgBytes: ByteArray?) {
        if (results.isEmpty()) return
        Thread({
            try {
                save(results, jpgBytes)
            } catch (e: Exception) {
                LOG.i("[revsrch] history save fail " + e.message)
            }
        }, "revsrch-history").start()
    }

    private fun save(results: List<ReverseImageApi.ReverseMatch>, jpgBytes: ByteArray?) {
        val f = file() ?: return
        val top = results[0]
        val services = results.map { it.service.substringBefore(" ·") }.distinct()
        val entry = Entry(
            timeMs = System.currentTimeMillis(),
            title = top.title,
            summary = results.size.toString() + " 条 · " + services.joinToString("、"),
            topUrl = top.url,
            thumbBase64 = makeThumb(jpgBytes),
            results = results,
        )
        val list = ArrayList(load())
        list.add(0, entry)
        val trimmed = list.take(MAX_ENTRIES)
        val arr = JSONArray()
        for (e in trimmed) {
            val o = JSONObject()
            o.put("t", e.timeMs)
            o.put("title", e.title)
            o.put("summary", e.summary)
            o.put("topUrl", e.topUrl)
            o.put("thumb", e.thumbBase64)
            val rarr = JSONArray()
            for (r in e.results) {
                val ro = JSONObject()
                ro.put("title", r.title)
                ro.put("url", r.url)
                ro.put("sim", r.similarity)
                ro.put("service", r.service)
                ro.put("thumb", r.thumb)
                ro.put("extra", r.extra)
                rarr.put(ro)
            }
            o.put("results", rarr)
            arr.put(o)
        }
        f.writeText(arr.toString())
    }

    /** 原图压成宽 160 的小缩略图（JPEG q60）再 base64，一条历史只占几 KB。 */
    private fun makeThumb(jpgBytes: ByteArray?): String {
        if (jpgBytes == null || jpgBytes.isEmpty()) return ""
        return try {
            val opts = BitmapFactory.Options()
            opts.inSampleSize = 4
            val bmp = BitmapFactory.decodeByteArray(jpgBytes, 0, jpgBytes.size, opts) ?: return ""
            val w = 160
            val h = (bmp.height * w / bmp.width).coerceAtLeast(1)
            val small = Bitmap.createScaledBitmap(bmp, w, h, true)
            if (small !== bmp) bmp.recycle()
            val out = ByteArrayOutputStream()
            small.compress(Bitmap.CompressFormat.JPEG, 60, out)
            small.recycle()
            Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
        } catch (e: Exception) {
            ""
        }
    }

    fun thumbBitmap(base64: String): Bitmap? {
        if (base64.isEmpty()) return null
        return try {
            val bytes = Base64.decode(base64, Base64.DEFAULT)
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        } catch (e: Exception) {
            null
        }
    }

    fun delete(timeMs: Long) {
        Thread({
            try {
                val f = file()
                if (f != null && f.exists()) {
                    val list = ArrayList(load()).filter { it.timeMs != timeMs }
                    val arr = JSONArray()
                    for (e in list) {
                        val o = JSONObject()
                        o.put("t", e.timeMs)
                        o.put("title", e.title)
                        o.put("summary", e.summary)
                        o.put("topUrl", e.topUrl)
                        o.put("thumb", e.thumbBase64)
                        val rarr = JSONArray()
                        for (r in e.results) {
                            val ro = JSONObject()
                            ro.put("title", r.title)
                            ro.put("url", r.url)
                            ro.put("sim", r.similarity)
                            ro.put("service", r.service)
                            ro.put("thumb", r.thumb)
                            ro.put("extra", r.extra)
                            rarr.put(ro)
                        }
                        o.put("results", rarr)
                        arr.put(o)
                    }
                    f.writeText(arr.toString())
                }
            } catch (e: Exception) {
                LOG.i("[revsrch] history delete fail " + e.message)
            }
        }, "revsrch-history").start()
    }

    fun clear() {
        Thread({
            try {
                file()?.delete()
            } catch (e: Exception) {
                LOG.i("[revsrch] history clear fail " + e.message)
            }
        }, "revsrch-history").start()
    }
}
