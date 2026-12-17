package com.hcwebhook.app

import android.net.Uri

/**
 * Webhook link shown as a QR code by Health Hub:
 * `hcwebhook://add?v=1&name=...&url=https://host/hook/<token>&secret=...&types=STEPS,SLEEP`
 * `types` is optional: comma-separated [HealthDataType] names. Missing = all enabled types.
 */
data class WebhookLink(
    val name: String,
    val url: String,
    val secret: String?,
    val types: Set<String>? = null,
) {

    fun toConfig(): WebhookConfig = WebhookConfig(
        url = url,
        name = name,
        dataTypeFilter = types,
        headers = if (secret.isNullOrEmpty()) emptyMap() else mapOf("X-Api-Key" to secret),
    )

    companion object {
        fun parse(text: String): WebhookLink? {
            val uri = runCatching { Uri.parse(text.trim()) }.getOrNull() ?: return null
            if (uri.scheme != "hcwebhook" || uri.host != "add") return null
            val url = uri.getQueryParameter("url")?.trim().orEmpty()
            if (!(url.startsWith("https://") || url.startsWith("http://"))) return null
            val typesParam = uri.getQueryParameter("types")?.trim().orEmpty()
            val types = if (typesParam.isEmpty()) {
                null
            } else {
                val known = HealthDataType.values().map { it.name }.toSet()
                // Unknown names are dropped. A types list with no known name is invalid:
                // falling back to "all" would send more data than the link asked for.
                typesParam.split(",").map { it.trim().uppercase() }.filter { it in known }.toSet()
                    .takeIf { it.isNotEmpty() } ?: return null
            }
            return WebhookLink(
                name = uri.getQueryParameter("name")?.trim().orEmpty(),
                url = url,
                secret = uri.getQueryParameter("secret")?.takeIf { it.isNotEmpty() },
                types = types,
            )
        }
    }
}
