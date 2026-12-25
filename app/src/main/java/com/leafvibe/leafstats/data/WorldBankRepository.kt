package com.leafvibe.leafstats.data

import android.content.Context
import com.leafvibe.leafstats.mergeResults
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
    val decimals: Int = 1,
    /** Nature de la donnée : Observation ou Estimation (jamais de prévision
     *  présentée comme un fait ; la Banque mondiale ne fournit ici que des
     *  séries observées ou estimées, étiquetées comme telles). */
    val nature: String = "Observation"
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
        // Emploi
        IndicatorDefinition("SL.UEM.TOTL.ZS", "Taux de chômage", "Emploi", "Part de la population active au chômage", " %"),
        IndicatorDefinition("SL.UEM.1524.ZS", "Chômage des jeunes (15-24 ans)", "Emploi", "Part des jeunes actifs au chômage", " %"),
        IndicatorDefinition("SL.EMP.TOTL.SP.ZS", "Taux d'emploi", "Emploi", "Part de la population en âge de travailler qui occupe un emploi", " %"),
        IndicatorDefinition("SL.TLF.CACT.ZS", "Participation au marché du travail", "Emploi", "Part de la population en âge de travailler active", " %"),
        // Économie et prix
        IndicatorDefinition("NY.GDP.MKTP.KD.ZG", "Croissance du PIB", "Économie", "Évolution annuelle du produit intérieur brut réel", " %"),
        IndicatorDefinition("NY.GDP.PCAP.CD", "PIB par habitant", "Économie", "Produit intérieur brut par habitant en dollars courants", " $", 0),
        IndicatorDefinition("NY.GNP.PCAP.CD", "RNB par habitant", "Économie", "Revenu national brut par habitant en dollars courants", " $", 0),
        IndicatorDefinition("FP.CPI.TOTL.ZG", "Inflation (prix à la consommation)", "Prix et inflation", "Variation annuelle de l'indice des prix à la consommation", " %"),
        IndicatorDefinition("FP.CPI.TOTL", "Indice des prix à la consommation", "Prix et inflation", "Niveau des prix à la consommation, base 2010 = 100", " (2010=100)"),
        IndicatorDefinition("NY.GDP.DEFL.KD.ZG", "Inflation (déflateur du PIB)", "Prix et inflation", "Variation annuelle du déflateur du PIB", " %"),
        IndicatorDefinition("NE.EXP.GNFS.ZS", "Exportations", "Économie", "Exportations de biens et services en part du PIB", " %"),
        IndicatorDefinition("NE.IMP.GNFS.ZS", "Importations", "Économie", "Importations de biens et services en part du PIB", " %"),
        // Finance
        IndicatorDefinition("FS.AST.PRVT.GD.ZS", "Crédit bancaire au privé", "Finance", "Crédit intérieur fourni au secteur privé en part du PIB", " %"),
        IndicatorDefinition("GC.DOD.TOTL.GD.ZS", "Dette publique", "Finance", "Dette de l'administration centrale en part du PIB", " %"),
        // Population et santé
        IndicatorDefinition("SP.POP.TOTL", "Population totale", "Population", "Population totale estimée", " hab.", 0, "Estimation"),
        IndicatorDefinition("SP.URB.TOTL.IN.ZS", "Population urbaine", "Population", "Part de la population vivant en ville", " %", 1, "Estimation"),
        IndicatorDefinition("SP.DYN.TFRT.IN", "Fécondité", "Population", "Nombre moyen d'enfants par femme", " enf./femme", 2, "Estimation"),
        IndicatorDefinition("SP.DYN.LE00.IN", "Espérance de vie", "Santé", "Espérance de vie à la naissance", " ans", 1, "Estimation"),
        IndicatorDefinition("SH.XPD.CHEX.GD.ZS", "Dépenses de santé", "Santé", "Dépenses courantes de santé en part du PIB", " %"),
        // Éducation et science
        IndicatorDefinition("SE.SEC.ENRR", "Scolarisation secondaire", "Éducation", "Taux brut de scolarisation dans le secondaire", " %"),
        IndicatorDefinition("SE.XPD.TOTL.GD.ZS", "Dépenses d'éducation", "Éducation", "Dépenses publiques d'éducation en part du PIB", " %"),
        IndicatorDefinition("GB.XPD.RSDV.GD.ZS", "Recherche et développement", "Science", "Dépenses de R&D en part du PIB", " %", 2),
        IndicatorDefinition("IP.PAT.RESD", "Brevets déposés (résidents)", "Science", "Demandes de brevets par des résidents", " brevets", 0),
        // Énergie et environnement
        IndicatorDefinition("EG.FEC.RNEW.ZS", "Énergies renouvelables", "Énergie", "Part des énergies renouvelables dans la consommation finale", " %"),
        IndicatorDefinition("EG.ELC.RNEW.ZS", "Électricité renouvelable", "Énergie", "Part de l'électricité produite à partir de sources renouvelables", " %"),
        IndicatorDefinition("EG.ELC.FOSL.ZS", "Électricité fossile", "Énergie", "Part de l'électricité produite à partir de combustibles fossiles", " %"),
        IndicatorDefinition("EG.IMP.CONS.ZS", "Importations d'énergie", "Énergie", "Importations nettes d'énergie en part de l'utilisation d'énergie", " %"),
        IndicatorDefinition("EG.USE.ELEC.KH.PC", "Consommation d'électricité", "Énergie", "Consommation d'électricité par habitant", " kWh/hab.", 0),
        IndicatorDefinition("EN.GHG.CO2.PC.CE.AR5", "Émissions de CO₂ par habitant", "Environnement", "Émissions de CO₂ en tonnes par habitant", " t", 2),
        IndicatorDefinition("AG.LND.FRST.ZS", "Surface forestière", "Environnement", "Part du territoire couverte par la forêt", " %"),
        IndicatorDefinition("ER.H2O.INTR.PC", "Eau douce renouvelable", "Environnement", "Ressources en eau douce renouvelable par habitant", " m³/hab.", 0),
        // Numérique
        IndicatorDefinition("IT.NET.USER.ZS", "Utilisation d'Internet", "Numérique", "Part de la population utilisant Internet", " %"),
        IndicatorDefinition("IT.CEL.SETS.P2", "Abonnements mobiles", "Numérique", "Abonnements de téléphonie mobile pour 100 habitants", " /100 hab.", 0),
        IndicatorDefinition("IT.NET.BBND.P2", "Haut débit fixe", "Numérique", "Abonnements haut débit fixe pour 100 habitants", " /100 hab.")
    )
    val categories: List<String> get() = all.map { it.category }.distinct()
}

