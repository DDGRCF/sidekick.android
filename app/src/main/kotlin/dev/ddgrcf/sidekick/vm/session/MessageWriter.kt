package dev.ddgrcf.sidekick.vm.session

import dev.ddgrcf.sidekick.proto.v1.Message
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal data class MessageTarget(val bridge: String, val session: String, val conversation: String)

/**
 * 主线程接收事件，写入回调自行切换到 IO。排队顺序在取出批次时确定。
 * 定时器不会越过未完成的写入。缓冲区满时暂停上游，退出时只让已接收数据完成写入。
 */
internal class MessageWriter(
    private val scope: CoroutineScope,
    private val write: suspend (MessageTarget, List<Message>) -> Unit,
    private val onFailure: (MessageTarget, Exception) -> Unit,
) {
    private val buffer = ArrayList<Message>()
    private var target: MessageTarget? = null
    private var timer: Job? = null
    private var lastWrite: Job? = null

    suspend fun append(key: MessageTarget, message: Message, urgent: Boolean = false) {
        val switching = target != key && buffer.isNotEmpty()
        if (target != key) {
            if (switching) drain()
            target = key
        }
        buffer.add(message)
        if (buffer.size >= 64) {
            flush()
        } else if (urgent && lastWrite?.isActive != true) {
            // 首条实时输入和非流式回答不等批处理计时器，慢写时仍走原来的有界通道。
            drain()
        } else if (timer == null) {
            timer = scope.launch {
                delay(32)
                lastWrite?.join()
                timer = null
                drain()
            }
        }
        // 先收下新消息再等待旧批次，避免取消时丢失已经从订阅读取的事件。
        if (switching) lastWrite?.join()
    }

    suspend fun flush() {
        drain()
        lastWrite?.join()
    }

    fun drain() {
        timer?.cancel()
        timer = null
        if (buffer.isEmpty()) return
        val key = checkNotNull(target)
        val batch = buffer.toList()
        buffer.clear()
        val previous = lastWrite
        // onCleared 时父作用域可能已经取消，进入首次挂起前就接管这一批。
        lastWrite = scope.launch(start = CoroutineStart.UNDISPATCHED) {
            withContext(NonCancellable) {
                previous?.join()
                repeat(3) { attempt ->
                    try {
                        write(key, batch)
                        return@withContext
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        if (attempt == 2) onFailure(key, e) else delay(100L shl attempt)
                    }
                }
            }
        }
    }
}
