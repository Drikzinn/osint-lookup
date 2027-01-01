package com.piwi.osintlookup.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * Histórico das últimas consultas, guardado em SharedPreferences como array JSON.
 * Sem banco: são no máximo 100 itens de texto.
 */
object HistoryStore {

    private const val PREFS = "osint_history"
    private const val KEY = "items"
    private const val MAX_ITEMS = 100

    private fun prefsOf(context: Context) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun fromJson(obj: JSONObject): HistoryItem? = runCatching {
        HistoryItem(
            id = obj.optString("id", ""),
            kind = obj.optString("tipo", ""),
            query = obj.optString("consulta", ""),
            summary = obj.optString("resumo", ""),
            detailJson = obj.optJSONObject("detalhe")?.toString(2).orEmpty(),
            timestamp = obj.optLong("timestamp", 0L)
        )
    }.getOrNull()

    fun all(context: Context): List<HistoryItem> {
        val raw = prefsOf(context).getString(KEY, null) ?: return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            val list = ArrayList<HistoryItem>(array.length())
            for (i in 0 until array.length()) {
                array.optJSONObject(i)?.let { fromJson(it)?.let(list::add) }
            }
            list.sortedByDescending { it.timestamp }
        }.getOrDefault(emptyList())
    }

    fun add(context: Context, item: HistoryItem) {
        val merged = (all(context) + item)
            .distinctBy { it.kind to it.query }
            .sortedByDescending { it.timestamp }
            .take(MAX_ITEMS)
        save(context, merged)
    }

    fun remove(context: Context, id: String) {
        save(context, all(context).filterNot { it.id == id })
    }

    fun clear(context: Context) = save(context, emptyList())

    private fun save(context: Context, items: List<HistoryItem>) {
        val array = JSONArray()
        items.forEach { item ->
            runCatching { JSONObject(item.toJson()) }.getOrNull()?.let(array::put)
        }
        prefsOf(context).edit().putString(KEY, array.toString()).apply()
    }
}

/** Guardado simples do token do Discord e do país preferido. */
object Prefs {

    private const val FILE = "osint_prefs"
    private const val KEY_TOKEN = "discord_token"

    private fun prefsOf(context: Context) =
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun getToken(context: Context): String =
        prefsOf(context).getString(KEY_TOKEN, "").orEmpty()

    fun setToken(context: Context, value: String) {
        prefsOf(context).edit().putString(KEY_TOKEN, value.trim()).apply()
    }
}
