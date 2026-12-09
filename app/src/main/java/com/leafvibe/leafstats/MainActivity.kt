package com.leafvibe.leafstats

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Canvas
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.leafvibe.leafstats.data.Country
import com.leafvibe.leafstats.data.IndicatorResult
import com.leafvibe.leafstats.data.WorldBankRepository
import kotlinx.coroutines.launch

// Palette officielle LeafColour
private val Oasis = Color(0xFF206B4D)       // Vert Oasis
private val Noyer = Color(0xFF6B4935)       // Noyer
private val OrNaturel = Color(0xFFC5A46D)   // Or naturel
private val CremeFoncee = Color(0xFFDCCBB1) // Crème foncée
private val BrunSable = Color(0xFFB69A7B)   // Brun sable
private val Page = CremeFoncee
private val Muted = Noyer

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val repository = WorldBankRepository(applicationContext)
        setContent {
            MaterialTheme(colorScheme = lightColorScheme(
                primary = Oasis,
                onPrimary = Color.White,
                secondary = Noyer,
                onSecondary = Color.White,
                tertiary = OrNaturel,
                background = Page,
                onBackground = Noyer,
                surface = Color(0xFFFFF9F1),
                onSurface = Noyer,
                outline = BrunSable
            )) {
                LeafStatsApp(repository)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LeafStatsApp(repository: WorldBankRepository) {
    var tab by remember { mutableIntStateOf(0) }
    var selectedCountry by remember { mutableStateOf(Country.FRANCE) }
    var results by remember { mutableStateOf<List<IndicatorResult>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var cached by remember { mutableStateOf(false) }
    var updated by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    fun refresh() {
        scope.launch {
            loading = true
            error = null
            try {
                val (data, isCached) = repository.loadCountry(selectedCountry)
                results = data
                cached = isCached
                updated = true
            } catch (e: Exception) {
                error = e.message ?: "Impossible de charger les données."
            } finally {
                loading = false
            }
        }
    }

    LaunchedEffect(selectedCountry) { refresh() }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("LeafStats", fontWeight = FontWeight.Bold, color = Noyer)
                        Text("Observatoire des statistiques", style = MaterialTheme.typography.labelSmall, color = Muted)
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
                NavigationBarItem(selected = tab == 0, onClick = { tab = 0 }, icon = { Icon(Icons.Outlined.Dashboard, null) }, label = { Text("Tableau") })
                NavigationBarItem(selected = tab == 1, onClick = { tab = 1 }, icon = { Icon(Icons.Outlined.Category, null) }, label = { Text("Thèmes") })
                NavigationBarItem(selected = tab == 2, onClick = { tab = 2 }, icon = { Icon(Icons.Outlined.Source, null) }, label = { Text("Sources") })
            }
        },
        containerColor = Page
    ) { padding ->
        when (tab) {
            0 -> Dashboard(Modifier.padding(padding), results, loading, error, cached, selectedCountry, { selectedCountry = it }, ::refresh)
            1 -> Themes(Modifier.padding(padding), results)
            else -> Sources(Modifier.padding(padding), updated)
        }
    }
}

