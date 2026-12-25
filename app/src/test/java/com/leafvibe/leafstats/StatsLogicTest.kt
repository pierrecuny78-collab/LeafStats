package com.leafvibe.leafstats

import com.leafvibe.leafstats.data.DataPoint
import com.leafvibe.leafstats.data.IndicatorDefinition
import com.leafvibe.leafstats.data.IndicatorResult
import com.leafvibe.leafstats.data.OfficialIndicators
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StatsLogicTest {

    private fun points(vararg pairs: Pair<Int, Double>) =
        pairs.map { DataPoint(it.first, it.second) }

    @Test fun resumeSerie() {
        val s = summarize(points(2020 to 10.0, 2021 to 12.0, 2022 to 9.0))!!
        assertEquals(3, s.count)
        assertEquals(2020, s.firstYear); assertEquals(2022, s.lastYear)
        assertEquals(9.0, s.min, 0.0); assertEquals(12.0, s.max, 0.0)
        assertEquals(-1.0, s.change, 0.0)
        assertEquals(-10.0, s.changePercent!!, 0.001)
        assertNull(summarize(emptyList()))
    }

    @Test fun normalisationBase100() {
        val n = normalizeBase100(points(2000 to 50.0, 2010 to 75.0, 2020 to 25.0))
        assertEquals(listOf(100.0, 150.0, 50.0), n.map { it.value })
        assertTrue(normalizeBase100(points(2000 to 0.0)).isEmpty())
    }

    @Test fun anneesCommunesComparaison() {
        val a = points(2019 to 1.0, 2020 to 2.0, 2021 to 3.0)
        val b = points(2020 to 4.0, 2021 to 5.0, 2022 to 6.0)
        assertEquals(listOf(2020, 2021), commonYears(listOf(a, b)))
        assertTrue(commonYears(emptyList()).isEmpty())
    }

    @Test fun classementParDerniereValeur() {
        val r = ranking(listOf(
            "France" to points(2022 to 7.0, 2023 to 7.3),
            "Allemagne" to points(2023 to 3.1),
            "Espagne" to points(2021 to 14.0)
        ))
        assertEquals(listOf("Espagne", "France", "Allemagne"), r.map { it.label })
        assertEquals(2021, r.first().year)
    }

    @Test fun fusionCacheSyncPartielle() {
        val defs = OfficialIndicators.all.take(3)
        val fresh = listOf(IndicatorResult(defs[0], points(2023 to 1.0)))
        val cached = listOf(
            IndicatorResult(defs[0], points(2022 to 9.0), fromCache = true),
            IndicatorResult(defs[1], points(2022 to 2.0), fromCache = true)
        )
        val merged = mergeResults(defs, fresh, cached)
        assertEquals(2, merged.size)
        assertEquals(1.0, merged[0].latest!!.value, 0.0)
        assertFalse(merged[0].fromCache)
        assertTrue(merged[1].fromCache)
    }

    @Test fun prixPersonnelMinMaxVariationCible() {
        val item = TrackedItem(
            id = "1", name = "Café 1 kg", targetPrice = 9.0,
            entries = listOf(
                PriceEntry("2026-01-05", 10.0),
                PriceEntry("2026-02-05", 12.0),
                PriceEntry("2026-03-05", 8.5)
            )
        )
        assertEquals(8.5, item.minPrice!!, 0.0)
        assertEquals(12.0, item.maxPrice!!, 0.0)
        assertEquals(8.5, item.lastPrice!!, 0.0)
        assertEquals(-15.0, item.changePercent!!, 0.001)
        assertTrue(item.targetReached)
    }

    @Test fun importSansDoublons() {
        val existing = listOf(TrackedItem("1", "Café", "Courses",
            entries = listOf(PriceEntry("2026-01-05", 10.0))))
        val imported = listOf(
            TrackedItem("1", "Café", "Courses", entries = listOf(
                PriceEntry("2026-01-05", 10.0), PriceEntry("2026-02-05", 11.0))),
            TrackedItem("2", "Thé", "Courses",
                entries = listOf(PriceEntry("2026-01-06", 4.0)))
        )
        val (merged, added, already) = mergeTrackedItems(existing, imported)
        assertEquals(2, merged.size)
        assertEquals(2, merged[0].entries.size)
        assertEquals(2, added); assertEquals(0, already)
        val again = mergeTrackedItems(merged, imported)
        assertEquals(0, again.second); assertEquals(2, again.third)
        assertEquals(2, again.first[0].entries.size)
    }

    @Test fun saisiePrixEtDates() {
        assertEquals(12.99, parsePriceInput("12,99")!!, 0.0)
        assertEquals(1234.5, parsePriceInput("1 234,5 €")!!, 0.0)
        assertNull(parsePriceInput("abc"))
        assertNull(parsePriceInput("-3"))
        assertTrue(isValidIsoDate("2024-02-29"))
        assertFalse(isValidIsoDate("2026-02-29"))
        assertFalse(isValidIsoDate("05/01/2026"))
    }

    @Test fun seuilsAlertes() {
        val up = Threshold("t1", "FP.CPI.TOTL.ZG", "Inflation", "FRA", "France", true, 5.0, " %")
        val down = up.copy(id = "t2", above = false, value = 2.0)
        assertTrue(thresholdReached(up, 5.4))
        assertFalse(thresholdReached(up, 4.9))
        assertTrue(thresholdReached(down, 1.8))
        assertFalse(thresholdReached(down, null))
    }

    @Test fun exportCsvEchappeEtContientSource() {
        val def = IndicatorDefinition("X.Y", "Titre; avec point-virgule", "Économie", "d", " %")
        val csv = statsToCsv("France", listOf(IndicatorResult(def, points(2023 to 1.5))))
        assertTrue(csv.contains("\"Titre; avec point-virgule\""))
        assertTrue(csv.contains("Banque mondiale"))
        assertTrue(csv.contains("2023;1.5"))
        val prices = pricesToCsv(listOf(TrackedItem("1", "Café",
            entries = listOf(PriceEntry("2026-01-05", 10.0, "promo")))))
        assertTrue(prices.contains("Café"))
        assertTrue(prices.contains("2026-01-05;10.0;promo"))
    }

    @Test fun catalogueOfficielCoherent() {
        assertEquals(OfficialIndicators.all.size,
            OfficialIndicators.all.map { it.id }.toSet().size)
        assertTrue(OfficialIndicators.all.size >= 30)
        assertTrue(OfficialIndicators.categories.containsAll(
            listOf("Prix et inflation", "Énergie", "Science")))
        assertTrue(OfficialIndicators.all.all { it.unit.isNotBlank() })
    }
}
