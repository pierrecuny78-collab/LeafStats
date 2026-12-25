package com.leafvibe.leafstats

import android.content.Context
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.leafvibe.leafstats.data.Country
import com.leafvibe.leafstats.data.DataPoint
import com.leafvibe.leafstats.data.IndicatorDefinition
import com.leafvibe.leafstats.data.IndicatorResult
import com.leafvibe.leafstats.data.OfficialIndicators
import com.leafvibe.leafstats.data.WorldBankRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

private val Oasis = Color(0xFF206B4D)
private val Noyer = Color(0xFF6B4935)
private val OrNaturel = Color(0xFFC5A46D)
private val Creme = Color(0xFFDCCBB1)
private val BrunSable = Color(0xFFB69A7B)
private val Page = Color(0xFFF3E8D8)
private val CardBg = Color(0xFFFFF9F1)
private val SeriesColors = listOf(
    Color(0xFF206B4D), Color(0xFFB3541E), Color(0xFF2456A6),
    Color(0xFF7B2D8B), Color(0xFF8A6D00), Color(0xFF0E7C86)
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        installCrashJournal(applicationContext)
        val repository = WorldBankRepository(applicationContext)
        try {
            setContent {
                MaterialTheme(
                    colorScheme = lightColorScheme(
                        primary = Oasis, onPrimary = Color.White,
                        secondary = Noyer, onSecondary = Color.White,
                        tertiary = OrNaturel, background = Page, onBackground = Noyer,
                        surface = CardBg, onSurface = Noyer, outline = BrunSable
                    )
                ) { LeafStatsApp(repository) }
            }
        } catch (e: Exception) {
            // Écran d'erreur simple, sans la couche Compose fautive.
            val tv = android.widget.TextView(this)
            tv.text = "LeafStats n'a pas pu démarrer.\n\n${e.message}\n\n" +
                "Tes données enregistrées ne sont pas effacées. Ferme puis rouvre l'application."
            tv.setPadding(48, 48, 48, 48)
            setContentView(tv)
        }
    }
}

private fun installCrashJournal(context: Context) {
    val prefs = context.getSharedPreferences("leafstats_crash", Context.MODE_PRIVATE)
    val previous = Thread.getDefaultUncaughtExceptionHandler()
    Thread.setDefaultUncaughtExceptionHandler { thread, error ->
        try {
            val stamp = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.FRANCE).format(Date())
            val trace = error.stackTraceToString().take(3000)
            val old = prefs.getString("journal", "") ?: ""
            prefs.edit().putString("journal", "$stamp — ${error.message}\n$trace\n\n$old".take(8000)).apply()
        } catch (_: Exception) { }
        previous?.uncaughtException(thread, error)
    }
}

// ---------- Stockage personnel (prix, seuils, favoris, réglages) ----------

private class PersonalStore(context: Context) {
    private val prefs = context.getSharedPreferences("leafstats_personal_v1", Context.MODE_PRIVATE)

    fun loadItems(): List<TrackedItem> = try {
        val array = JSONArray(prefs.getString("items", "[]"))
        buildList { for (i in 0 until array.length()) add(itemFromJson(array.getJSONObject(i))) }
    } catch (_: Exception) { emptyList() }

    fun saveItems(items: List<TrackedItem>) {
        val array = JSONArray(); items.forEach { array.put(itemToJson(it)) }
        prefs.edit().putString("items", array.toString()).apply()
    }

    fun loadThresholds(): List<Threshold> = try {
        val array = JSONArray(prefs.getString("thresholds", "[]"))
        buildList {
            for (i in 0 until array.length()) {
                val o = array.getJSONObject(i)
                add(Threshold(o.getString("id"), o.getString("indicatorId"),
                    o.getString("indicatorTitle"), o.getString("countryCode"),
                    o.getString("countryName"), o.getBoolean("above"),
                    o.getDouble("value"), o.optString("unit")))
            }
        }
    } catch (_: Exception) { emptyList() }

    fun saveThresholds(list: List<Threshold>) {
        val array = JSONArray()
        list.forEach {
            array.put(JSONObject().put("id", it.id).put("indicatorId", it.indicatorId)
                .put("indicatorTitle", it.indicatorTitle).put("countryCode", it.countryCode)
                .put("countryName", it.countryName).put("above", it.above)
                .put("value", it.value).put("unit", it.unit))
        }
        prefs.edit().putString("thresholds", array.toString()).apply()
    }

    fun loadStringSet(key: String): List<String> =
        (prefs.getString(key, "") ?: "").split(",").filter { it.isNotBlank() }

    fun saveStringSet(key: String, values: List<String>) {
        prefs.edit().putString(key, values.joinToString(",")).apply()
    }

    var calmMode: Boolean
        get() = prefs.getBoolean("calm", false)
        set(value) { prefs.edit().putBoolean("calm", value).apply() }
}

private fun itemToJson(item: TrackedItem): JSONObject {
    val entries = JSONArray()
    item.entries.forEach {
        entries.put(JSONObject().put("date", it.date).put("price", it.price).put("note", it.note))
    }
    val o = JSONObject().put("id", item.id).put("name", item.name)
        .put("category", item.category).put("unit", item.unit).put("store", item.store)
        .put("favorite", item.favorite).put("entries", entries)
    item.targetPrice?.let { o.put("targetPrice", it) }
    return o
}

private fun itemFromJson(o: JSONObject): TrackedItem {
    val entriesArray = o.optJSONArray("entries") ?: JSONArray()
    val entries = buildList {
        for (i in 0 until entriesArray.length()) {
            val e = entriesArray.getJSONObject(i)
            val date = e.optString("date")
            val price = e.optDouble("price", Double.NaN)
            if (isValidIsoDate(date) && price.isFinite()) {
                add(PriceEntry(date, price, e.optString("note")))
            }
        }
    }
    return TrackedItem(
        id = o.optString("id").ifBlank { UUID.randomUUID().toString() },
        name = o.optString("name").ifBlank { "Objet sans nom" },
        category = o.optString("category").ifBlank { "Objet" },
        unit = o.optString("unit").ifBlank { "€" },
        store = o.optString("store"),
        favorite = o.optBoolean("favorite"),
        targetPrice = if (o.has("targetPrice") && !o.isNull("targetPrice"))
            o.optDouble("targetPrice").takeIf { it.isFinite() } else null,
        entries = entries.sortedBy { it.date }
    )
}

private fun itemsToJson(items: List<TrackedItem>): String {
    val array = JSONArray(); items.forEach { array.put(itemToJson(it)) }
    return JSONObject().put("app", "LeafStats").put("version", 1)
        .put("exportedAt", SimpleDateFormat("yyyy-MM-dd", Locale.FRANCE).format(Date()))
        .put("items", array).toString(2)
}

private fun parseImportedItems(raw: String): List<TrackedItem> {
    val trimmed = raw.trim()
    val array = when {
        trimmed.startsWith("[") -> JSONArray(trimmed)
        trimmed.startsWith("{") -> {
            val root = JSONObject(trimmed)
            root.optJSONArray("items") ?: root.optJSONArray("objets") ?: JSONArray()
        }
        else -> JSONArray()
    }
    return buildList {
        for (i in 0 until array.length()) {
            array.optJSONObject(i)?.let { add(itemFromJson(it)) }
        }
    }
}

