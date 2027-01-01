package com.piwi.osintlookup.data

import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs

/**
 * Metadados offline de prefixo telefônico.
 * nationalMin/nationalMax = comprimento em plano nacional (sem o DDI). Quando nulos,
 * o app diz que o tipo é indeterminável em vez de inventar.
 */
data class Country(
    val dialCode: String,
    val iso2: String,
    val namePt: String,
    val zone: String,
    val nationalMin: Int? = null,
    val nationalMax: Int? = null,
    val mobileDigits: Int? = null,
    val fixedDigits: Int? = null
)

object PhoneMeta {

    private fun c(
        dial: String, iso: String, name: String, zone: String,
        min: Int? = null, max: Int? = null, mob: Int? = null, fix: Int? = null
    ) = Country(dial, iso, name, zone, min, max, mob, fix)

    private val COUNTRIES: List<Country> = listOf(
        c("55", "BR", "Brasil", "America/Sao_Paulo", 10, 11, 11, 10),
        c("1", "US", "Estados Unidos / Canadá", "America/New_York", 10, 10),
        c("351", "PT", "Portugal", "Europe/Lisbon", 9, 9),
        c("34", "ES", "Espanha", "Europe/Madrid", 9, 9),
        c("33", "FR", "França", "Europe/Paris", 9, 9),
        c("49", "DE", "Alemanha", "Europe/Berlin"),
        c("39", "IT", "Itália", "Europe/Rome", 9, 10),
        c("44", "GB", "Reino Unido", "Europe/London", 9, 10),
        c("54", "AR", "Argentina", "America/Argentina/Buenos_Aires", 10, 10),
        c("52", "MX", "México", "America/Mexico_City", 10, 10),
        c("56", "CL", "Chile", "America/Santiago", 9, 9),
        c("57", "CO", "Colômbia", "America/Bogota", 10, 10),
        c("51", "PE", "Peru", "America/Lima", 9, 9),
        c("58", "VE", "Venezuela", "America/Caracas", 10, 10),
        c("595", "PY", "Paraguai", "America/Asuncion", 9, 9),
        c("598", "UY", "Uruguai", "America/Montevideo", 8, 8),
        c("591", "BO", "Bolívia", "America/La_Paz", 8, 8),
        c("593", "EC", "Equador", "America/Guayaquil", 9, 9),
        c("7", "RU", "Rússia / Cazaquistão", "Europe/Moscow", 10, 10),
        c("90", "TR", "Turquia", "Europe/Istanbul", 10, 10),
        c("81", "JP", "Japão", "Asia/Tokyo", 9, 10),
        c("86", "CN", "China", "Asia/Shanghai", 7, 11),
        c("91", "IN", "Índia", "Asia/Kolkata", 10, 10),
        c("971", "AE", "Emirados Árabes Unidos", "Asia/Dubai", 9, 9),
        c("966", "SA", "Arábia Saudita", "Asia/Riyadh", 9, 9),
        c("27", "ZA", "África do Sul", "Africa/Johannesburg", 9, 9),
        c("234", "NG", "Nigéria", "Africa/Lagos", 7, 10),
        c("244", "AO", "Angola", "Africa/Luanda", 9, 9),
        c("258", "MZ", "Moçambique", "Africa/Maputo", 9, 9),
        c("61", "AU", "Austrália", "Australia/Sydney", 9, 9),
        c("64", "NZ", "Nova Zelândia", "Pacific/Auckland", 8, 10)
    )

