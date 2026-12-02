package com.example.mbaanalysis.data.remote

import com.example.mbaanalysis.model.CustomerRecord
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

data class RemoteScoreOverlay(
    val modelName: String,
    val overrides: Map<String, Pair<Double, Double?>>, // customerId -> (churnProb, optionalClv12m)
)

/**
 * Optional REST connector to a live FastAPI / NVIDIA DGX ML inference server
 * (matching the companion Python repository). Falls back gracefully to offline on-device scoring.
 */
@Singleton
class BackendScoringClient @Inject constructor() {

    private val client = OkHttpClient.Builder()
        .connectTimeout(4, TimeUnit.SECONDS)
        .readTimeout(8, TimeUnit.SECONDS)
        .writeTimeout(8, TimeUnit.SECONDS)
        .build()

    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    suspend fun checkHealth(baseUrl: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val clean = baseUrl.trim().trimEnd('/')
            require(clean.startsWith("http://") || clean.startsWith("https://")) {
                "URL must start with http:// or https://"
            }
            val request = Request.Builder()
                .url("$clean/health")
                .get()
                .build()
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    error("HTTP ${response.code} from $clean/health")
                }
                val body = response.body.string().ifBlank { "{\"status\":\"ok\"}" }
                val model = runCatching { JSONObject(body).optString("model", "DGX FastAPI") }.getOrDefault("DGX FastAPI")
                "Connected to $model ($clean)"
            }
        }
    }

    suspend fun fetchRemoteScores(
        baseUrl: String,
        customers: List<CustomerRecord>,
    ): Result<RemoteScoreOverlay> = withContext(Dispatchers.IO) {
        runCatching {
            val clean = baseUrl.trim().trimEnd('/')
            require(clean.startsWith("http://") || clean.startsWith("https://")) {
                "URL must start with http:// or https://"
            }
            val batch = customers.take(250)
            val payload = JSONObject().apply {
                put(
                    "accounts",
                    JSONArray().apply {
                        batch.forEach { c ->
                            put(
                                JSONObject().apply {
                                    put("customer_id", c.id)
                                    put("tenure_months", c.tenureMonths)
                                    put("monthly_spend", c.monthlySpend)
                                    put("contract_type", c.contractType)
                                    put("payment_method", c.paymentMethod)
                                    put("internet_tier", c.internetOrPlanTier)
                                    put("online_security", c.hasOnlineSecurity)
                                    put("tech_support", c.hasTechSupport)
                                    put("active_services", c.activeServicesCount)
                                }
                            )
                        }
                    }
                )
            }
            val request = Request.Builder()
                .url("$clean/score")
                .post(payload.toString().toRequestBody(jsonMediaType))
                .build()

            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    error("HTTP ${response.code} from $clean/score")
                }
                val root = JSONObject(response.body.string())
                val modelName = root.optString("model", "Remote DGX FastAPI")
                val arr = root.optJSONArray("predictions") ?: JSONArray()
                val overrides = HashMap<String, Pair<Double, Double?>>(arr.length())
                for (i in 0 until arr.length()) {
                    val obj = arr.getJSONObject(i)
                    val id = obj.optString("customer_id")
                    if (id.isNotBlank() && obj.has("calibrated_churn_prob")) {
                        val prob = obj.getDouble("calibrated_churn_prob").coerceIn(0.005, 0.995)
                        val clv = if (obj.has("predicted_clv_12m")) obj.getDouble("predicted_clv_12m") else null
                        overrides[id] = prob to clv
                    }
                }
                RemoteScoreOverlay(modelName = modelName, overrides = overrides)
            }
        }
    }
}