private fun fmt(value: Double, decimals: Int = 2): String =
    String.format(Locale.FRANCE, "%,.${decimals}f", value)

private fun todayIso(): String =
    SimpleDateFormat("yyyy-MM-dd", Locale.FRANCE).format(Date())

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LeafStatsApp(repository: WorldBankRepository) {
    val context = LocalContext.current
    val store = remember { PersonalStore(context) }
    val scope = rememberCoroutineScope()
    var tab by remember { mutableIntStateOf(0) }
    var country by remember { mutableStateOf(Country.FRANCE) }
    var results by remember { mutableStateOf<List<IndicatorResult>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var partial by remember { mutableStateOf(false) }
    var detail by remember { mutableStateOf<IndicatorResult?>(null) }
    var items by remember { mutableStateOf(store.loadItems()) }
    var thresholds by remember { mutableStateOf(store.loadThresholds()) }
    var favorites by remember { mutableStateOf(store.loadStringSet("favorites")) }
    var recents by remember { mutableStateOf(store.loadStringSet("recents")) }
    var calm by remember { mutableStateOf(store.calmMode) }
    var notice by remember { mutableStateOf<String?>(null) }
    var pendingExport by remember { mutableStateOf<Pair<String, String>?>(null) }

    fun saveItems(new: List<TrackedItem>) { items = new; store.saveItems(new) }
    fun saveThresholds(new: List<Threshold>) { thresholds = new; store.saveThresholds(new) }
    fun toggleFavorite(id: String) {
        favorites = if (id in favorites) favorites - id else favorites + id
        store.saveStringSet("favorites", favorites)
    }
    fun openDetail(result: IndicatorResult) {
        detail = result
        recents = (listOf(result.definition.id) + recents.filter { it != result.definition.id }).take(8)
        store.saveStringSet("recents", recents)
    }

    fun refresh(target: Country = country) {
        scope.launch {
            loading = true; error = null
            // Cache d'abord : tout visible dès l'entrée, réseau ensuite.
            val cached = withContext(Dispatchers.IO) { repository.cachedCountry(target) }
            if (cached.isNotEmpty() && target.code == country.code) results = cached
            try {
                val (data, isPartial) = repository.loadCountry(target)
                if (target.code == country.code) { results = data; partial = isPartial }
            } catch (e: Exception) {
                if (results.isEmpty()) error = e.message ?: "Impossible de charger les données."
                else partial = true
            } finally { loading = false }
        }
    }

    LaunchedEffect(country) { results = emptyList(); refresh(country) }

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("*/*")
    ) { uri: Uri? ->
        val content = pendingExport?.second
        pendingExport = null
        if (uri != null && content != null) {
            scope.launch {
                val ok = withContext(Dispatchers.IO) {
                    runCatching {
                        context.contentResolver.openOutputStream(uri)?.use {
                            it.write(content.toByteArray(Charsets.UTF_8))
                        } ?: throw IllegalStateException("flux")
                    }.isSuccess
                }
                notice = if (ok) "Export enregistré." else "Export impossible à cet endroit, réessaie ailleurs."
            }
        }
    }
    fun export(fileName: String, content: String) {
        pendingExport = fileName to content
        exportLauncher.launch(fileName)
    }

    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) scope.launch {
            val raw = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                }.getOrNull()
            }
            if (raw == null) { notice = "Fichier illisible."; return@launch }
            val imported = runCatching { parseImportedItems(raw) }.getOrDefault(emptyList())
            if (imported.isEmpty()) {
                notice = "Aucun objet reconnu dans ce fichier (format LeafStats JSON attendu)."
            } else {
                val (merged, added, already) = mergeTrackedItems(items, imported)
                saveItems(merged)
                notice = "Import terminé : $added ajouté(s)/complété(s), $already déjà présent(s), aucun doublon créé."
            }
        }
    }

    val reachedThresholds = thresholds.filter { t ->
        t.countryCode == country.code && thresholdReached(t,
            results.firstOrNull { it.definition.id == t.indicatorId }?.latest?.value)
    }
    val reachedPrices = items.filter { it.targetReached }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("LeafStats", fontWeight = FontWeight.Bold, color = Noyer)
                        Text("Stats officielles · comparaisons · mes prix",
                            style = MaterialTheme.typography.labelSmall, color = Noyer)
                    }
                },
                actions = {
                    IconButton(onClick = { refresh() }, enabled = !loading) {
                        Icon(Icons.Outlined.Refresh, contentDescription = "Actualiser", tint = Noyer)
                    }
                }
            )
        },
        bottomBar = {
            NavigationBar {
                NavigationBarItem(tab == 0, { tab = 0 },
                    icon = { Icon(Icons.Outlined.Home, null) }, label = { Text("Accueil") })
                NavigationBarItem(tab == 1, { tab = 1 },
                    icon = { Icon(Icons.Outlined.List, null) }, label = { Text("Comparer") })
                NavigationBarItem(tab == 2, { tab = 2 },
                    icon = { Icon(Icons.Outlined.ShoppingCart, null) }, label = { Text("Mes prix") })
                NavigationBarItem(tab == 3, { tab = 3 },
                    icon = { Icon(Icons.Outlined.Settings, null) }, label = { Text("Plus") })
            }
        },
        containerColor = Page
    ) { padding ->
        Box(Modifier.padding(padding).fillMaxSize()) {
            when (tab) {
                0 -> HomeScreen(results, loading, error, partial, country,
                    { country = it }, { refresh() }, favorites, recents,
                    ::toggleFavorite, ::openDetail, reachedThresholds, reachedPrices, calm)
                1 -> CompareScreen(repository, country, results)
                2 -> PricesScreen(items, ::saveItems)
                else -> MoreScreen(
                    thresholds, ::saveThresholds, country, results, items,
                    calm, { calm = it; store.calmMode = it },
                    onExportStatsCsv = { export("leafstats-${country.code}.csv", statsToCsv(country.name, results)) },
                    onExportPricesCsv = { export("leafstats-mes-prix.csv", pricesToCsv(items)) },
                    onExportPricesJson = { export("leafstats-mes-prix.json", itemsToJson(items)) },
                    onImport = { importLauncher.launch(arrayOf("*/*")) }
                )
            }
            notice?.let { msg ->
                Snackbar(
                    modifier = Modifier.align(Alignment.BottomCenter).padding(16.dp),
                    action = { TextButton(onClick = { notice = null }) { Text("OK") } }
                ) { Text(msg) }
            }
        }
    }

    detail?.let { result ->
        IndicatorDetail(
            repository = repository, country = country, result = result,
            isFavorite = result.definition.id in favorites,
            onToggleFavorite = { toggleFavorite(result.definition.id) },
            onAddThreshold = { above, value ->
                saveThresholds(thresholds + Threshold(
                    UUID.randomUUID().toString(), result.definition.id,
                    result.definition.title, country.code, country.name,
                    above, value, result.definition.unit))
                notice = "Seuil enregistré : tu seras prévenu ici dès qu'il est atteint."
            },
            onClose = { detail = null }
        )
    }
}

// ---------- Graphiques ----------

