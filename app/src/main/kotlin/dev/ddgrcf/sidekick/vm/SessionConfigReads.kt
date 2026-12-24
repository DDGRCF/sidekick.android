package dev.ddgrcf.sidekick.vm

// 恢复任务还会读取工作区、命令和配置。拿到真实会话后，模型切换无需等待这些工作。
internal suspend fun selectionTarget(sid: String, awaitBinding: suspend () -> String?): String? =
    if (sid.startsWith("_resume_")) awaitBinding() else sid.takeIf { it.isNotBlank() }

// 只在 ViewModel 主线程使用。选择开始、服务端推送或重新绑定都会让在途读取过期。
internal class SessionConfigReads {
    private var revision = 0L

    fun invalidate() {
        revision++
    }

    suspend fun <T> read(load: suspend () -> T?): T? {
        val started = revision
        val result = load()
        return result.takeIf { started == revision }
    }
}

// 恢复会话时全局额度会单独抵达。只更新了额度时仍可应用切换回包，
// 其他字段发生变化时交给调用方按原会话重新核对。
internal fun SessionConfigUi.afterSelection(
    prior: SessionConfigUi?,
    latest: SessionConfigUi?,
    modelScopedQuota: Boolean = false,
): SessionConfigUi? = when {
    latest == null || latest === prior -> this
    !modelScopedQuota && prior != null && latest.sessionId == sessionId && latest.copy(quota = prior.quota) == prior ->
        withLatestQuota(latest.quota)
    else -> null
}
