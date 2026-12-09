package com.leafvibe.leafstats.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.text.DecimalFormat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext

data class IndicatorDefinition(
    val id: String,
    val title: String,
    val category: String,
    val description: String,
    val unit: String,
    val decimals: Int = 1
)

data class DataPoint(val year: Int, val value: Double)

data class IndicatorResult(
    val definition: IndicatorDefinition,
    val points: List<DataPoint>,
    val source: String = "Banque mondiale",
    val fromCache: Boolean = false
) {
    val latest: DataPoint? get() = points.lastOrNull()
    val previous: DataPoint? get() = points.getOrNull(points.lastIndex - 1)
    val change: Double? get() = if (latest != null && previous != null) latest!!.value - previous!!.value else null
    fun formatted(value: Double): String {
        val pattern = if (definition.decimals == 0) "#,##0" else "#,##0." + "0".repeat(definition.decimals)
        return DecimalFormat(pattern).format(value) + definition.unit
    }
}

object OfficialIndicators {
    val all = listOf(
        IndicatorDefinition("SL.UEM.TOTL.ZS", "Chômage", "Emploi", "Part de la population active au chômage", " %"),
        IndicatorDefinition("NY.GDP.MKTP.KD.ZG", "Croissance du PIB", "Économie", "Évolution annuelle du produit intérieur brut réel", " %"),
        IndicatorDefinition("FP.CPI.TOTL.ZG", "Inflation", "Économie", "Variation annuelle de l'indice des prix à la consommation", " %"),
        IndicatorDefinition("SP.POP.TOTL", "Population", "Population", "Population totale estimée", " hab.", 0),
        IndicatorDefinition("SP.DYN.LE00.IN", "Espérance de vie", "Santé", "Espérance de vie à la naissance", " ans"),
        IndicatorDefinition("IT.NET.USER.ZS", "Accès à Internet", "Numérique", "Part de la population utilisant Internet", " %")
    )
}

class WorldBankRepository(context: Context) {
    private val preferences = context.getSharedPreferences("leafstats_official_cache", Context.MODE_PRIVATE)

    suspend fun loadFrance(): Pair<List<IndicatorResult>, Boolean> = coroutineScope {
        val cached = readCache()
        try {
            val fresh = OfficialIndicators.all.map { definition ->
                async { fetch(definition) }
            }.awaitAll()
            saveCache(fresh)
            fresh to false
        } catch (_: Exception) {
            if (cached.isNotEmpty()) cached.map { it.copy(fromCache = true) } to true
            else throw IllegalStateException("Connexion indisponible et aucune donnée enregistrée.")
        }
    }

    private suspend fun fetch(definition: IndicatorDefinition): IndicatorResult = withContext(Dispatchers.IO) {
        val endpoint = "https://api.worldbank.org/v2/country/FRA/indicator/${definition.id}?format=json&per_page=30"
        val connection = (URL(endpoint).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 12000
            readTimeout = 15000
            setRequestProperty("Accept", "application/json")
            setRequestProperty("User-Agent", "LeafStats-Android/0.2")
        }
        try {
            val response = connection.inputStream.bufferedReader().use { it.readText() }
            val root = JSONArray(response)
            val rows = if (root.length() > 1 && !root.isNull(1)) root.getJSONArray(1) else JSONArray()
            val points = buildList {
                for (i in 0 until rows.length()) {
                    val row = rows.optJSONObject(i) ?: continue
                    if (row.isNull("value")) continue
                    val year = row.optString("date").toIntOrNull() ?: continue
                    val value = row.optDouble("value", Double.NaN)
                    if (value.isFinite()) add(DataPoint(year, value))
                }
            }.sortedBy { it.year }
            if (points.isEmpty()) throw IllegalStateException("Aucune observation pour ${definition.title}")
            IndicatorResult(definition, points)
        } finally {
            connection.disconnect()
        }
    }

    private fun saveCache(results: List<IndicatorResult>) {
        val array = JSONArray()
        results.forEach { result ->
            val item = JSONObject()
            item.put("id", result.definition.id)
            val values = JSONArray()
            result.points.forEach { point ->
                values.put(JSONObject().put("year", point.year).put("value", point.value))
            }
            item.put("points", values)
            array.put(item)
        }
        preferences.edit().putString("world_bank_france", array.toString()).apply()
    }

    private fun readCache(): List<IndicatorResult> {
        val raw = preferences.getString("world_bank_france", null) ?: return emptyList()
        return try {
            val array = JSONArray(raw)
            buildList {
                for (i in 0 until array.length()) {
                    val item = array.getJSONObject(i)
                    val definition = OfficialIndicators.all.firstOrNull { it.id == item.optString("id") } ?: continue
                    val values = item.getJSONArray("points")
                    val points = buildList {
                        for (j in 0 until values.length()) {
                            val point = values.getJSONObject(j)
                            add(DataPoint(point.getInt("year"), point.getDouble("value")))
                        }
                    }
                    if (points.isNotEmpty()) add(IndicatorResult(definition, points, fromCache = true))
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }
}