@Composable
private fun MultiLineChart(series: List<Pair<String, List<DataPoint>>>, height: Int = 170) {
    val all = series.flatMap { it.second }
    if (all.size < 2) { Text("Pas assez de points pour un graphique.", color = Noyer); return }
    val minYear = all.minOf { it.year }; val maxYear = all.maxOf { it.year }
    val minVal = all.minOf { it.value }; val maxVal = all.maxOf { it.value }
    val range = (maxVal - minVal).takeIf { it > 0 } ?: 1.0
    val yearRange = (maxYear - minYear).takeIf { it > 0 } ?: 1
    Column {
        Canvas(Modifier.fillMaxWidth().height(height.dp)) {
            // grille horizontale légère
            for (i in 0..3) {
                val y = size.height * i / 3f
                drawLine(BrunSable.copy(alpha = 0.35f), Offset(0f, y), Offset(size.width, y), 1f)
            }
            series.forEachIndexed { index, (_, points) ->
                val sorted = points.sortedBy { it.year }
                val coords = sorted.map {
                    Offset(
                        size.width * (it.year - minYear).toFloat() / yearRange,
                        size.height - ((it.value - minVal) / range).toFloat() * (size.height - 12.dp.toPx()) - 6.dp.toPx()
                    )
                }
                for (i in 0 until coords.lastIndex) {
                    drawLine(SeriesColors[index % SeriesColors.size], coords[i], coords[i + 1],
                        strokeWidth = 3.dp.toPx(), cap = StrokeCap.Round)
                }
                coords.lastOrNull()?.let {
                    drawCircle(SeriesColors[index % SeriesColors.size], 4.dp.toPx(), it)
                }
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(minYear.toString(), style = MaterialTheme.typography.labelSmall, color = Noyer)
            Text("min ${fmt(minVal)} · max ${fmt(maxVal)}",
                style = MaterialTheme.typography.labelSmall, color = Noyer)
            Text(maxYear.toString(), style = MaterialTheme.typography.labelSmall, color = Noyer)
        }
        series.forEachIndexed { index, (label, points) ->
            val last = points.maxByOrNull { it.year }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Canvas(Modifier.size(12.dp)) {
                    drawCircle(SeriesColors[index % SeriesColors.size], size.minDimension / 2)
                }
                Spacer(Modifier.width(6.dp))
                Text(label + (last?.let { " — ${fmt(it.value)} (${it.year})" } ?: ""),
                    style = MaterialTheme.typography.bodySmall, color = Noyer)
            }
        }
    }
}

