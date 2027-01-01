package com.piwi.osintlookup.data

import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

/** Resultado cru de uma requisição HTTP. A interpretação é de quem chama. */
data class HttpResult(
    val url: String,
    val status: Int,
    val body: String,
    val error: String?,
    val contentType: String
) {
    val ok: Boolean get() = status in 200..299
}

object Http {

    private const val MAX = 400_000

    private val UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 " +
        "(KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36"

    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .callTimeout(30, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    /** GET síncrono. Chamar dentro de Dispatchers.IO. Nunca lança exceção. */
    fun get(url: String, token: String? = null, accept: String = "*/*"): HttpResult {
        val b = Request.Builder().url(url)
            .header("User-Agent", UA)
            .header("Accept", accept)
            .header("Accept-Language", "pt-BR,pt;q=0.9,en;q=0.8")
        if (!token.isNullOrBlank()) b.header("Authorization", token.trim())
        return try {
            client.newCall(b.build()).execute().use { r ->
                HttpResult(
                    url,
                    r.code,
                    r.body?.string().orEmpty().take(MAX),
                    null,
                    r.header("Content-Type").orEmpty()
                )
            }
        } catch (t: Throwable) {
            HttpResult(url, 0, "", "${t.javaClass.simpleName}: ${t.message}", "")
        }
    }
}
