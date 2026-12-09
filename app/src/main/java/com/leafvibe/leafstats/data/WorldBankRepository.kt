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

data class Country(val code: String, val name: String) {
    companion object {
        val FRANCE = Country("FRA", "France")
    }
}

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
    fun formatted(value: Double): String {
        val pattern = if (definition.decimals == 0) "#,##0" else "#,##0." + "0".repeat(definition.decimals)
        return DecimalFormat(pattern).format(value) + definition.unit
    }
}

object OfficialIndicators {
    val all = listOf(
        IndicatorDefinition("SL.UEM.TOTL.ZS", "Taux de chômage", "Emploi", "Part de la population active au chômage", " %"),
        IndicatorDefinition("SL.EMP.TOTL.SP.ZS", "Taux d'emploi", "Emploi", "Part de la population en âge de travailler qui occupe un emploi", " %"),
        IndicatorDefinition("SL.TLF.CACT.ZS", "Participation au marché du travail", "Emploi", "Part de la population en âge de travailler active", " %"),
        IndicatorDefinition("NY.GDP.MKTP.KD.ZG", "Croissance du PIB", "Économie", "Évolution annuelle du produit intérieur brut réel", " %"),
        IndicatorDefinition("NY.GDP.PCAP.CD", "PIB par habitant", "Économie", "Produit intérieur brut par habitant en dollars courants", " $", 0),
        IndicatorDefinition("FP.CPI.TOTL.ZG", "Inflation", "Économie", "Variation annuelle de l'indice des prix à la consommation", " %"),
        IndicatorDefinition("FS.AST.PRVT.GD.ZS", "Crédit bancaire au privé", "Finance", "Crédit intérieur fourni au secteur privé en part du PIB", " %"),
        IndicatorDefinition("SP.POP.TOTL", "Population totale", "Population", "Population totale estimée", " hab.", 0),
        IndicatorDefinition("SP.DYN.LE00.IN", "Espérance de vie", "Santé", "Espérance de vie à la naissance", " ans"),
        IndicatorDefinition("SE.SEC.ENRR", "Scolarisation secondaire", "Éducation", "Taux brut de scolarisation dans le secondaire", " %"),
        IndicatorDefinition("EG.FEC.RNEW.ZS", "Énergies renouvelables", "Environnement", "Part des énergies renouvelables dans la consommation finale", " %"),
        IndicatorDefinition("EN.ATM.CO2E.PC", "Émissions de CO₂ par habitant", "Environnement", "Émissions de CO₂ en tonnes par habitant", " t"),
        IndicatorDefinition("IT.NET.USER.ZS", "Utilisation d'Internet", "Numérique", "Part de la population utilisant Internet", " %")
    )
}

class WorldBankRepository(context: Context) {
    private val preferences = context.getSharedPreferences("leafstats_official_cache", Context.MODE_PRIVATE)

    val countries = Companion.countries

    suspend fun loadCountry(country: Country): Pair<List<IndicatorResult>, Boolean> = coroutineScope {
        val cached = readCache(country)
        val fetched = OfficialIndicators.all.map { definition ->
            async { runCatching { fetch(country, definition) }.getOrNull() }
        }.awaitAll().filterNotNull()
        if (fetched.isEmpty() && cached.isEmpty()) {
            throw IllegalStateException("Connexion indisponible et aucune donnée enregistrée pour ${country.name}.")
        }
        val freshById = fetched.associateBy { it.definition.id }
        val merged = OfficialIndicators.all.mapNotNull { definition ->
            freshById[definition.id] ?: cached.firstOrNull { it.definition.id == definition.id }?.copy(fromCache = true)
        }
        saveCache(country, merged)
        merged to (fetched.size < OfficialIndicators.all.size)
    }

    private suspend fun fetch(country: Country, definition: IndicatorDefinition): IndicatorResult = withContext(Dispatchers.IO) {
        val endpoint = "https://api.worldbank.org/v2/country/${country.code}/indicator/${definition.id}?format=json&per_page=70"
        val connection = (URL(endpoint).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 12000
            readTimeout = 18000
            setRequestProperty("Accept", "application/json")
            setRequestProperty("User-Agent", "LeafStats-Android/0.3")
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

    private fun cacheKey(country: Country) = "world_bank_${country.code}"

    private fun saveCache(country: Country, results: List<IndicatorResult>) {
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
        preferences.edit().putString(cacheKey(country), array.toString()).apply()
    }

    private fun readCache(country: Country): List<IndicatorResult> {
        val raw = preferences.getString(cacheKey(country), null) ?: return emptyList()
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

    companion object {
        val countries = listOf(
            Country.FRANCE,
            Country("DEU", "Allemagne"),
            Country("ESP", "Espagne"),
            Country("ITA", "Italie"),
            Country("GBR", "Royaume-Uni"),
            Country("USA", "États-Unis"),
            Country("CAN", "Canada"),
            Country("BRA", "Brésil"),
            Country("JPN", "Japon"),
            Country("CHN", "Chine"),
            Country("IND", "Inde"),
            Country("AUS", "Australie")
        )
    }
}