@Composable
private fun BarChart(result: IndicatorResult) {
    val points = result.points.sortedBy { it.year }.takeLast(25)
    if (points.isEmpty()) return
    val maxVal = points.maxOf { it.value }
    val minVal = minOf(0.0, points.minOf { it.value })
    val range = (maxVal - minVal).takeIf { it > 0 } ?: 1.0
    Column {
        Canvas(Modifier.fillMaxWidth().height(170.dp)) {
            val slot = size.width / points.size
            val zeroY = size.height - ((0.0 - minVal) / range).toFloat() * size.height
            drawLine(Noyer, Offset(0f, zeroY), Offset(size.width, zeroY), 1.5f)
            points.forEachIndexed { i, point ->
                val y = size.height - ((point.value - minVal) / range).toFloat() * size.height
                val top = minOf(y, zeroY); val bottom = maxOf(y, zeroY)
                drawRect(Oasis, Offset(i * slot + slot * 0.15f, top),
                    androidx.compose.ui.geometry.Size(slot * 0.7f, maxOf(bottom - top, 2f)))
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(points.first().year.toString(), style = MaterialTheme.typography.labelSmall, color = Noyer)
            Text("${points.size} dernières années", style = MaterialTheme.typography.labelSmall, color = Noyer)
            Text(points.last().year.toString(), style = MaterialTheme.typography.labelSmall, color = Noyer)
        }
    }
}

@Composable
private fun Sparkline(values: List<Double>) {
    if (values.size < 2) return
    val min = values.minOrNull() ?: return
    val max = values.maxOrNull() ?: return
    val range = (max - min).takeIf { it > 0.0 } ?: 1.0
    Canvas(Modifier.fillMaxWidth().height(38.dp)) {
        val pts = values.mapIndexed { index, value ->
            Offset(size.width * index / (values.size - 1).toFloat(),
                size.height - ((value - min) / range).toFloat() * (size.height - 6.dp.toPx()) - 3.dp.toPx())
        }
        for (i in 0 until pts.lastIndex) {
            drawLine(Oasis, pts[i], pts[i + 1], strokeWidth = 3.dp.toPx(), cap = StrokeCap.Round)
        }
    }
}

// ---------- Accueil : tout dès l'entrée ----------

@Composable
private fun HomeScreen(
    results: List<IndicatorResult>, loading: Boolean, error: String?, partial: Boolean,
    country: Country, onCountry: (Country) -> Unit, refresh: () -> Unit,
    favorites: List<String>, recents: List<String>,
    onToggleFavorite: (String) -> Unit, onOpen: (IndicatorResult) -> Unit,
    reachedThresholds: List<Threshold>, reachedPrices: List<TrackedItem>, calm: Boolean
) {
    var search by remember { mutableStateOf("") }
    var deferredSearch by remember { mutableStateOf("") }
    var category by remember { mutableStateOf<String?>(null) }
    var countrySearch by remember { mutableStateOf("") }
    var shown by remember { mutableIntStateOf(12) }
    LaunchedEffect(search) { delay(250); deferredSearch = search; shown = 12 }
    LaunchedEffect(category, country) { shown = 12 }

    val filtered = remember(results, deferredSearch, category) {
        results.filter { r ->
            (category == null || r.definition.category == category) &&
                (deferredSearch.isBlank() ||
                    r.definition.title.contains(deferredSearch, true) ||
                    r.definition.category.contains(deferredSearch, true) ||
                    r.definition.description.contains(deferredSearch, true))
        }
    }
    val favResults = results.filter { it.definition.id in favorites }
    val recentResults = recents.mapNotNull { id -> results.firstOrNull { it.definition.id == id } }
    val visibleCountries = WorldBankRepository.countries.filter {
        countrySearch.isBlank() || it.name.contains(countrySearch, true)
    }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Card(colors = CardDefaults.cardColors(containerColor = Noyer),
                shape = RoundedCornerShape(22.dp)) {
                Column(Modifier.fillMaxWidth().padding(18.dp)) {
                    Text("Observer, comparer, suivre les prix", color = Color.White,
                        style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text("${OfficialIndicators.all.size} indicateurs officiels · ${WorldBankRepository.countries.size} territoires · source Banque mondiale, cache hors ligne.",
                        color = Creme, style = MaterialTheme.typography.bodySmall)
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(countrySearch, { countrySearch = it },
                        Modifier.fillMaxWidth(), singleLine = true,
                        placeholder = { Text("Chercher un pays…") },
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = Color.White, unfocusedTextColor = Color.White,
                            focusedBorderColor = OrNaturel, unfocusedBorderColor = BrunSable),
                        shape = RoundedCornerShape(14.dp))
                    Spacer(Modifier.height(8.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                        items(visibleCountries, key = { it.code }) { option ->
                            FilterChip(selected = country.code == option.code,
                                onClick = { onCountry(option) },
                                label = { Text(option.name) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = Oasis,
                                    selectedLabelColor = Color.White, labelColor = Color.White))
                        }
                    }
                }
            }
        }
        if (reachedThresholds.isNotEmpty() || reachedPrices.isNotEmpty()) item {
            Card(colors = CardDefaults.cardColors(containerColor = Color(0xFFFFE3B3)),
                shape = RoundedCornerShape(16.dp)) {
                Column(Modifier.padding(14.dp)) {
                    Text("🔔 Alertes atteintes", fontWeight = FontWeight.Bold, color = Noyer)
                    reachedThresholds.forEach {
                        Text("• ${it.indicatorTitle} (${it.countryName}) a franchi ton seuil de ${fmt(it.value)}${it.unit}.",
                            color = Noyer, style = MaterialTheme.typography.bodySmall)
                    }
                    reachedPrices.forEach {
                        Text("• ${it.name} : ${fmt(it.lastPrice ?: 0.0)} ${it.unit}, prix cible ${fmt(it.targetPrice ?: 0.0)} ${it.unit} atteint.",
                            color = Noyer, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
        item {
            OutlinedTextField(search, { search = it }, Modifier.fillMaxWidth(), singleLine = true,
                leadingIcon = { Icon(Icons.Outlined.Search, null) },
                placeholder = { Text("Rechercher un indicateur, un thème… (ex. inflation, énergie)") },
                shape = RoundedCornerShape(14.dp))
        }
        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                item {
                    FilterChip(category == null, { category = null }, label = { Text("Tout") })
                }
                items(OfficialIndicators.categories) { cat ->
                    FilterChip(category == cat, { category = if (category == cat) null else cat },
                        label = { Text(cat) })
                }
            }
        }
        if (loading) item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(Modifier.size(20.dp), color = Oasis, strokeWidth = 2.dp)
                Spacer(Modifier.width(10.dp))
                Text(if (results.isEmpty()) "Récupération des données officielles…"
                    else "Mise à jour en arrière-plan, données enregistrées affichées.", color = Noyer)
            }
        }
        error?.let { msg ->
            item {
                Card(colors = CardDefaults.cardColors(containerColor = CardBg)) {
                    Column(Modifier.padding(16.dp)) {
                        Text("Données non disponibles", fontWeight = FontWeight.Bold, color = Noyer)
                        Text(msg, color = Noyer)
                        TextButton(onClick = refresh) { Text("Réessayer") }
                    }
                }
            }
        }
        if (partial && results.isNotEmpty()) item {
            Text("Mode hors ligne ou données partielles : les dernières observations enregistrées sont affichées, rien n'est inventé.",
                color = Noyer, style = MaterialTheme.typography.bodySmall)
        }
        if (favResults.isNotEmpty()) {
            item { Text("⭐ Mes favoris", style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold, color = Noyer) }
            items(favResults, key = { "fav-" + it.definition.id }) {
                IndicatorCard(it, country, true, onToggleFavorite, onOpen, calm)
            }
        }
        if (recentResults.isNotEmpty()) {
            item { Text("Récents", style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold, color = Noyer) }
            items(recentResults, key = { "rec-" + it.definition.id }) {
                IndicatorCard(it, country, it.definition.id in favorites, onToggleFavorite, onOpen, calm)
            }
        }
        item {
            Text("${country.name} · ${filtered.size} indicateur(s)",
                style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = Noyer)
        }
        items(filtered.take(shown), key = { it.definition.id }) {
            IndicatorCard(it, country, it.definition.id in favorites, onToggleFavorite, onOpen, calm)
        }
        if (filtered.size > shown) item {
            OutlinedButton(onClick = { shown += 12 }, Modifier.fillMaxWidth()) {
                Text("Afficher plus (${filtered.size - shown} restant(s))")
            }
        }
        if (!loading && filtered.isEmpty() && results.isNotEmpty()) item {
            Text("Aucun indicateur ne correspond à cette recherche.", color = Noyer)
        }
        item {
            Text("Chaque valeur affiche sa source, son unité, son territoire et son année. " +
                "Observations et estimations sont étiquetées ; aucune prévision n'est présentée comme un fait, " +
                "et une valeur absente n'est jamais remplacée par un chiffre inventé.",
                color = Noyer, style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun IndicatorCard(
    result: IndicatorResult, country: Country, isFavorite: Boolean,
    onToggleFavorite: (String) -> Unit, onOpen: (IndicatorResult) -> Unit, calm: Boolean
) {
    val latest = result.latest; val previous = result.previous
    Card(colors = CardDefaults.cardColors(containerColor = CardBg),
        shape = RoundedCornerShape(18.dp),
        modifier = Modifier.fillMaxWidth().clickable { onOpen(result) }) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(result.definition.title, color = Noyer, fontWeight = FontWeight.SemiBold)
                    Text("${result.definition.category} · ${country.name} · ${result.definition.nature}",
                        color = Noyer, style = MaterialTheme.typography.labelSmall)
                }
                Surface(color = Color(0xFFE8F0E9), shape = RoundedCornerShape(50)) {
                    Text(if (result.fromCache) "ENREGISTRÉ" else "OFFICIEL",
                        Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                        color = Oasis, style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold)
                }
                IconButton(onClick = { onToggleFavorite(result.definition.id) }) {
                    Icon(Icons.Outlined.Star,
                        contentDescription = "Favori", tint = if (isFavorite) OrNaturel else BrunSable)
                }
            }
            if (latest != null) {
                Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(result.formatted(latest.value), color = Noyer,
                        style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                    Text(latest.year.toString(), color = Noyer, modifier = Modifier.padding(bottom = 5.dp))
                }
                if (previous != null) {
                    val delta = latest.value - previous.value
                    Text("${if (delta > 0) "+" else ""}${result.formatted(delta)} depuis ${previous.year}",
                        color = if (delta >= 0) Oasis else Color(0xFFB3541E),
                        style = MaterialTheme.typography.bodySmall)
                }
                if (!calm) Sparkline(result.points.map { it.value })
                Text(result.definition.description, color = Noyer,
                    style = MaterialTheme.typography.bodySmall)
            }
            Text("Source : Banque mondiale · ${result.definition.id} · toucher pour graphique, classement et seuil",
                color = Noyer, style = MaterialTheme.typography.labelSmall)
        }
    }
}

// ---------- Détail indicateur ----------

@Composable
private fun IndicatorDetail(
    repository: WorldBankRepository, country: Country, result: IndicatorResult,
    isFavorite: Boolean, onToggleFavorite: () -> Unit,
    onAddThreshold: (Boolean, Double) -> Unit, onClose: () -> Unit
) {
    var mode by remember { mutableIntStateOf(0) } // 0 évolution, 1 barres, 2 classement
    var rankingData by remember { mutableStateOf<List<Ranked>?>(null) }
    var rankingError by remember { mutableStateOf<String?>(null) }
    var rankingLoading by remember { mutableStateOf(false) }
    var showAllYears by remember { mutableStateOf(false) }
    var thresholdInput by remember { mutableStateOf("") }
    var thresholdAbove by remember { mutableStateOf(true) }
    val scope = rememberCoroutineScope()
    val summary = remember(result) { summarize(result.points) }

    Dialog(onDismissRequest = onClose,
        properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize(), color = Page) {
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                item {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(result.definition.title, style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold, color = Noyer)
                            Text("${result.definition.category} · ${country.name} · ${result.definition.nature} · unité : ${result.definition.unit.trim()}",
                                color = Noyer, style = MaterialTheme.typography.bodySmall)
                        }
                        IconButton(onClick = onToggleFavorite) {
                            Icon(Icons.Outlined.Star,
                                "Favori", tint = if (isFavorite) OrNaturel else BrunSable)
                        }
                        IconButton(onClick = onClose) { Icon(Icons.Outlined.Close, "Fermer", tint = Noyer) }
                    }
                    Text(result.definition.description, color = Noyer)
                    Text("Source officielle : Banque mondiale · code ${result.definition.id}" +
                        if (result.fromCache) " · valeur enregistrée (hors ligne)" else "",
                        color = Noyer, style = MaterialTheme.typography.labelSmall)
                }
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                        FilterChip(mode == 0, { mode = 0 }, label = { Text("Évolution") })
                        FilterChip(mode == 1, { mode = 1 }, label = { Text("Barres") })
                        FilterChip(mode == 2, {
                            mode = 2
                            if (rankingData == null && !rankingLoading) {
                                rankingLoading = true; rankingError = null
                                scope.launch {
                                    try {
                                        val map = repository.loadIndicatorForCountries(
                                            result.definition, WorldBankRepository.countries)
                                        rankingData = ranking(WorldBankRepository.countries.mapNotNull { c ->
                                            map[c.code]?.let { c.name to it.points }
                                        })
                                    } catch (e: Exception) {
                                        rankingError = e.message ?: "Classement indisponible hors ligne."
                                    } finally { rankingLoading = false }
                                }
                            }
                        }, label = { Text("Classement pays") })
                    }
                }
                item {
                    Card(colors = CardDefaults.cardColors(containerColor = CardBg),
                        shape = RoundedCornerShape(18.dp)) {
                        Column(Modifier.padding(16.dp)) {
                            when (mode) {
                                0 -> MultiLineChart(listOf(country.name to result.points))
                                1 -> BarChart(result)
                                else -> when {
                                    rankingLoading -> Row(verticalAlignment = Alignment.CenterVertically) {
                                        CircularProgressIndicator(Modifier.size(20.dp), color = Oasis, strokeWidth = 2.dp)
                                        Spacer(Modifier.width(10.dp))
                                        Text("Chargement du classement (${WorldBankRepository.countries.size} territoires)…", color = Noyer)
                                    }
                                    rankingError != null -> Text(rankingError!!, color = Noyer)
                                    rankingData != null -> RankingList(rankingData!!, result, country.name)
                                    else -> Text("Touche « Classement pays ».", color = Noyer)
                                }
                            }
                        }
                    }
                }
                summary?.let { s ->
                    item {
                        Card(colors = CardDefaults.cardColors(containerColor = CardBg),
                            shape = RoundedCornerShape(18.dp)) {
                            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text("Résumé ${s.firstYear} → ${s.lastYear} (${s.count} observations)",
                                    fontWeight = FontWeight.Bold, color = Noyer)
                                Text("Dernière valeur : ${result.formatted(s.last)} (${s.lastYear})", color = Noyer)
                                Text("Plus bas : ${result.formatted(s.min)} · Plus haut : ${result.formatted(s.max)} · Moyenne : ${result.formatted(s.average)}", color = Noyer)
                                Text("Variation totale : ${if (s.change > 0) "+" else ""}${result.formatted(s.change)}" +
                                    (s.changePercent?.let { " (${if (it > 0) "+" else ""}${fmt(it, 1)} %)" } ?: ""), color = Noyer)
                            }
                        }
                    }
                }
                item {
                    Card(colors = CardDefaults.cardColors(containerColor = CardBg),
                        shape = RoundedCornerShape(18.dp)) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("🔔 Objectif / seuil d'alerte local", fontWeight = FontWeight.Bold, color = Noyer)
                            Text("Prévenu dans l'application dès que la dernière valeur franchit ton seuil. Aucune notification externe.",
                                color = Noyer, style = MaterialTheme.typography.bodySmall)
                            Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                                FilterChip(thresholdAbove, { thresholdAbove = true },
                                    label = { Text("Au-dessus de") })
                                FilterChip(!thresholdAbove, { thresholdAbove = false },
                                    label = { Text("En dessous de") })
                            }
                            Row(verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedTextField(thresholdInput, { thresholdInput = it },
                                    Modifier.weight(1f), singleLine = true,
                                    placeholder = { Text("Valeur${result.definition.unit}") },
                                    shape = RoundedCornerShape(12.dp))
                                Button(onClick = {
                                    parsePriceInput(thresholdInput)?.let {
                                        onAddThreshold(thresholdAbove, it); thresholdInput = ""
                                    }
                                }, enabled = parsePriceInput(thresholdInput) != null) { Text("Ajouter") }
                            }
                        }
                    }
                }
                item { Text("Historique annuel", style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold, color = Noyer) }
                val years = result.points.sortedByDescending { it.year }
                items(if (showAllYears) years else years.take(15), key = { it.year }) { point ->
                    Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 3.dp),
                        horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(point.year.toString(), color = Noyer)
                        Text(result.formatted(point.value), color = Noyer, fontWeight = FontWeight.SemiBold)
                    }
                }
                if (years.size > 15) item {
                    OutlinedButton(onClick = { showAllYears = !showAllYears }, Modifier.fillMaxWidth()) {
                        Text(if (showAllYears) "Réduire" else "Tout l'historique (${years.size} années)")
                    }
                }
            }
        }
    }
}