class WorldBankRepository(context: Context) {
    // Même fichier de préférences et même format de cache que la 0.3.x :
    // migration sans perte, les séries déjà enregistrées restent lisibles.
    private val preferences = context.getSharedPreferences("leafstats_official_cache", Context.MODE_PRIVATE)

    val countries = Companion.countries

    /** Charge un pays : frais si réseau, cache en secours série par série.
     *  Retourne (résultats, partielOuCache). */
    suspend fun loadCountry(country: Country): Pair<List<IndicatorResult>, Boolean> {
        val cached = readCache(country)
        val fetched = mutableListOf<IndicatorResult>()
        // Lots bornés : réseau en arrière-plan sans saturer la connexion.
        for (batch in OfficialIndicators.all.chunked(8)) {
            fetched += coroutineScope {
                batch.map { definition ->
                    async { runCatching { fetch(country, definition) }.getOrNull() }
                }.awaitAll().filterNotNull()
            }
        }
        if (fetched.isEmpty() && cached.isEmpty()) {
            throw IllegalStateException("Connexion indisponible et aucune donnée enregistrée pour ${country.name}. Vérifie ta connexion puis réessaie.")
        }
        val merged = mergeResults(OfficialIndicators.all, fetched, cached)
        saveCache(country, merged)
        return merged to (fetched.size < OfficialIndicators.all.size)
    }

