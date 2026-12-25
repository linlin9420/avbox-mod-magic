package com.github.tvbox.osc.music

import com.github.catvod.net.OkHttp
import java.util.concurrent.atomic.AtomicInteger

/**
 * 音乐请求作用域：按「轮」管理解析/取词的网络请求。
 *
 * 每次真换歌开新一轮：上一轮标签名下还在飞/排队的请求成批取消，
 * 上一首就不再占着网络干等；当前首的请求不受影响。
 *
 * 边界：
 *  - 只在「确实换了歌」时开新轮（同歌重捕、同行重 tap 不开新轮）；
 *  - 脚本本体一旦跑起来不硬掐，能掐的只是经壳 HTTP 桥发出的请求
 *    与未启动的排队活；播放流走播放器自己的独立分发器，永不误伤。
 *  - 请求构建点一律经 [requestTag] 取标；解析工作在池线程上执行时，
 *    入口以 [bind] 把本轮标签绑到线程上，这样上一轮的僵尸工作后续
 *    发出的请求仍带旧标、仍会被下一轮取消。
 */
object MusicRequestScope {

    private val round = AtomicInteger(0)

    @Volatile
    private var currentTag: String = tagFor(0)

    private val bound = ThreadLocal<String>()

    /** 第 n 轮的请求标签。 */
    fun tagFor(round: Int): String = "music-round-$round"

    /** 当前轮标签。 */
    fun currentTag(): String = currentTag

    /** 本线程应打的标签：已绑定优先（僵尸轮的工作仍带旧标），否则当前轮。 */
    fun requestTag(): String = bound.get() ?: currentTag

    /** 把标签绑到当前线程（解析/取词工作入口调用，与 unbind 成对）。 */
    fun bind(tag: String?) {
        if (tag == null) bound.remove() else bound.set(tag)
    }

    /** 解绑当前线程的标签。 */
    fun unbind() {
        bound.remove()
    }

    /**
     * 开启新一轮：轮次递增，并按上一轮标签成批取消其名下未完成的请求。
     * 两个分发器都清：音乐解析走 OkGoHelper 的共享客户端，壳里其它路走
     * catvod 默认客户端。返回新一轮标签。
     */
    fun beginRound(): String {
        val previous: String
        synchronized(this) {
            previous = currentTag
            currentTag = tagFor(round.incrementAndGet())
        }
        if (previous.isNotEmpty()) {
            runCatching { OkHttp.cancel(previous) }
            runCatching {
                OkHttp.cancel(com.github.tvbox.osc.net.OkGoHelper.getDefaultClient(), previous)
            }
        }
        return currentTag
    }
}
