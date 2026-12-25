package com.leafvibe.leafstats

import com.leafvibe.leafstats.data.DataPoint
import com.leafvibe.leafstats.data.IndicatorResult
import kotlin.math.abs

/** Logique pure (testable hors Android) : comparaisons, prix personnels,
 *  seuils, classement, export CSV et fusion d'import sans doublons. */

data class SeriesSummary(
    val count: Int, val firstYear: Int, val lastYear: Int,
    val first: Double, val last: Double, val min: Double, val max: Double,
    val average: Double, val change: Double, val changePercent: Double?
)

fun summarize(points: List<DataPoint>): SeriesSummary? {
    if (points.isEmpty()) return null
    val sorted = points.sortedBy { it.year }
    val first = sorted.first(); val last = sorted.last()
    val change = last.value - first.value
    return SeriesSummary(
        count = sorted.size, firstYear = first.year, lastYear = last.year,
        first = first.value, last = last.value,
        min = sorted.minOf { it.value }, max = sorted.maxOf { it.value },
        average = sorted.sumOf { it.value } / sorted.size,
        change = change,
        changePercent = if (first.value != 0.0) change / abs(first.value) * 100.0 else null
    )
}

/** Normalise une série en base 100 à sa première observation, pour comparer
 *  des indicateurs d'unités différentes sur un même graphique. */
fun normalizeBase100(points: List<DataPoint>): List<DataPoint> {
    val sorted = points.sortedBy { it.year }
    val base = sorted.firstOrNull()?.value ?: return emptyList()
    if (base == 0.0) return emptyList()
    return sorted.map { DataPoint(it.year, it.value / base * 100.0) }
}

/** Années communes à toutes les séries (comparaison honnête). */
fun commonYears(series: List<List<DataPoint>>): List<Int> {
    if (series.isEmpty()) return emptyList()
    var years = series.first().map { it.year }.toSet()
    series.drop(1).forEach { s -> years = years intersect s.map { it.year }.toSet() }
    return years.sorted()
}

data class Ranked(val label: String, val value: Double, val year: Int)

/** Classement décroissant sur la dernière observation de chaque série. */
fun ranking(entries: List<Pair<String, List<DataPoint>>>): List<Ranked> =
    entries.mapNotNull { (label, points) ->
        points.maxByOrNull { it.year }?.let { Ranked(label, it.value, it.year) }
    }.sortedByDescending { it.value }

/** Fusion cache + frais : le frais gagne, le cache comble les manques
 *  (synchronisation partielle sans perte). */
fun mergeResults(
    definitions: List<com.leafvibe.leafstats.data.IndicatorDefinition>,
    fresh: List<IndicatorResult>,
    cached: List<IndicatorResult>
): List<IndicatorResult> {
    val freshById = fresh.associateBy { it.definition.id }
    val cachedById = cached.associateBy { it.definition.id }
    return definitions.mapNotNull { def ->
        freshById[def.id] ?: cachedById[def.id]?.copy(fromCache = true)
    }
}

// ---------- Prix / objets personnels (saisis par Pierre) ----------

data class PriceEntry(val date: String, val price: Double, val note: String = "")

data class TrackedItem(
    val id: String,
    val name: String,
    val category: String = "Objet",
    val unit: String = "€",
    val store: String = "",
    val favorite: Boolean = false,
    val targetPrice: Double? = null,
    val entries: List<PriceEntry> = emptyList()
) {
    val sortedEntries: List<PriceEntry> get() = entries.sortedBy { it.date }
    val lastPrice: Double? get() = sortedEntries.lastOrNull()?.price
    val minPrice: Double? get() = entries.minOfOrNull { it.price }
    val maxPrice: Double? get() = entries.maxOfOrNull { it.price }
    val averagePrice: Double? get() =
        if (entries.isEmpty()) null else entries.sumOf { it.price } / entries.size
    /** Variation % entre premier et dernier prix relevé. */
    val changePercent: Double? get() {
        val s = sortedEntries
        if (s.size < 2 || s.first().price == 0.0) return null
        return (s.last().price - s.first().price) / abs(s.first().price) * 100.0
    }
    val targetReached: Boolean get() {
        val last = lastPrice ?: return false
        val target = targetPrice ?: return false
        return last <= target
    }
}

