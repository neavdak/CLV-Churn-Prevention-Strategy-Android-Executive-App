package com.example.mbaanalysis.engine

import com.example.mbaanalysis.model.ModelMetadata
import java.io.InputStream
import kotlin.math.exp

class LinearModelWeights(
    val features: List<String>,
    val means: DoubleArray,
    val stds: DoubleArray,
    val weights: DoubleArray,
    val bias: Double,
) {
    fun scoreWithExactShap(rawFeatures: DoubleArray): Pair<Double, DoubleArray> {
        val shap = DoubleArray(weights.size)
        var logit = bias
        for (i in weights.indices) {
            val std = if (stds[i] > 1e-6) stds[i] else 1.0
            val contrib = weights[i] * ((rawFeatures[i] - means[i]) / std)
            shap[i] = contrib
            logit += contrib
        }
        val prob = sigmoid(logit).coerceIn(0.005, 0.992)
        return prob to shap
    }

    private fun sigmoid(x: Double): Double = 1.0 / (1.0 + exp(-x.coerceIn(-24.0, 24.0)))
}

/**
 * Loads the trained L2-regularized Telco churn model artifact (`telco_trained_model.json`)
 * fitted on an 80/20 stratified split of the 7,043 real Telco records.
 * Uses pure-Kotlin parsing so it runs identically on Android and in JVM unit tests.
 */
class TrainedModelScorer(
    val metadata: ModelMetadata,
    val hybrid: LinearModelWeights,
    val baseline: LinearModelWeights,
) {
    companion object {
        fun fromJsonStream(stream: InputStream): TrainedModelScorer {
            val text = stream.bufferedReader().use { it.readText() }
            return fromJsonString(text)
        }

        fun fromJsonString(json: String): TrainedModelScorer {
            val version = extractString(json, "modelVersion") ?: "telco-l2-logreg-v1"
            val trainedRows = extractNumber(json, "trainedOnRows")?.toInt() ?: 5634
            val validatedRows = extractNumber(json, "validatedOnRows")?.toInt() ?: 1409
            val holdoutHybrid = extractNumber(json, "holdoutHybridRocAuc") ?: 0.8651
            val holdoutBase = extractNumber(json, "holdoutBaselineRocAuc") ?: 0.8525

            val hybridBlock = extractObjectBlock(json, "hybrid")
            val baselineBlock = extractObjectBlock(json, "baseline")

            val hybridWeights = parseWeightsBlock(hybridBlock)
            val baselineWeights = parseWeightsBlock(baselineBlock)

            return TrainedModelScorer(
                metadata = ModelMetadata(
                    modelVersion = version,
                    trainedOnRows = trainedRows,
                    validatedOnRows = validatedRows,
                    holdoutHybridRocAuc = holdoutHybrid,
                    holdoutBaselineRocAuc = holdoutBase,
                    isTrainedWeights = true,
                    sourceLabel = "Trained L2 Weights (80/20 Telco Split • Holdout AUC ${Formatters.formatDecimal(holdoutHybrid, 4)})",
                ),
                hybrid = hybridWeights,
                baseline = baselineWeights,
            )
        }

        private fun parseWeightsBlock(block: String): LinearModelWeights {
            val features = extractStringArray(block, "features")
            val means = extractDoubleArray(block, "means")
            val stds = extractDoubleArray(block, "stds")
            val weights = extractDoubleArray(block, "weights")
            val bias = extractNumber(block, "bias") ?: 0.0
            return LinearModelWeights(features, means, stds, weights, bias)
        }

        private fun extractObjectBlock(json: String, key: String): String {
            val keyIdx = json.indexOf("\"$key\"")
            require(keyIdx >= 0) { "Missing JSON object key: $key" }
            val startBrace = json.indexOf('{', keyIdx)
            require(startBrace >= 0) { "Malformed JSON object for $key" }
            var depth = 0
            for (i in startBrace until json.length) {
                when (json[i]) {
                    '{' -> depth++
                    '}' -> {
                        depth--
                        if (depth == 0) return json.substring(startBrace, i + 1)
                    }
                }
            }
            error("Unterminated JSON object for $key")
        }

        private fun extractString(json: String, key: String): String? {
            val regex = Regex("\"$key\"\\s*:\\s*\"([^\"]+)\"")
            return regex.find(json)?.groupValues?.getOrNull(1)
        }

        private fun extractNumber(json: String, key: String): Double? {
            val regex = Regex("\"$key\"\\s*:\\s*(-?[0-9]+(?:\\.[0-9]+)?)")
            return regex.find(json)?.groupValues?.getOrNull(1)?.toDoubleOrNull()
        }

        private fun extractStringArray(block: String, key: String): List<String> {
            val arrRegex = Regex("\"$key\"\\s*:\\s*\\[(.*?)\\]", RegexOption.DOT_MATCHES_ALL)
            val inner = arrRegex.find(block)?.groupValues?.getOrNull(1) ?: return emptyList()
            return Regex("\"([^\"]+)\"").findAll(inner).map { it.groupValues[1] }.toList()
        }

        private fun extractDoubleArray(block: String, key: String): DoubleArray {
            val arrRegex = Regex("\"$key\"\\s*:\\s*\\[(.*?)\\]", RegexOption.DOT_MATCHES_ALL)
            val inner = arrRegex.find(block)?.groupValues?.getOrNull(1) ?: return DoubleArray(0)
            return Regex("-?[0-9]+(?:\\.[0-9]+)?")
                .findAll(inner)
                .map { it.value.toDouble() }
                .toList()
                .toDoubleArray()
        }
    }
}
