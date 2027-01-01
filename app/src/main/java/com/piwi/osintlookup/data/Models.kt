package com.piwi.osintlookup.data

import org.json.JSONArray
import org.json.JSONObject

/** Uma tentativa de fonte de dados, sempre exibida na UI. */
data class Attempt(val source: String, val httpStatus: Int, val detail: String)

/** Usuário do Discord. Tudo que é opcional de verdade é opcional. */
data class DiscordUser(
    val id: String? = null,
    val username: String? = null,
    val globalName: String? = null,
    val discriminator: String? = null,
    val avatarHash: String? = null,
    val bannerHash: String? = null,
    val accentColor: Int? = null,
    val publicFlags: Int? = null,
    val premiumType: Int? = null,
    val createdAtUtcMillis: Long? = null,
    val rawJson: String = "{}"
) {
    val displayName: String get() = globalName ?: username ?: id ?: "Sem nome"

    val tag: String?
        get() = when {
            username.isNullOrBlank() -> null
            discriminator.isNullOrBlank() || discriminator == "0" -> username
            else -> "$username#$discriminator"
        }

    val avatarUrl: String?
        get() {
            val h = avatarHash?.takeIf { it.isNotBlank() } ?: return null
            val ext = if (h.startsWith("a_")) "gif" else "png"
            return "https://cdn.discordapp.com/avatars/$id/$h.$ext?size=256"
        }

    val defaultAvatarUrl: String
        get() {
            val i = ((id?.toLongOrNull() ?: 0L) ushr 22) % 6
            return "https://cdn.discordapp.com/embed/avatars/$i.png"
        }

    val bannerUrl: String?
        get() {
            val h = bannerHash?.takeIf { it.isNotBlank() } ?: return null
            val ext = if (h.startsWith("a_")) "gif" else "png"
            return "https://cdn.discordapp.com/banners/$id/$h.$ext?size=512"
        }

    val profileUrl: String? get() = id?.let { "https://discord.com/users/$it" }

    companion object {
        private const val DISCORD_EPOCH = 1_420_070_400_000L

        /** Data de criação da conta derivada dos bits do snowflake. */
        fun snowflakeTime(id: String): Long? = id.toLongOrNull()?.let { (it ushr 22) + DISCORD_EPOCH }

        fun parse(json: JSONObject): DiscordUser {
            fun str(k: String): String? = json.optString(k).takeIf { it.isNotBlank() && it != "null" }
            fun int(k: String): Int? = if (json.has(k) && !json.isNull(k)) json.optInt(k) else null
            val id = str("id")
            return DiscordUser(
                id = id,
                username = str("username"),
                globalName = str("global_name"),
                discriminator = str("discriminator"),
                avatarHash = str("avatar"),
                bannerHash = str("banner"),
                accentColor = int("accent_color"),
                publicFlags = int("public_flags"),
                premiumType = int("premium_type"),
                createdAtUtcMillis = id?.let { snowflakeTime(it) },
                rawJson = json.toString(2)
            )
        }
    }
}

/** Estado de uma consulta ao Discord. */
data class DiscordLookupResult(
    val query: String,
    val found: Boolean,
    val user: DiscordUser?,
    val attempts: List<Attempt>,
    val message: String
)

/** Resultado da análise de um número. */
data class PhoneResult(
    val rawInput: String,
    val countryName: String,
    val dialCode: String,
    val countryCode: String,
    val e164: String,
    val internationalFormat: String,
    val nationalFormat: String,
    val timezones: List<String>,
    val localTimeText: String,
    val localDateTimeText: String,
    val utcOffsetText: String,
    val lineTypeGuess: String,
    val lengthVerdict: String,
    val dddRegion: String?,
    val totalDigits: Int,
    val validE164: Boolean,
    val waMeUrl: String,
    val apiShareUrl: String,
    val deepLinkUrl: String,
    val presence: PresenceCheck?,
    val notes: List<String>,
    val rawJson: String
)

/** Checagem heurística de existência no WhatsApp. */
data class PresenceCheck(
    val httpStatus: Int,
    val pageFoundNumber: Boolean,
    val pageHasWhatsappJid: Boolean,
    val verdict: String
)

/** Item de histórico persistido localmente. */
data class HistoryItem(
    val id: String,
    val kind: String,
    val query: String,
    val summary: String,
    val detailJson: String,
    val timestamp: Long
) {
    fun toJson(): String {
        val o = JSONObject()
        o.put("id", id); o.put("tipo", kind); o.put("consulta", query)
        o.put("resumo", summary); o.put("timestamp", timestamp)
        o.put("detalhe", runCatching { JSONObject(detailJson) }.getOrDefault(JSONObject()))
        return o.toString(2)
    }
}

/** Serializa um PhoneResult em JSON legível. */
fun PhoneResult.toJson(): String {
    val o = JSONObject()
    o.put("entrada", rawInput)
    o.put("pais", countryName)
    o.put("iso2", countryCode)
    o.put("ddi", dialCode)
    o.put("e164", e164)
    o.put("formatoInternacional", internationalFormat)
    o.put("formatoNacional", nationalFormat)
    o.put("totalDigitos", totalDigits)
    o.put("e164Valido", validE164)
    o.put("tipo", lineTypeGuess)
    o.put("comprimento", lengthVerdict)
    o.put("dddRegiao", dddRegion ?: "não aplicável")
    o.put("fusos", JSONArray(timezones))
    o.put("horaLocal", localDateTimeText)
    o.put("utc", utcOffsetText)
    o.put("waMe", waMeUrl)
    o.put("linkCompartilhamento", apiShareUrl)
    o.put("deepLink", deepLinkUrl)
    o.put("checagemWhatsApp", presence?.verdict ?: "não solicitada")
    o.put("observacoes", JSONArray(notes))
    return o.toString(2)
}

/** Serializa um DiscordLookupResult em JSON legível. */
fun DiscordLookupResult.toJson(): String {
    val o = JSONObject()
    o.put("consulta", query)
    o.put("encontrado", found)
    o.put("mensagem", message)
    if (user != null) {
        val u = JSONObject()
        u.put("id", user.id); u.put("username", user.username)
        u.put("nomeDeExibicao", user.globalName); u.put("discriminador", user.discriminator)
        u.put("avatar", user.avatarUrl ?: user.defaultAvatarUrl)
        u.put("banner", user.bannerUrl); u.put("corDeDestaque", user.accentColor)
        u.put("publicFlags", user.publicFlags); u.put("premiumType", user.premiumType)
        u.put("criadoEmUtcMillis", user.createdAtUtcMillis)
        u.put("perfil", user.profileUrl)
        o.put("usuario", u)
    }
    o.put("tentativas", JSONArray(attempts.map {
        JSONObject().apply {
            put("fonte", it.source)
            put("http", it.httpStatus)
            put("detalhe", it.detail)
        }
    }))
    return o.toString(2)
}