@Composable
private fun RankingList(ranked: List<Ranked>, result: IndicatorResult, highlight: String) {
    val maxVal = ranked.maxOfOrNull { it.value } ?: 1.0
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("Dernière valeur connue par territoire (années parfois différentes, affichées).",
            color = Noyer, style = MaterialTheme.typography.bodySmall)
        ranked.take(20).forEachIndexed { index, entry ->
            Column {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("${index + 1}. ${entry.label}",
                        color = Noyer,
                        fontWeight = if (entry.label == highlight) FontWeight.Bold else FontWeight.Normal)
                    Text("${result.formatted(entry.value)} (${entry.year})", color = Noyer)
                }
                LinearProgressIndicator(
                    progress = { if (maxVal > 0) (entry.value / maxVal).toFloat().coerceIn(0f, 1f) else 0f },
                    modifier = Modifier.fillMaxWidth().height(6.dp),
                    color = if (entry.label == highlight) Color(0xFFB3541E) else Oasis,
                    trackColor = Creme)
            }
        }
        if (ranked.size > 20) Text("… et ${ranked.size - 20} autres territoires.",
            color = Noyer, style = MaterialTheme.typography.bodySmall)
    }
}

// ---------- Comparer ----------

@Composable
private fun CompareScreen(
    repository: WorldBankRepository, country: Country, results: List<IndicatorResult>
) {
    var mode by remember { mutableIntStateOf(0) } // 0 pays, 1 indicateurs
    var definition by remember { mutableStateOf(OfficialIndicators.all.first { it.id == "FP.CPI.TOTL.ZG" }) }
    var selectedCountries by remember {
        mutableStateOf(listOf("FRA", "DEU", "ESP", "ITA", "USA"))
    }
    var compareData by remember { mutableStateOf<Map<String, IndicatorResult>>(emptyMap()) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var selectedIndicators by remember {
        mutableStateOf(listOf("FP.CPI.TOTL.ZG", "NY.GDP.MKTP.KD.ZG", "SL.UEM.TOTL.ZS"))
    }
    val scope = rememberCoroutineScope()

    fun loadComparison() {
        val targets = WorldBankRepository.countries.filter { it.code in selectedCountries }
        if (targets.isEmpty()) return
        loading = true; error = null
        scope.launch {
            try {
                compareData = repository.loadIndicatorForCountries(definition, targets)
            } catch (e: Exception) {
                error = e.message ?: "Comparaison indisponible."
            } finally { loading = false }
        }
    }
    LaunchedEffect(definition, selectedCountries) { if (mode == 0) loadComparison() }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Text("Comparer", style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold, color = Noyer)
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                FilterChip(mode == 0, { mode = 0 }, label = { Text("Pays entre eux") })
                FilterChip(mode == 1, { mode = 1 }, label = { Text("Indicateurs (${country.name})") })
            }
        }
        if (mode == 0) {
            item { Text("1 · Indicateur", fontWeight = FontWeight.Bold, color = Noyer) }
            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    items(OfficialIndicators.all, key = { it.id }) { def ->
                        FilterChip(definition.id == def.id, { definition = def },
                            label = { Text(def.title) })
                    }
                }
            }
            item {
                Text("2 · Pays (6 maximum, ${selectedCountries.size} choisi(s))",
                    fontWeight = FontWeight.Bold, color = Noyer)
            }
            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    items(WorldBankRepository.countries, key = { it.code }) { c ->
                        val selected = c.code in selectedCountries
                        FilterChip(selected, {
                            selectedCountries = when {
                                selected -> selectedCountries - c.code
                                selectedCountries.size >= 6 -> selectedCountries
                                else -> selectedCountries + c.code
                            }
                        }, label = { Text(c.name) })
                    }
                }
            }
            if (loading) item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(20.dp), color = Oasis, strokeWidth = 2.dp)
                    Spacer(Modifier.width(10.dp)); Text("Chargement de la comparaison…", color = Noyer)
                }
            }
            error?.let { msg ->
                item {
                    Card(colors = CardDefaults.cardColors(containerColor = CardBg)) {
                        Column(Modifier.padding(16.dp)) {
                            Text(msg, color = Noyer)
                            TextButton(onClick = { loadComparison() }) { Text("Réessayer") }
                        }
                    }
                }
            }
            val series = WorldBankRepository.countries
                .filter { it.code in selectedCountries }
                .mapNotNull { c -> compareData[c.code]?.let { c.name to it.points } }
            if (series.isNotEmpty()) {
                item {
                    Card(colors = CardDefaults.cardColors(containerColor = CardBg),
                        shape = RoundedCornerShape(18.dp)) {
                        Column(Modifier.padding(16.dp)) {
                            Text("${definition.title} — ${definition.unit.trim()} · ${definition.nature}",
                                fontWeight = FontWeight.Bold, color = Noyer)
                            Text("Source : Banque mondiale · ${definition.id}",
                                color = Noyer, style = MaterialTheme.typography.labelSmall)
                            Spacer(Modifier.height(8.dp))
                            MultiLineChart(series)
                            val common = commonYears(series.map { it.second })
                            if (common.isNotEmpty()) {
                                Text("Années communes à tous : ${common.first()} → ${common.last()} (${common.size} années).",
                                    color = Noyer, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
                item {
                    Card(colors = CardDefaults.cardColors(containerColor = CardBg),
                        shape = RoundedCornerShape(18.dp)) {
                        Column(Modifier.padding(16.dp)) {
                            Text("Classement (dernière valeur)", fontWeight = FontWeight.Bold, color = Noyer)
                            Spacer(Modifier.height(6.dp))
                            val probe = compareData.values.first()
                            RankingList(ranking(series), probe, country.name)
                        }
                    }
                }
            }
        } else {
            item {
                Text("Indicateurs à comparer pour ${country.name} (4 maximum). " +
                    "Unités différentes : chaque série est ramenée en base 100 à sa première observation, " +
                    "on compare donc les évolutions, pas les niveaux.",
                    color = Noyer, style = MaterialTheme.typography.bodySmall)
            }
            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    items(OfficialIndicators.all, key = { it.id }) { def ->
                        val selected = def.id in selectedIndicators
                        FilterChip(selected, {
                            selectedIndicators = when {
                                selected -> selectedIndicators - def.id
                                selectedIndicators.size >= 4 -> selectedIndicators
                                else -> selectedIndicators + def.id
                            }
                        }, label = { Text(def.title) })
                    }
                }
            }
            val series = selectedIndicators.mapNotNull { id ->
                results.firstOrNull { it.definition.id == id }?.let {
                    it.definition.title to normalizeBase100(it.points)
                }
            }
            if (results.isEmpty()) item {
                Text("Les données de ${country.name} se chargent depuis l'Accueil…", color = Noyer)
            } else if (series.isNotEmpty()) item {
                Card(colors = CardDefaults.cardColors(containerColor = CardBg),
                    shape = RoundedCornerShape(18.dp)) {
                    Column(Modifier.padding(16.dp)) {
                        Text("Évolutions comparées (base 100)", fontWeight = FontWeight.Bold, color = Noyer)
                        Text("Source : Banque mondiale · ${country.name}",
                            color = Noyer, style = MaterialTheme.typography.labelSmall)
                        Spacer(Modifier.height(8.dp))
                        MultiLineChart(series)
                    }
                }
            }
        }
    }
}