    /** Un indicateur pour plusieurs pays en une requête (comparaison/classement).
     *  Met aussi à jour le cache de chaque pays pour cette série. */
    suspend fun loadIndicatorForCountries(
        definition: IndicatorDefinition,
        targets: List<Country>
    ): Map<String, IndicatorResult> = withContext(Dispatchers.IO) {
        val codes = targets.joinToString(";") { it.code }
        val endpoint = "https://api.worldbank.org/v2/country/$codes/indicator/${definition.id}?format=json&per_page=20000"
        val rows = fetchRows(endpoint)
        val byCountry = mutableMapOf<String, MutableList<DataPoint>>()
        for (i in 0 until rows.length()) {
            val row = rows.optJSONObject(i) ?: continue
            if (row.isNull("value")) continue
            val code = row.optString("countryiso3code")
            val year = row.optString("date").toIntOrNull() ?: continue
            val value = row.optDouble("value", Double.NaN)
            if (code.isNotBlank() && value.isFinite()) {
                byCountry.getOrPut(code) { mutableListOf() }.add(DataPoint(year, value))
            }
        }
        val results = mutableMapOf<String, IndicatorResult>()
        for (country in targets) {
            val points = byCountry[country.code]?.sortedBy { it.year }.orEmpty()
            if (points.isNotEmpty()) {
                val result = IndicatorResult(definition, points)
                results[country.code] = result
                // Cache : remplace cette série, conserve les autres du pays.
                val cached = readCache(country).filter { it.definition.id != definition.id }
                saveCache(country, cached + result)
            } else {
                readCache(country).firstOrNull { it.definition.id == definition.id }
                    ?.let { results[country.code] = it.copy(fromCache = true) }
            }
        }
        if (results.isEmpty()) {
            throw IllegalStateException("Aucune donnée reçue pour ${definition.title} et rien en cache. Vérifie ta connexion puis réessaie.")
        }
        results
    }

    fun cachedCountry(country: Country): List<IndicatorResult> = readCache(country)

    fun cacheTimestamp(country: Country): Long =
        preferences.getLong("world_bank_${country.code}_ts", 0L)

    private suspend fun fetch(country: Country, definition: IndicatorDefinition): IndicatorResult =
        withContext(Dispatchers.IO) {
            val endpoint = "https://api.worldbank.org/v2/country/${country.code}/indicator/${definition.id}?format=json&per_page=70"
            val rows = fetchRows(endpoint)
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
        }

    private fun fetchRows(endpoint: String): JSONArray {
        val connection = (URL(endpoint).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 12000
            readTimeout = 20000
            setRequestProperty("Accept", "application/json")
            setRequestProperty("User-Agent", "LeafStats-Android/0.4")
        }
        try {
            val code = connection.responseCode
            if (code !in 200..299) throw IllegalStateException("La Banque mondiale a répondu $code.")
            val response = connection.inputStream.bufferedReader().use { it.readText() }
            val root = JSONArray(response)
            return if (root.length() > 1 && !root.isNull(1)) root.getJSONArray(1) else JSONArray()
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
        preferences.edit()
            .putString(cacheKey(country), array.toString())
            .putLong(cacheKey(country) + "_ts", System.currentTimeMillis())
            .apply()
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
                    }.sortedBy { it.year }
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
            Country("BEL", "Belgique"),
            Country("CHE", "Suisse"),
            Country("ESP", "Espagne"),
            Country("ITA", "Italie"),
            Country("PRT", "Portugal"),
            Country("GBR", "Royaume-Uni"),
            Country("IRL", "Irlande"),
            Country("NLD", "Pays-Bas"),
            Country("AUT", "Autriche"),
            Country("GRC", "Grèce"),
            Country("POL", "Pologne"),
            Country("SWE", "Suède"),
            Country("NOR", "Norvège"),
            Country("DNK", "Danemark"),
            Country("FIN", "Finlande"),
            Country("EUU", "Union européenne"),
            Country("USA", "États-Unis"),
            Country("CAN", "Canada"),
            Country("MEX", "Mexique"),
            Country("BRA", "Brésil"),
            Country("ARG", "Argentine"),
            Country("CHL", "Chili"),
            Country("COL", "Colombie"),
            Country("MAR", "Maroc"),
            Country("DZA", "Algérie"),
            Country("TUN", "Tunisie"),
            Country("EGY", "Égypte"),
            Country("ZAF", "Afrique du Sud"),
            Country("TUR", "Turquie"),
            Country("SAU", "Arabie saoudite"),
            Country("ARE", "Émirats arabes unis"),
            Country("ISR", "Israël"),
            Country("RUS", "Russie"),
            Country("UKR", "Ukraine"),
            Country("CHN", "Chine"),
            Country("IND", "Inde"),
            Country("JPN", "Japon"),
            Country("KOR", "Corée du Sud"),
            Country("IDN", "Indonésie"),
            Country("THA", "Thaïlande"),
            Country("VNM", "Vietnam"),
            Country("PHL", "Philippines"),
            Country("MYS", "Malaisie"),
            Country("SGP", "Singapour"),
            Country("AUS", "Australie"),
            Country("NZL", "Nouvelle-Zélande"),
            Country("WLD", "Monde")
        )
    }
}
