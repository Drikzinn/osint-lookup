package com.piwi.osintlookup.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * Consulta ao Discord por username ou por snowflake.
 *
 * Estratégia em cadeia, sempre registrada para exibição na UI:
 *  1. Texto com 17 a 20 dígitos: tenta o objeto do usuário por ID.
 *  2. Username: tenta os endpoints não documentados do próprio cliente.
 *  3. Nada responde: mostra o que aconteceu em vez de fingir resposta.
 */
object DiscordLookup {

    private const val API = "https://discord.com/api/v10"

    private fun looksLikeSnowflake(text: String) = text.length in 17..20 && text.all { it.isDigit() }

    private fun utcLabel(millis: Long): String =
        SimpleDateFormat("dd/MM/yyyy 'às' HH:mm 'UTC'", Locale("pt", "BR"))
            .apply { timeZone = TimeZone.getTimeZone("UTC") }
            .format(Date(millis))

    private fun parseUser(body: String): DiscordUser? {
        if (body.isBlank()) return null
        return runCatching {
            val json = JSONObject(body)
            if (json.optString("id").isBlank()) null else DiscordUser.parse(json)
        }.getOrNull()
    }

    private fun attemptFor(label: String, result: HttpResult): Attempt {
        val detail = when {
            result.error != null -> "falha de rede: ${result.error}"
            result.status == 401 -> "401 Unauthorized: este endpoint exige token"
            result.status == 403 -> "403 Forbidden: restrito"
            result.status == 404 -> "404: nada encontrado neste endpoint"
            result.status == 429 -> "429 rate limit"
            result.ok -> "200 OK, corpo de ${result.body.length} caracteres"
            else -> "HTTP ${result.status}"
        }
        return Attempt(label, result.status, detail)
    }

    private fun fail(query: String, attempts: List<Attempt>, message: String) =
        DiscordLookupResult(query, false, null, attempts, message)

    /** Valida um token de usuário e devolve uma frase legível. */
    suspend fun whoAmI(token: String): String = withContext(Dispatchers.IO) {
        if (token.isBlank()) return@withContext ""
        val result = Http.get("$API/users/@me", token, "application/json")
        val user = parseUser(result.body)
        when {
            user != null -> "Token ativo: ${user.displayName} (${user.id ?: "?"})"
            result.status == 401 -> "Token recusado (401). Copie o valor inteiro, sem espaços."
            result.status == 429 -> "Rate limit (429) mesmo com o token atual."
            else -> "Não foi possível validar o token (HTTP ${result.status})."
        }
    }

    suspend fun lookup(query: String, token: String?): DiscordLookupResult =
        withContext(Dispatchers.IO) {
            val attempts = mutableListOf<Attempt>()
            val auth = token?.takeIf { it.isNotBlank() }
            val clean = query.trim()

            if (clean.isEmpty()) {
                return@withContext fail(
                    clean,
                    listOf(Attempt("validação", 0, "Consulta vazia.")),
                    "Digite um username ou um snowflake."
                )
            }

            // Formato legado "nome#1234".
            val isLegacy = clean.contains('#')
            val namePart = if (isLegacy) clean.substringBeforeLast('#') else clean
            if (isLegacy) {
                attempts += Attempt(
                    "parse", 0,
                    "Formato legado detectado: \"$namePart\" com discriminador " +
                        "#${clean.substringAfterLast('#')}."
                )
            }

            // 1. Snowflake: objeto direto do usuário.
            if (looksLikeSnowflake(clean)) {
                val direct = Http.get("$API/users/$clean", auth, "application/json")
                attempts += attemptFor("GET /users/{id}", direct)
                parseUser(direct.body)?.let { user ->
                    return@withContext DiscordLookupResult(
                        query = clean,
                        found = true,
                        user = user,
                        attempts = attempts,
                        message = "Usuário obtido da API v10 pelo ID."
                    )
                }
                val created = DiscordUser.snowflakeTime(clean)
                return@withContext fail(
                    clean,
                    attempts,
                    "O ID \"$clean\" não devolveu objeto de usuário: a conta foi deletada ou o " +
                        "endpoint exige autenticação. Ainda assim a data de criação da conta é " +
                        "derivável dos bits do snowflake: " +
                        (created?.let { utcLabel(it) } ?: "indisponível.")
                )
            }

            if (namePart.isBlank()) {
                return@withContext fail(clean, attempts, "Nada utilizável na consulta.")
            }

            val encoded = runCatching { URLEncoder.encode(namePart, "UTF-8") }.getOrDefault(namePart)

            // 2. Endpoint de username usado pelo próprio cliente.
            val byUsername = Http.get(
                "$API/users/-/username/$encoded",
                auth,
                "application/json"
            )
            attempts += attemptFor("GET /users/-/username/{nome}", byUsername)
            parseUser(byUsername.body)?.let { user ->
                return@withContext DiscordLookupResult(
                    query = clean,
                    found = true,
                    user = user,
                    attempts = attempts,
                    message = "Usuário resolvido pelo endpoint de username do cliente."
                )
            }

            // 3. Endpoint de atribuição de username.
            val unique = Http.get(
                "$API/unique-username/username-attribution-types?username=$encoded",
                auth,
                "application/json"
            )
            attempts += attemptFor("GET /unique-username/username-attribution-types", unique)
            if (unique.ok && unique.body.trim().startsWith("[")) {
                return@withContext fail(
                    clean,
                    attempts,
                    "O endpoint respondeu ${unique.body.take(160)} para \"$namePart\": confirma " +
                        "os tipos de nome em uso, mas não entrega o objeto do usuário sem " +
                        "autenticação. Salve um token no campo Token e tente de novo."
                )
            }

            // 4. Repetição única após rate limit.
            if (attempts.any { it.httpStatus == 429 }) {
                delay(1500)
                val retry = Http.get("$API/users/-/username/$encoded", auth, "application/json")
                attempts += attemptFor("repetição após rate limit", retry)
                parseUser(retry.body)?.let { user ->
                    return@withContext DiscordLookupResult(
                        query = clean,
                        found = true,
                        user = user,
                        attempts = attempts,
                        message = "Usuário resolvido após nova tentativa."
                    )
                }
            }

            fail(
                clean,
                attempts,
                "Nenhuma fonte pública devolveu o objeto para \"$namePart\". Os endpoints sem " +
                    "token são limitados: o username continua útil como identificador para " +
                    "cruzar com outros serviços."
            )
        }
}