// ---------- Mes prix / objets personnels ----------

@Composable
private fun PricesScreen(items: List<TrackedItem>, saveItems: (List<TrackedItem>) -> Unit) {
    var search by remember { mutableStateOf("") }
    var deferredSearch by remember { mutableStateOf("") }
    var showAdd by remember { mutableStateOf(false) }
    var entryFor by remember { mutableStateOf<TrackedItem?>(null) }
    var expandedId by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(search) { delay(250); deferredSearch = search }

    val filtered = items.filter {
        deferredSearch.isBlank() || it.name.contains(deferredSearch, true) ||
            it.category.contains(deferredSearch, true) || it.store.contains(deferredSearch, true)
    }.sortedWith(compareByDescending<TrackedItem> { it.favorite }
        .thenByDescending { it.sortedEntries.lastOrNull()?.date ?: "" })

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Mes prix et objets", style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold, color = Noyer)
                    Text("Ton suivi personnel, saisi par toi, gardé sur le téléphone. " +
                        "${items.size} objet(s) suivi(s).",
                        color = Noyer, style = MaterialTheme.typography.bodySmall)
                }
                Button(onClick = { showAdd = true }) {
                    Icon(Icons.Outlined.Add, null); Text("Objet")
                }
            }
        }
        item {
            OutlinedTextField(search, { search = it }, Modifier.fillMaxWidth(), singleLine = true,
                leadingIcon = { Icon(Icons.Outlined.Search, null) },
                placeholder = { Text("Rechercher un objet, une catégorie, un magasin…") },
                shape = RoundedCornerShape(14.dp))
        }
        if (items.isEmpty()) item {
            Card(colors = CardDefaults.cardColors(containerColor = CardBg),
                shape = RoundedCornerShape(18.dp)) {
                Column(Modifier.padding(16.dp)) {
                    Text("Rien pour l'instant.", fontWeight = FontWeight.Bold, color = Noyer)
                    Text("Ajoute un produit ou un objet (café, essence, loyer, abonnement…), " +
                        "note son prix aujourd'hui, puis reviens noter le prix suivant : " +
                        "LeafStats trace l'évolution, le plus bas, le plus haut et t'alerte " +
                        "quand ton prix cible est atteint.",
                        color = Noyer, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        items(filtered, key = { it.id }) { item ->
            PriceCard(item, expandedId == item.id,
                onExpand = { expandedId = if (expandedId == item.id) null else item.id },
                onToggleFavorite = {
                    saveItems(items.map { if (it.id == item.id) it.copy(favorite = !it.favorite) else it })
                },
                onAddEntry = { entryFor = item },
                onDelete = { saveItems(items.filter { it.id != item.id }) },
                onDeleteEntry = { entry ->
                    saveItems(items.map {
                        if (it.id == item.id) it.copy(entries = it.entries - entry) else it
                    })
                })
        }
        if (filtered.isEmpty() && items.isNotEmpty()) item {
            Text("Aucun objet ne correspond à cette recherche.", color = Noyer)
        }
    }

    if (showAdd) AddItemDialog(
        onDismiss = { showAdd = false },
        onConfirm = { newItem -> saveItems(items + newItem); showAdd = false }
    )
    entryFor?.let { item ->
        AddEntryDialog(item, onDismiss = { entryFor = null }, onConfirm = { entry ->
            saveItems(items.map {
                if (it.id == item.id) it.copy(entries = (it.entries + entry).sortedBy { e -> e.date }) else it
            })
            entryFor = null
        })
    }
}

@Composable
private fun PriceCard(
    item: TrackedItem, expanded: Boolean, onExpand: () -> Unit,
    onToggleFavorite: () -> Unit, onAddEntry: () -> Unit,
    onDelete: () -> Unit, onDeleteEntry: (PriceEntry) -> Unit
) {
    Card(colors = CardDefaults.cardColors(
        containerColor = if (item.targetReached) Color(0xFFFFE3B3) else CardBg),
        shape = RoundedCornerShape(18.dp),
        modifier = Modifier.fillMaxWidth().clickable { onExpand() }) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(item.name, color = Noyer, fontWeight = FontWeight.SemiBold)
                    Text(item.category + if (item.store.isNotBlank()) " · ${item.store}" else "",
                        color = Noyer, style = MaterialTheme.typography.labelSmall)
                }
                if (item.lastPrice != null) {
                    Column(horizontalAlignment = Alignment.End) {
                        Text("${fmt(item.lastPrice!!)} ${item.unit}", color = Noyer,
                            style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        Text(item.sortedEntries.last().date, color = Noyer,
                            style = MaterialTheme.typography.labelSmall)
                    }
                }
                IconButton(onClick = onToggleFavorite) {
                    Icon(Icons.Outlined.Star,
                        "Favori", tint = if (item.favorite) OrNaturel else BrunSable)
                }
            }
            if (item.entries.isNotEmpty()) {
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    Text("Plus bas ${fmt(item.minPrice!!)} ${item.unit}",
                        color = Oasis, style = MaterialTheme.typography.bodySmall)
                    Text("Plus haut ${fmt(item.maxPrice!!)} ${item.unit}",
                        color = Color(0xFFB3541E), style = MaterialTheme.typography.bodySmall)
                    item.changePercent?.let {
                        Text("${if (it > 0) "+" else ""}${fmt(it, 1)} % depuis le 1er relevé",
                            color = Noyer, style = MaterialTheme.typography.bodySmall)
                    }
                }
                item.targetPrice?.let {
                    Text(if (item.targetReached) "🔔 Prix cible ${fmt(it)} ${item.unit} atteint !"
                        else "Prix cible : ${fmt(it)} ${item.unit}",
                        color = Noyer, style = MaterialTheme.typography.bodySmall,
                        fontWeight = if (item.targetReached) FontWeight.Bold else FontWeight.Normal)
                }
            } else {
                Text("Aucun prix relevé pour l'instant.", color = Noyer,
                    style = MaterialTheme.typography.bodySmall)
            }
            if (expanded) {
                if (item.entries.size >= 2) {
                    MultiLineChart(listOf(item.name to item.sortedEntries.mapIndexed { index, entry ->
                        DataPoint(index, entry.price)
                    }), height = 120)
                    Text("Relevés du ${item.sortedEntries.first().date} au ${item.sortedEntries.last().date} · moyenne ${fmt(item.averagePrice ?: 0.0)} ${item.unit}",
                        color = Noyer, style = MaterialTheme.typography.labelSmall)
                }
                item.sortedEntries.reversed().take(12).forEach { entry ->
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(entry.date, color = Noyer, modifier = Modifier.weight(1f))
                        if (entry.note.isNotBlank()) Text(entry.note, color = Noyer,
                            style = MaterialTheme.typography.bodySmall)
                        Spacer(Modifier.width(8.dp))
                        Text("${fmt(entry.price)} ${item.unit}", color = Noyer,
                            fontWeight = FontWeight.SemiBold)
                        IconButton(onClick = { onDeleteEntry(entry) }) {
                            Icon(Icons.Outlined.Delete, "Supprimer ce relevé", tint = Noyer)
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = onAddEntry) { Text("＋ Noter un prix") }
                    OutlinedButton(onClick = onDelete) { Text("Supprimer l'objet") }
                }
            }
        }
    }
}