    /** DDD brasileiro -> região. Codificado em uma string para caber pouco. */
    private const val BR_RAW =
        "11=SP capital e RM|12=SP Vale do Paraíba|13=SP Santos|14=SP Bauru|15=SP Sorocaba|" +
        "16=SP Ribeirão Preto|17=SP São José do Rio Preto|18=SP Presidente Prudente|19=SP Campinas|" +
        "21=RJ capital|22=RJ interior|24=RJ Volta Redonda|27=ES Vitória e região|" +
        "28=ES Cachoeiro de Itapemirim|31=MG Belo Horizonte|32=MG Juiz de Fora|" +
        "33=MG Governador Valadares|34=MG Uberaba e Uberlândia|35=MG Poços de Caldas|" +
        "37=MG Divinópolis|38=MG Montes Claros|41=PR Curitiba|42=PR Ponta Grossa|43=PR Londrina|" +
        "44=PR Maringá|45=PR Cascavel e Foz do Iguaçu|46=PR Francisco Beltrão|" +
        "47=SC Joinville e Blumenau|48=SC Florianópolis|49=SC Chapecó e Criciúma|" +
        "51=RS Porto Alegre|53=RS Pelotas|54=RS Caxias do Sul|55=RS Santa Maria|" +
        "61=DF Brasília e entorno goiano|62=GO Goiânia|63=TO Palmas|64=GO Rio Verde e região|" +
        "65=MT Cuiabá|66=MT Rondonópolis e Sinop|67=MS Campo Grande|68=AC Rio Branco|" +
        "69=RO Porto Velho|71=BA Salvador|73=BA Ilhéus e região sul|74=BA Juazeiro|" +
        "75=BA Feira de Santana|77=BA Vitória da Conquista|79=SE Aracaju|81=PE Recife|" +
        "82=AL Maceió|83=PB João Pessoa|84=RN Natal|85=CE Fortaleza|86=PI Teresina|" +
        "87=PI interior|88=CE interior|89=PI interior|91=PA Belém|92=AM Manaus e região|" +
        "93=PA região do Tapajós|94=PA Marabá|95=RR Boa Vista|96=AP Macapá|97=AM interior|" +
        "98=MA São Luís e RM|99=MA interior"

    private val BR_DDDS: Map<String, String> = BR_RAW.split("|").mapNotNull { par ->
        val i = par.indexOf('=')
        if (i <= 0) null else par.substring(0, i) to par.substring(i + 1)
    }.toMap()

    private fun z(raw: String) = raw.split("|")

    private val MULTI_ZONES: Map<String, List<String>> = mapOf(
        "BR" to z("America/Noronha|America/Belem|America/Fortaleza|America/Recife|" +
            "America/Araguaina|America/Sao_Paulo|America/Bahia|America/Campo_Grande|" +
            "America/Cuiaba|America/Porto_Velho|America/Boa_Vista|America/Manaus|" +
            "America/Eirunepe|America/Rio_Branco|America/Santarem"),
        "US" to z("America/New_York|America/Chicago|America/Denver|America/Phoenix|" +
            "America/Los_Angeles|America/Anchorage|Pacific/Honolulu"),
        "RU" to z("Europe/Kaliningrad|Europe/Moscow|Asia/Yekaterinburg|" +
            "Asia/Novosibirsk|Asia/Vladivostok|Asia/Kamchatka"),
        "AU" to z("Australia/Perth|Australia/Darwin|Australia/Brisbane|" +
            "Australia/Sydney|Australia/Adelaide")
    )

    fun countries(): List<Country> = COUNTRIES

    fun byIso(iso2: String): Country? =
        COUNTRIES.firstOrNull { it.iso2.equals(iso2.trim(), ignoreCase = true) }

    /** DDI mais longo primeiro, para casar 591 antes de 5. */
    private fun longestFirst(): List<Country> = COUNTRIES.sortedByDescending { it.dialCode.length }

    /** Reconhece o país pelo DDI que abre a sequência. */
    fun detect(digits: String): Country? {
        if (digits.isBlank()) return null
        return longestFirst().firstOrNull { ct ->
            digits.startsWith(ct.dialCode) && (digits.length - ct.dialCode.length) in 5..15
        }
    }

    fun brDdd(national: String): String? =
        if (national.length >= 2) BR_DDDS[national.take(2)] else null

    /** Remove tudo que não é dígito e trata o prefixo internacional "00". */
    fun sanitize(input: String): String {
        var d = input.filter { it.isDigit() }
        if (d.isEmpty()) return ""
        if (!input.contains('+') && d.startsWith("00")) d = d.drop(2)
        return d
    }

    fun hadPlus(input: String): Boolean = input.trim().startsWith("+")

    /** Parte nacional: retira o DDI e o "0" de trucagem. */
    fun nationalPart(digits: String, country: Country): String {
        var r = if (country.dialCode.isNotBlank() && digits.startsWith(country.dialCode))
            digits.drop(country.dialCode.length) else digits.trimStart('0')
        while (r.startsWith("0")) r = r.drop(1)
        return r
    }

