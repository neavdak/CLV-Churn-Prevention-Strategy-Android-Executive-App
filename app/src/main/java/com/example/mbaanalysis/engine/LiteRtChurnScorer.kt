package com.example.mbaanalysis.engine

import android.content.Context
import com.google.ai.edge.litert.Accelerator
import com.google.ai.edge.litert.CompiledModel
import com.google.ai.edge.litert.Environment
import com.google.ai.edge.litert.LiteRtException
import com.google.ai.edge.litert.TensorBuffer
import com.google.android.gms.litert.LiteRt
import com.google.android.gms.litert.client.LiteRtInitializationOptions
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.util.concurrent.Executors

const val TELCO_MLP_INPUT_SIZE = 18
const val TELCO_MLP_ASSET_NAME = "telco_mlp_churn.tflite"

/**
 * Shared Google Play services LiteRT Environment.
 * Initialized once on a background thread and kept open for the process lifetime.
 */
object PlayServicesEnvironment {
    private val mutex = Mutex()
    private var environment: Environment? = null

    suspend fun get(context: Context): Environment = mutex.withLock {
        environment ?: LiteRt.initialize(
            context.applicationContext,
            LiteRtInitializationOptions.builder().setEnableGpu(true).build(),
        ).await().also { environment = it }
    }
}

/**
 * AutoCloseable wrapper around LiteRT CompiledModel + reusable TensorBuffers.
 * Confined strictly to a single-thread background executor by [LiteRtChurnScorer].
 */
class LiteRtChurnModel(
    context: Context,
    accelerator: Accelerator,
    environment: Environment,
) : AutoCloseable {

    private val model = CompiledModel.create(
        context.assets,
        TELCO_MLP_ASSET_NAME,
        CompiledModel.Options(accelerator),
        environment,
    )
    private val inputs = mutableListOf<TensorBuffer>()
    private val outputs = mutableListOf<TensorBuffer>()

    init {
        try {
            inputs += model.createInputBuffers()
            outputs += model.createOutputBuffers()
            // Warm-up inference so first-run shader/kernel compile happens off the user path
            infer(FloatArray(TELCO_MLP_INPUT_SIZE))
        } catch (e: Exception) {
            close()
            throw e
        }
    }

    /**
     * Runs inference and reads back output synchronously so GPU timing includes readback.
     */
    fun infer(normalizedFeatures: FloatArray): Float {
        require(normalizedFeatures.size == TELCO_MLP_INPUT_SIZE) {
            "Expected $TELCO_MLP_INPUT_SIZE features, got ${normalizedFeatures.size}"
        }
        inputs[0].writeFloat(normalizedFeatures)
        model.run(inputs, outputs)
        val out = outputs[0].readFloat()
        return out.firstOrNull()?.coerceIn(0.005f, 0.992f) ?: 0.5f
    }

    override fun close() {
        (inputs + outputs).forEach { runCatching { it.close() } }
        inputs.clear()
        outputs.clear()
        runCatching { model.close() }
    }
}

data class LiteRtInitReport(
    val ready: Boolean,
    val accelerator: String,
    val avgLatencyMs: Double?,
    val verifiedSampleProb: Double?,
    val error: String?,
)

/**
 * Single-thread-confined manager for on-device LiteRT `.tflite` MLP inference.
 * Supports GPU-to-CPU fallback, warm-up, latency benchmarking, and safe cleanup.
 */
class LiteRtChurnScorer(private val appContext: Context) {
    private val executor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "LiteRtChurnThread").apply { isDaemon = true }
    }
    private val dispatcher = executor.asCoroutineDispatcher()
    private val scope = CoroutineScope(SupervisorJob() + dispatcher)

    private var model: LiteRtChurnModel? = null
    private var activeAccelerator: Accelerator = Accelerator.CPU

    suspend fun initialize(referenceInput: FloatArray? = null): LiteRtInitReport =
        withContext(dispatcher) {
            if (model != null) {
                val sampleProb = referenceInput?.let { runCatching { model?.infer(it)?.toDouble() }.getOrNull() }
                return@withContext LiteRtInitReport(
                    ready = true,
                    accelerator = "LiteRT (${activeAccelerator.name} • Play Services)",
                    avgLatencyMs = null,
                    verifiedSampleProb = sampleProb,
                    error = null,
                )
            }

            val env = try {
                PlayServicesEnvironment.get(appContext)
            } catch (e: Exception) {
                return@withContext LiteRtInitReport(
                    ready = false,
                    accelerator = "Kotlin MLP Fallback",
                    avgLatencyMs = null,
                    verifiedSampleProb = null,
                    error = e.message ?: "Play Services LiteRT unavailable",
                )
            }

            val selected = try {
                model = LiteRtChurnModel(appContext, Accelerator.GPU, env)
                Accelerator.GPU
            } catch (_: LiteRtException) {
                try {
                    model = LiteRtChurnModel(appContext, Accelerator.CPU, env)
                    Accelerator.CPU
                } catch (cpuErr: Exception) {
                    return@withContext LiteRtInitReport(
                        ready = false,
                        accelerator = "Kotlin MLP Fallback",
                        avgLatencyMs = null,
                        verifiedSampleProb = null,
                        error = cpuErr.message ?: "LiteRT CPU init failed",
                    )
                }
            } catch (_: Exception) {
                try {
                    model = LiteRtChurnModel(appContext, Accelerator.CPU, env)
                    Accelerator.CPU
                } catch (cpuErr: Exception) {
                    return@withContext LiteRtInitReport(
                        ready = false,
                        accelerator = "Kotlin MLP Fallback",
                        avgLatencyMs = null,
                        verifiedSampleProb = null,
                        error = cpuErr.message ?: "LiteRT init error",
                    )
                }
            }

            activeAccelerator = selected

            // Synchronous benchmark (model.run + readFloat together) on reference vector
            val testVec = referenceInput?.takeIf { it.size == TELCO_MLP_INPUT_SIZE } ?: FloatArray(TELCO_MLP_INPUT_SIZE)
            var prob = 0.5f
            val iterations = 10
            val startNs = System.nanoTime()
            repeat(iterations) {
                prob = model?.infer(testVec) ?: 0.5f
            }
            val elapsedMs = (System.nanoTime() - startNs) / 1_000_000.0 / iterations

            LiteRtInitReport(
                ready = true,
                accelerator = "LiteRT ${selected.name} (Play Services)",
                avgLatencyMs = elapsedMs,
                verifiedSampleProb = prob.toDouble(),
                error = null,
            )
        }

    suspend fun inferSingle(normalizedFeatures: FloatArray): Float? = withContext(dispatcher) {
        val m = model ?: return@withContext null
        runCatching { m.infer(normalizedFeatures) }.getOrNull()
    }

    fun release() {
        scope.launch {
            model?.close()
            model = null
        }.invokeOnCompletion {
            scope.cancel()
            executor.shutdown()
        }
    }
}