@Composable
private fun Dashboard(
    modifier: Modifier,
    results: List<IndicatorResult>,
    loading: Boolean,
    error: String?,
    cached: Boolean,
    country: Country,
    onCountryChange: (Country) -> Unit,
    refresh: () -> Unit
) {
    var search by remember { mutableStateOf("") }
    val filtered = remember(results, search) {
        if (search.isBlank()) results else results.filter {
            it.definition.title.contains(search, ignoreCase = true) ||
                it.definition.category.contains(search, ignoreCase = true) ||
                it.definition.description.contains(search, ignoreCase = true)
        }
    }
    LazyColumn(modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Card(colors = CardDefaults.cardColors(containerColor = Noyer), shape = RoundedCornerShape(22.dp)) {
                Column(Modifier.fillMaxWidth().padding(20.dp)) {
                    Text("Observer les évolutions", color = Color.White, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(7.dp))
                    Text("Des statistiques officielles pour comprendre l'économie et la société, année après année.", color = CremeFoncee)
                    Spacer(Modifier.height(14.dp))
                    Text("PÉRIMÈTRE GÉOGRAPHIQUE", color = BrunSable, style = MaterialTheme.typography.labelSmall)
                    Spacer(Modifier.height(8.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                        items(WorldBankRepository.countries) { option ->
                            FilterChip(
                                selected = country.code == option.code,
                                onClick = { onCountryChange(option) },
                                label = { Text(option.name) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = Oasis,
                                    selectedLabelColor = Noyer,
                                    labelColor = Color.White
                                )
                            )
                        }
                    }
                }
            }
        }
        item {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                Column {
                    Text("Indicateurs clés", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = Noyer)
                    Text(country.name + " · " + results.size + " séries disponibles", color = Muted, style = MaterialTheme.typography.labelSmall)
                }
                if (loading) CircularProgressIndicator(Modifier.size(22.dp), color = Oasis, strokeWidth = 2.dp)
            }
        }
        item {
            OutlinedTextField(
                value = search,
                onValueChange = { search = it },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                placeholder = { Text("Rechercher un indicateur ou un thème") },
                shape = RoundedCornerShape(14.dp)
            )
        }
        if (loading && results.isEmpty()) item {
            LinearProgressIndicator(Modifier.fillMaxWidth(), color = Oasis)
            Text("Récupération des données officielles…", color = Muted)
        }
        error?.let { message ->
            item {
                Card(colors = CardDefaults.cardColors(containerColor = Color(0xFFF3E8D8))) {
                    Column(Modifier.padding(16.dp)) {
                        Text("Données non disponibles", fontWeight = FontWeight.Bold, color = Noyer)
                        Text(message, color = Muted)
                        TextButton(onClick = refresh) { Text("Réessayer") }
                    }
                }
            }
        }
        if (cached) item { Text("Mode hors ligne ou données partielles : les dernières observations enregistrées sont affichées.", color = Muted, style = MaterialTheme.typography.bodySmall) }
        items(filtered, key = { it.definition.id }) { result -> IndicatorCard(result) }
        if (!loading && filtered.isEmpty() && results.isNotEmpty()) item { Text("Aucun indicateur ne correspond à cette recherche.", color = Muted) }
        if (!loading && results.isNotEmpty()) item {
            Text("Les années de référence peuvent différer selon l'indicateur. Une valeur absente n'est pas remplacée par une estimation inventée.", color = Muted, style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun IndicatorCard(result: IndicatorResult) {
    val latest = result.latest
    val previous = result.previous
    Card(colors = CardDefaults.cardColors(containerColor = Color.White), shape = RoundedCornerShape(18.dp)) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(result.definition.title, color = Noyer, fontWeight = FontWeight.SemiBold)
                    Text(result.definition.category, color = Muted, style = MaterialTheme.typography.labelSmall)
                }
                Surface(color = Color(0xFFE8F0E9), shape = RoundedCornerShape(50)) {
                    Text(if (result.fromCache) "ARCHIVÉ" else "OFFICIEL", Modifier.padding(horizontal = 9.dp, vertical = 5.dp), color = Oasis, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                }
            }
            if (latest != null) {
                Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(result.formatted(latest.value), color = Noyer, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                    Text(latest.year.toString(), color = Muted, modifier = Modifier.padding(bottom = 5.dp))
                }
                if (previous != null) {
                    val delta = latest.value - previous.value
                    val prefix = if (delta > 0) "+" else ""
                    Text("$prefix${result.formatted(delta)} depuis ${previous.year}", color = if (delta >= 0) Color(0xFF168A45) else Noyer, style = MaterialTheme.typography.bodySmall)
                }
                Sparkline(result.points.map { it.value })
                Text(result.definition.description, color = Muted, style = MaterialTheme.typography.bodySmall)
            } else {
                Text("Aucune observation disponible pour ce territoire.", color = Muted)
            }
            Text("Source : Banque mondiale · ${result.definition.id}", color = Muted, style = MaterialTheme.typography.labelSmall)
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
        val points = values.mapIndexed { index, value ->
            Offset(
                x = size.width * index / (values.size - 1).toFloat(),
                y = size.height - ((value - min) / range).toFloat() * (size.height - 6.dp.toPx()) - 3.dp.toPx()
            )
        }
        for (i in 0 until points.lastIndex) {
            drawLine(Oasis, points[i], points[i + 1], strokeWidth = 3.dp.toPx(), cap = StrokeCap.Round)
        }
    }
}

@Composable
private fun Themes(modifier: Modifier, results: List<IndicatorResult>) {
    val themes = listOf(
        "Emploi et recrutement" to "Chômage, taux d'emploi et participation au marché du travail",
        "Métiers et professions" to "Effectifs, rémunérations et évolution des métiers",
        "Banques et finance" to "Crédit au secteur privé et financement de l'économie",
        "Économie et entreprises" to "PIB, inflation et richesse par habitant",
        "Logement" to "Prix, loyers, construction et accès au logement",
        "Éducation" to "Scolarité, diplômes et enseignement",
        "Santé et population" to "Démographie et espérance de vie",
        "Environnement et énergie" to "Énergies renouvelables et émissions de CO₂",
        "Transports" to "Mobilité et infrastructures",
        "Numérique" to "Accès à Internet et transformation numérique",
        "Comparaisons internationales" to "Comparer les pays et les périodes"
    )
    LazyColumn(modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item { Text("Tous les domaines", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, color = Noyer) }
        items(themes) { (title, description) ->
            val count = results.count { result ->
                when (title) {
                    "Emploi et recrutement" -> result.definition.category == "Emploi"
                    "Banques et finance" -> result.definition.category == "Finance"
                    "Économie et entreprises" -> result.definition.category == "Économie"
                    "Éducation" -> result.definition.category == "Éducation"
                    "Santé et population" -> result.definition.category == "Santé" || result.definition.category == "Population"
                    "Environnement et énergie" -> result.definition.category == "Environnement"
                    "Numérique" -> result.definition.category == "Numérique"
                    else -> false
                }
            }
            Card(colors = CardDefaults.cardColors(containerColor = Color.White)) {
                Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(title, color = Noyer, fontWeight = FontWeight.SemiBold)
                        Text(description, color = Muted, style = MaterialTheme.typography.bodySmall)
                    }
                    if (count > 0) Text("$count", color = Color(0xFF168A45), fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun Sources(modifier: Modifier, loaded: Boolean) {
    val sources = listOf(
        "Banque mondiale" to "Connectée · Indicateurs mondiaux et séries historiques",
        "INSEE" to "À intégrer · Statistiques officielles françaises",
        "Eurostat" to "À intégrer · Union européenne",
        "OCDE" to "À intégrer · Comparaisons économiques et sociales",
        "OIT / ILOSTAT" to "À intégrer · Emploi et professions",
        "OMS" to "À intégrer · Santé publique",
        "FAO" to "À intégrer · Agriculture et alimentation",
        "Nations unies" to "À intégrer · Indicateurs mondiaux"
    )
    LazyColumn(modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item { Text("Sources et fiabilité", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, color = Noyer) }
        item { Text("Chaque donnée conserve sa source, son code, son unité, son territoire et son année de référence.", color = Muted) }
        items(sources) { (name, status) ->
            Card(colors = CardDefaults.cardColors(containerColor = Color.White)) {
                Column(Modifier.fillMaxWidth().padding(16.dp)) {
                    Text(name, color = Noyer, fontWeight = FontWeight.SemiBold)
                    Text(status, color = Muted, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        item { Text(if (loaded) "Dernière tentative de synchronisation effectuée pendant cette session." else "Les sources seront interrogées au démarrage et lors de l'actualisation.", color = Muted, style = MaterialTheme.typography.bodySmall) }
    }
}