    fun e164(national: String, country: Country): String = country.dialCode + national

    fun formatNational(country: Country, national: String): String {
        if (national.length < 4) return national
        if (country.iso2 == "BR") {
            return when (national.length) {
                11 -> "(${national.take(2)}) ${national.substring(2, 7)}-${national.substring(7)}"
                10 -> "(${national.take(2)}) ${national.substring(2, 6)}-${national.substring(6)}"
                else -> national.chunked(4).joinToString(" ")
            }
        }
        if (country.iso2 == "PT" && national.length == 9) {
            return "${national.take(3)} ${national.substring(3, 6)} ${national.substring(6)}"
        }
        return national.chunked(3).joinToString(" ")
    }

    fun formatInternational(country: Country, national: String): String {
        val f = formatNational(country, national)
        return if (country.dialCode.isBlank()) f else "+${country.dialCode} $f"
    }

    fun lengthVerdict(country: Country, national: String): String {
        val min = country.nationalMin
        val max = country.nationalMax
        if (min == null || max == null) {
            return "Comprimento não conferível: ${country.namePt} não padroniza faixas fixas " +
                "(informado: ${national.length} dígitos)"
        }
        return if (national.length in min..max) {
            "Comprimento válido para ${country.namePt}: $min a $max dígitos em plano nacional"
        } else {
            "Comprimento fora do padrão de ${country.namePt}: ${national.length} dígitos, " +
                "esperado $min a $max"
        }
    }

    fun guessLineType(country: Country, national: String): String {
        if (national.isEmpty()) return "Sem dígitos para avaliar"
        if (country.iso2 == "BR") {
            return when {
                national.length == 11 && national[2] == '9' ->
                    "Celular (móvel): 11 dígitos, com o nono dígito após o DDD"
                national.length == 11 && national[2] == '0' ->
                    "Serviço (0800/0300/0500 etc.): o primeiro dígito da parte local é 0"
                national.length == 11 ->
                    "Provável linha fixa: 11 dígitos sem o nono dígito (ou DDD a mais)"
                national.length == 10 ->
                    "Padrão de 10 dígitos: linha fixa, ou móvel sem o nono dígito"
                else ->
                    "Tipo indeterminável: ${national.length} dígitos foge do padrão BR (10 ou 11)"
            }
        }
        val mob = country.mobileDigits
        val fix = country.fixedDigits
        return when {
            mob != null && fix != null && national.length == mob ->
                "Casa com o comprimento móvel de ${country.namePt} ($mob dígitos), mas o país não " +
                    "reserva faixas distintas: não é confirmação"
            mob != null && fix != null && national.length == fix ->
                "Casa com o comprimento de linha fixa de ${country.namePt} ($fix dígitos), mas o " +
                    "país não reserva faixas distintas: não é confirmação"
            else ->
                "Tipo indeterminável: ${national.length} dígitos não casa com os comprimentos " +
                    "conhecidos de ${country.namePt}"
        }
    }

    fun zoneOf(country: Country): ZoneId =
        runCatching { ZoneId.of(country.zone) }.getOrDefault(ZoneId.of("UTC"))

    fun zonesFor(country: Country): List<String> =
        ((MULTI_ZONES[country.iso2].orEmpty()) + country.zone).distinct()

    fun localTimeText(country: Country): String =
        ZonedDateTime.now(zoneOf(country)).format(DateTimeFormatter.ofPattern("HH:mm"))

    fun localDateTimeText(country: Country): String =
        ZonedDateTime.now(zoneOf(country))
            .format(DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm:ss", Locale("pt", "BR")))

    fun utcOffsetText(country: Country): String {
        val now = ZonedDateTime.now(zoneOf(country))
        val total = now.offset.totalSeconds / 60
        val sign = if (total < 0) "-" else "+"
        val a = abs(total)
        val dst = runCatching { zoneOf(country).rules.isDaylightSavings(now.toInstant()) }
            .getOrDefault(false)
        return "UTC$sign${(a / 60).toString().padStart(2, '0')}:${(a % 60).toString().padStart(2, '0')}" +
            if (dst) " · horário de verão ativo" else ""
    }
}
