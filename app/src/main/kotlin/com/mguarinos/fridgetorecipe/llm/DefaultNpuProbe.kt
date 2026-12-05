package com.mguarinos.fridgetorecipe.llm

import com.mguarinos.fridgetorecipe.domain.model.BackendKind
import com.mguarinos.fridgetorecipe.model.ModelCatalog
import com.mguarinos.fridgetorecipe.model.ModelRepository
import com.mguarinos.fridgetorecipe.model.ModelSpec
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Messages for self-test requests that never reach the runtime. */
internal interface NpuRequestMessages {
    fun notInstalled(): String
    fun notEnoughMemory(): String
}

/** Runs the self-test on request. It continues in the background if the caller goes away. */
internal class DefaultNpuProbe(
    private val manager: DefaultEngineManager,
    private val models: ModelRepository,
    private val messages: NpuRequestMessages
) : NpuProbe {
    private val mutex = Mutex()
    private val mutableRunning = MutableStateFlow(false)
    override val running: StateFlow<Boolean> = mutableRunning.asStateFlow()

    override fun lastResult(modelId: String): Flow<NpuProbeResult?> {
        val spec = applicable(modelId) ?: return flowOf(NpuProbeResult.NotApplicable)
        return manager.selfTest.observe(spec)
    }

    override suspend fun run(modelId: String): NpuProbeResult {
        val spec = applicable(modelId) ?: return NpuProbeResult.NotApplicable
        return manager.scope.async {
            mutex.withLock {
                mutableRunning.value = true
                try {
                    manager.exclusively { test(spec) }
                } finally {
                    mutableRunning.value = false
                }
            }
        }.await()
    }

    private suspend fun test(spec: ModelSpec): NpuProbeResult {
        val file = models.installedFile(spec.id) ?: return NpuProbeResult.Failed(messages.notInstalled())
        // Not stored: running out of memory says nothing about the NPU.
        if (!manager.hasMemoryFor(spec)) return NpuProbeResult.Failed(messages.notEnoughMemory())
        manager.forgetNpuFailure(spec.id)
        return manager.selfTest.execute(spec, file)
    }

    private fun applicable(modelId: String): ModelSpec? = ModelCatalog.all.firstOrNull {
        it.id == modelId && it.backend == BackendKind.NPU && manager.isSupported(it)
    }
}