/** Fusion d'import sans doublons : même id ou même nom+catégorie, entrées
 *  dédupliquées par (date, prix, note). Retourne (fusionnés, ajoutés, déjà là). */
fun mergeTrackedItems(
    existing: List<TrackedItem>,
    imported: List<TrackedItem>
): Triple<List<TrackedItem>, Int, Int> {
    val result = existing.toMutableList()
    var added = 0; var already = 0
    for (item in imported) {
        val index = result.indexOfFirst {
            it.id == item.id ||
                (it.name.equals(item.name, ignoreCase = true) &&
                    it.category.equals(item.category, ignoreCase = true))
        }
        if (index < 0) {
            result.add(item); added++
        } else {
            val current = result[index]
            val known = current.entries.map { Triple(it.date, it.price, it.note) }.toSet()
            val newEntries = item.entries.filter { Triple(it.date, it.price, it.note) !in known }
            if (newEntries.isEmpty()) already++ else added++
            result[index] = current.copy(
                entries = (current.entries + newEntries).sortedBy { it.date },
                targetPrice = current.targetPrice ?: item.targetPrice,
                store = current.store.ifBlank { item.store }
            )
        }
    }
    return Triple(result, added, already)
}

/** Parse un prix saisi à la française : "12,99", "12.99 €", "1 234,5". */
fun parsePriceInput(raw: String): Double? {
    val cleaned = raw.trim().replace("€", "").replace("$", "")
        .replace("\u202F", "").replace("\u00A0", "").replace(" ", "")
        .replace(",", ".")
    if (cleaned.isEmpty()) return null
    return cleaned.toDoubleOrNull()?.takeIf { it.isFinite() && it >= 0.0 }
}

/** Date AAAA-MM-JJ valide (mois/jour plausibles, années bissextiles). */
fun isValidIsoDate(raw: String): Boolean {
    val parts = raw.trim().split("-")
    if (parts.size != 3) return false
    val year = parts[0].toIntOrNull() ?: return false
    val month = parts[1].toIntOrNull() ?: return false
    val day = parts[2].toIntOrNull() ?: return false
    if (year !in 1900..2200 || month !in 1..12 || day !in 1..31) return false
    val leap = (year % 4 == 0 && year % 100 != 0) || year % 400 == 0
    val maxDay = when (month) {
        2 -> if (leap) 29 else 28
        4, 6, 9, 11 -> 30
        else -> 31
    }
    return day <= maxDay
}

// ---------- Seuils / alertes locales ----------

data class Threshold(
    val id: String,
    val indicatorId: String,
    val indicatorTitle: String,
    val countryCode: String,
    val countryName: String,
    val above: Boolean,
    val value: Double,
    val unit: String
)

fun thresholdReached(threshold: Threshold, latestValue: Double?): Boolean {
    if (latestValue == null) return false
    return if (threshold.above) latestValue >= threshold.value
    else latestValue <= threshold.value
}

// ---------- Export CSV ----------

fun csvEscape(value: String): String =
    if (value.any { it == ';' || it == '"' || it == '\n' })
        "\"" + value.replace("\"", "\"\"") + "\"" else value

fun statsToCsv(countryName: String, results: List<IndicatorResult>): String {
    val sb = StringBuilder()
    sb.append("pays;indicateur;code;theme;unite;nature;source;annee;valeur\n")
    for (result in results) {
        for (point in result.points.sortedBy { it.year }) {
            sb.append(
                listOf(
                    countryName, result.definition.title, result.definition.id,
                    result.definition.category, result.definition.unit.trim(),
                    result.definition.nature, result.source,
                    point.year.toString(), point.value.toString()
                ).joinToString(";") { csvEscape(it) }
            ).append("\n")
        }
    }
    return sb.toString()
}

fun pricesToCsv(items: List<TrackedItem>): String {
    val sb = StringBuilder()
    sb.append("objet;categorie;magasin;unite;prix_cible;date;prix;note\n")
    for (item in items) {
        for (entry in item.sortedEntries) {
            sb.append(
                listOf(
                    item.name, item.category, item.store, item.unit,
                    item.targetPrice?.toString() ?: "", entry.date,
                    entry.price.toString(), entry.note
                ).joinToString(";") { csvEscape(it) }
            ).append("\n")
        }
    }
    return sb.toString()
}
