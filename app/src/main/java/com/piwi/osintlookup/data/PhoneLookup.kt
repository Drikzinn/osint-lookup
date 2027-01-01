package com.piwi.osintlookup.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/**
 * Análise de número.
 *
 * Tudo que é determinístico (normalização, país por DDI, comprimento, DDD BR,
 * fuso e hora local) é calculado offline. A checagem de existência no WhatsApp
 * é heurística e é rotulada como tal na UI.
 */
object PhoneLookup {

    /** País usado quando o DDI não casa com nada da tabela. */
    private val UNKNOWN = Country("", "??", "País não reconhecido", "UTC")

    private const val ACCEPT_HTML =
        "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8"

    private fun buildJson(result: PhoneResult): String {
        val obj = JSONObject()
        obj.put("entrada", result.rawInput)
        obj.put("pais", result.countryName)
        obj.put("iso2", result.countryCode)
        obj.put("ddi", result.dialCode)
        obj.put("e164", result.e164)
        obj.put("formatoInternacional", result.internationalFormat)
        obj.put("formatoNacional", result.nationalFormat)
        obj.put("totalDigitos", result.totalDigits)
        obj.put("e164Valido", result.validE164)
        obj.put("tipo", result.lineTypeGuess)
        obj.put("comprimento", result.lengthVerdict)
        obj.put("dddRegiao", result.dddRegion ?: "não aplicável")
        obj.put("fusos", JSONArray(result.timezones))
        obj.put("horaLocal", result.localDateTimeText)
        obj.put("utc", result.utcOffsetText)
        obj.put("waMe", result.waMeUrl)
        obj.put("linkCompartilhamento", result.apiShareUrl)
        obj.put("deepLink", result.deepLinkUrl)
        obj.put(
            "checagemWhatsApp",
            if (result.presence == null) "não solicitada" else result.presence.verdict
        )
        obj.put("observacoes", JSONArray(result.notes))
        return obj.toString(2)
    }

    /** Checagem heurística pelo HTML público do WhatsApp Web. */
    private fun presenceCheck(e164: String): PresenceCheck {
        if (e164.isBlank()) {
            return PresenceCheck(0, false, false, "Sem E.164 válido para checar.")
        }
        val res = Http.get("https://web.whatsapp.com/send?phone=$e164", accept = ACCEPT_HTML)
        if (res.error != null) {
            return PresenceCheck(res.status, false, false, "Checagem não realizada: ${res.error}")
        }
        val body = res.body
        val hasJid = body.contains("$e164@s.whatsapp.net")
        val foundNumber = body.contains(e164)

        val verdict = when {
            hasJid ->
                "A página citou o JID $e164@s.whatsapp.net: forte indício de linha registrada."
            foundNumber ->
                "A página repetiu o número informado, mas sem expor o JID: indício fraco."
            body.contains("Phone Number Shared") ->
                "A página carregou o template de compartilhamento de número: neutro."
            res.status == 429 || res.status == 403 ->
                "WhatsApp limitou a requisição (HTTP ${res.status}): nada conclusivo."
            else ->
                "Nenhum indício de registro nesta checagem. Isso não confirma ausência: o " +
                    "WhatsApp pode exigir login ou limitar requisições anônimas."
        }
        return PresenceCheck(res.status, foundNumber, hasJid, verdict)
    }

    suspend fun analyze(
        rawInput: String,
        manualIso: String? = null,
        checkPresence: Boolean = true
    ): PhoneResult = withContext(Dispatchers.IO) {

        val notes = mutableListOf<String>()
        val digits = PhoneMeta.sanitize(rawInput)
        val hadPlus = PhoneMeta.hadPlus(rawInput)

        if (digits.isEmpty()) {
            val empty = PhoneResult(
                rawInput = rawInput,
                countryName = "—",
                dialCode = "",
                countryCode = "??",
                e164 = "",
                internationalFormat = "—",
                nationalFormat = "—",
                timezones = emptyList(),
                localTimeText = "—",
                localDateTimeText = "—",
                utcOffsetText = "—",
                lineTypeGuess = "Sem dígitos informados",
                lengthVerdict = "Sem dígitos informados",
                dddRegion = null,
                totalDigits = 0,
                validE164 = false,
                waMeUrl = "",
                apiShareUrl = "",
                deepLinkUrl = "",
                presence = null,
                notes = listOf("Nenhum dígito no campo. Informe o número com o DDI."),
                rawJson = "{}"
            )
            return@withContext empty.copy(rawJson = buildJson(empty))
        }

        val country = manualIso?.trim()?.let { PhoneMeta.byIso(it) }
            ?: PhoneMeta.detect(digits)
            ?: UNKNOWN

        if (manualIso != null && manualIso.isNotBlank()) {
            notes += "País fixado manualmente em ${country.namePt} (${country.iso2})."
        } else if (country === UNKNOWN) {
            notes += "O DDI informado não consta na tabela local: não foi possível fixar país " +
                "nem fuso. A análise usa apenas os dígitos como foram digitados."
        }

        if (!hadPlus && !rawInput.trim().startsWith("00") && country.dialCode.isNotBlank()) {
            notes += "Nenhum \"+\" no início: assumi que o DDI já foi informado. Sem DDI o país " +
                "não é determinável com segurança."
        }

        val national = PhoneMeta.nationalPart(digits, country)
        val e164 =
            if (country.dialCode.isBlank()) digits else PhoneMeta.e164(national, country)
        val validE164 = e164.length in 8..15

        if (!validE164) {
            notes += "E.164 com $e164 dígitos: o padrão internacional aceita de 8 a 15."
        }

        val dddRegion = if (country.iso2 == "BR") {
            val region = PhoneMeta.brDdd(national)
            if (region == null) {
                notes += "DDD \"${national.take(2)}\" não consta na tabela de DDDs do Brasil."
                null
            } else {
                "DDD ${national.take(2)}: $region"
            }
        } else null

        val presence = if (checkPresence) presenceCheck(e164) else null

        val result = PhoneResult(
            rawInput = rawInput,
            countryName = country.namePt,
            dialCode = country.dialCode,
            countryCode = country.iso2,
            e164 = e164,
            internationalFormat = PhoneMeta.formatInternational(country, national),
            nationalFormat = PhoneMeta.formatNational(country, national),
            timezones = PhoneMeta.zonesFor(country),
            localTimeText = PhoneMeta.localTimeText(country),
            localDateTimeText = PhoneMeta.localDateTimeText(country),
            utcOffsetText = PhoneMeta.utcOffsetText(country),
            lineTypeGuess = PhoneMeta.guessLineType(country, national),
            lengthVerdict = PhoneMeta.lengthVerdict(country, national),
            dddRegion = dddRegion,
            totalDigits = digits.length,
            validE164 = validE164,
            waMeUrl = if (e164.isBlank()) "" else "https://wa.me/$e164",
            apiShareUrl = if (e164.isBlank()) "" else "https://api.whatsapp.com/send?phone=$e164",
            deepLinkUrl = if (e164.isBlank()) "" else "whatsapp://send?phone=$e164",
            presence = presence,
            notes = notes,
            rawJson = "{}"
        )

        result.copy(rawJson = buildJson(result))
    }
}