@Composable
private fun AddItemDialog(onDismiss: () -> Unit, onConfirm: (TrackedItem) -> Unit) {
    var name by remember { mutableStateOf("") }
    var category by remember { mutableStateOf("Courses") }
    var store by remember { mutableStateOf("") }
    var price by remember { mutableStateOf("") }
    var target by remember { mutableStateOf("") }
    val categories = listOf("Courses", "Maison", "Transport", "Abonnement",
        "Énergie", "Santé", "Loisirs", "Objet", "Autre")
    AlertDialog(onDismissRequest = onDismiss,
        title = { Text("Suivre un objet / un prix") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(name, { name = it }, singleLine = true,
                    label = { Text("Nom (ex. Café 1 kg)") }, modifier = Modifier.fillMaxWidth())
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(categories) { cat ->
                        FilterChip(category == cat, { category = cat }, label = { Text(cat) })
                    }
                }
                OutlinedTextField(store, { store = it }, singleLine = true,
                    label = { Text("Magasin / endroit (optionnel)") }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(price, { price = it }, singleLine = true,
                    label = { Text("Prix actuel en € (optionnel)") }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(target, { target = it }, singleLine = true,
                    label = { Text("Prix cible en € (alerte, optionnel)") }, modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            Button(onClick = {
                val firstPrice = parsePriceInput(price)
                onConfirm(TrackedItem(
                    id = UUID.randomUUID().toString(), name = name.trim(),
                    category = category, store = store.trim(),
                    targetPrice = parsePriceInput(target),
                    entries = if (firstPrice != null)
                        listOf(PriceEntry(todayIso(), firstPrice)) else emptyList()))
            }, enabled = name.isNotBlank()) { Text("Ajouter") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Annuler") } })
}

@Composable
private fun AddEntryDialog(item: TrackedItem, onDismiss: () -> Unit, onConfirm: (PriceEntry) -> Unit) {
    var price by remember { mutableStateOf("") }
    var date by remember { mutableStateOf(todayIso()) }
    var note by remember { mutableStateOf("") }
    val valid = parsePriceInput(price) != null && isValidIsoDate(date)
    AlertDialog(onDismissRequest = onDismiss,
        title = { Text("Noter un prix — ${item.name}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(price, { price = it }, singleLine = true,
                    label = { Text("Prix en ${item.unit} (ex. 12,99)") },
                    modifier = Modifier.fillMaxWidth())
                OutlinedTextField(date, { date = it }, singleLine = true,
                    label = { Text("Date (AAAA-MM-JJ)") }, modifier = Modifier.fillMaxWidth(),
                    isError = !isValidIsoDate(date))
                OutlinedTextField(note, { note = it }, singleLine = true,
                    label = { Text("Note (promo, magasin… optionnel)") },
                    modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            Button(onClick = {
                onConfirm(PriceEntry(date.trim(), parsePriceInput(price)!!, note.trim()))
            }, enabled = valid) { Text("Enregistrer") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Annuler") } })
}

// ---------- Plus : seuils, export/import, sources, réglages ----------

@Composable
private fun MoreScreen(
    thresholds: List<Threshold>, saveThresholds: (List<Threshold>) -> Unit,
    country: Country, results: List<IndicatorResult>, items: List<TrackedItem>,
    calm: Boolean, onCalm: (Boolean) -> Unit,
    onExportStatsCsv: () -> Unit, onExportPricesCsv: () -> Unit,
    onExportPricesJson: () -> Unit, onImport: () -> Unit
) {
    val context = LocalContext.current
    var showJournal by remember { mutableStateOf(false) }
    val journal = remember(showJournal) {
        context.getSharedPreferences("leafstats_crash", Context.MODE_PRIVATE)
            .getString("journal", "") ?: ""
    }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Text("Plus", style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold, color = Noyer)
        }
        item { SectionTitle("🔔 Mes seuils et objectifs") }
        if (thresholds.isEmpty()) item {
            Text("Aucun seuil. Ouvre un indicateur puis « Objectif / seuil d'alerte local ».",
                color = Noyer, style = MaterialTheme.typography.bodySmall)
        }
        items(thresholds, key = { it.id }) { t ->
            val latest = if (t.countryCode == country.code)
                results.firstOrNull { it.definition.id == t.indicatorId }?.latest else null
            val reached = thresholdReached(t, latest?.value)
            Card(colors = CardDefaults.cardColors(
                containerColor = if (reached) Color(0xFFFFE3B3) else CardBg),
                shape = RoundedCornerShape(16.dp)) {
                Row(Modifier.fillMaxWidth().padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("${t.indicatorTitle} — ${t.countryName}", color = Noyer,
                            fontWeight = FontWeight.SemiBold)
                        Text("Alerte si ${if (t.above) "≥" else "≤"} ${fmt(t.value)}${t.unit}" +
                            (latest?.let { " · dernière valeur ${fmt(it.value)}${t.unit} (${it.year})" }
                                ?: " · ouvre ce pays pour vérifier") +
                            if (reached) " · 🔔 ATTEINT" else "",
                            color = Noyer, style = MaterialTheme.typography.bodySmall)
                    }
                    IconButton(onClick = { saveThresholds(thresholds - t) }) {
                        Icon(Icons.Outlined.Delete, "Supprimer le seuil", tint = Noyer)
                    }
                }
            }
        }
        item { SectionTitle("Exporter / importer") }
        item {
            Card(colors = CardDefaults.cardColors(containerColor = CardBg),
                shape = RoundedCornerShape(16.dp)) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Tes données personnelles restent à toi : exporte-les en fichier, " +
                        "réimporte-les sans doublons (mêmes objets et relevés reconnus).",
                        color = Noyer, style = MaterialTheme.typography.bodySmall)
                    OutlinedButton(onClick = onExportStatsCsv, Modifier.fillMaxWidth(),
                        enabled = results.isNotEmpty()) {
                        Text("Exporter les stats ${country.name} (CSV)")
                    }
                    OutlinedButton(onClick = onExportPricesCsv, Modifier.fillMaxWidth(),
                        enabled = items.isNotEmpty()) { Text("Exporter mes prix (CSV)") }
                    OutlinedButton(onClick = onExportPricesJson, Modifier.fillMaxWidth(),
                        enabled = items.isNotEmpty()) { Text("Exporter mes prix (JSON, réimportable)") }
                    Button(onClick = onImport, Modifier.fillMaxWidth()) {
                        Text("Importer mes prix (JSON LeafStats)")
                    }
                    Text("Le sélecteur montre tous les fichiers ; choisis ton export .json, " +
                        "souvent dans Téléchargements.",
                        color = Noyer, style = MaterialTheme.typography.labelSmall)
                }
            }
        }
        item { SectionTitle("Sources et fiabilité") }
        item {
            Card(colors = CardDefaults.cardColors(containerColor = CardBg),
                shape = RoundedCornerShape(16.dp)) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Banque mondiale — connectée : ${OfficialIndicators.all.size} indicateurs, " +
                        "${WorldBankRepository.countries.size} territoires, historique jusqu'à 70 années, cache hors ligne par pays.",
                        color = Noyer, style = MaterialTheme.typography.bodySmall)
                    Text("Règles : sources officielles uniquement, aucun chiffre fictif, " +
                        "observations et estimations étiquetées, aucune prévision présentée comme un fait. " +
                        "Tes prix personnels sont saisis par toi et ne sont jamais mélangés aux statistiques officielles.",
                        color = Noyer, style = MaterialTheme.typography.bodySmall)
                    Text("À intégrer plus tard si utile : INSEE, Eurostat, OCDE, OIT, OMS, FAO, Nations unies.",
                        color = Noyer, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        item { SectionTitle("Réglages") }
        item {
            Card(colors = CardDefaults.cardColors(containerColor = CardBg),
                shape = RoundedCornerShape(16.dp)) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Mode calme", color = Noyer, fontWeight = FontWeight.SemiBold)
                            Text("Allège l'affichage (mini-graphiques masqués sur l'Accueil).",
                                color = Noyer, style = MaterialTheme.typography.bodySmall)
                        }
                        Switch(calm, onCalm)
                    }
                    OutlinedButton(onClick = { showJournal = !showJournal },
                        Modifier.fillMaxWidth()) {
                        Text(if (showJournal) "Masquer le journal de plantage"
                            else "Journal de plantage")
                    }
                    if (showJournal) {
                        Text(journal.ifBlank { "Aucun plantage enregistré. 🎉" },
                            color = Noyer, style = MaterialTheme.typography.bodySmall)
                        if (journal.isNotBlank()) TextButton(onClick = {
                            context.getSharedPreferences("leafstats_crash", Context.MODE_PRIVATE)
                                .edit().remove("journal").apply()
                            showJournal = false
                        }) { Text("Effacer le journal") }
                    }
                    Text("LeafStats 0.4.0 · Installer par-dessus l'ancienne version, ne jamais désinstaller : " +
                        "tes prix, seuils, favoris et le cache vivent dans l'application.",
                        color = Noyer, style = MaterialTheme.typography.labelSmall)
                }
            }
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(text, style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.Bold, color = Noyer)
}
