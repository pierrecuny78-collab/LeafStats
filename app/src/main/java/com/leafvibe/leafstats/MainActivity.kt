package com.leafvibe.leafstats

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

private val Navy = Color(0xFF0F1B2B)
private val Green = Color(0xFF22C55E)
private val Page = Color(0xFFF3F6F4)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(colorScheme = lightColorScheme(primary = Green, onPrimary = Navy, secondary = Navy, background = Page, surface = Color.White)) {
                LeafStatsApp()
            }
        }
    }
}

private data class Category(val name: String, val description: String, val icon: ImageVector)
private val categories = listOf(
    Category("Emploi et recrutement", "Chômage, embauches, offres et évolution du travail", Icons.Outlined.Work),
    Category("Métiers et professions", "Effectifs, rémunérations et transformations des métiers", Icons.Outlined.Groups),
    Category("Banques et finance", "Crédits, épargne, établissements et indicateurs financiers", Icons.Outlined.AccountBalance),
    Category("Économie et entreprises", "Activité, créations, défaillances et conjoncture", Icons.Outlined.Business),
    Category("Logement", "Prix, loyers, construction et accès au logement", Icons.Outlined.Home),
    Category("Éducation", "Scolarité, diplômes et enseignement supérieur", Icons.Outlined.School),
    Category("Santé et population", "Démographie et indicateurs de santé publique", Icons.Outlined.LocalHospital),
    Category("Environnement et énergie", "Climat, émissions, ressources et consommation", Icons.Outlined.Eco),
    Category("Transports", "Mobilité, infrastructures et déplacements", Icons.Outlined.DirectionsTransit),
    Category("Comparaisons internationales", "Comparer les pays et les périodes", Icons.Outlined.Public)
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LeafStatsApp() {
    var tab by remember { mutableIntStateOf(0) }
    Scaffold(
        topBar = { TopAppBar(title = { Column {
            Text("LeafStats", fontWeight = FontWeight.Bold, color = Navy)
            Text("Observatoire des statistiques", style = MaterialTheme.typography.labelSmall, color = Color.Gray)
        }}) },
        bottomBar = {
            NavigationBar {
                NavigationBarItem(selected = tab == 0, onClick = { tab = 0 }, icon = { Icon(Icons.Outlined.Explore, null) }, label = { Text("Explorer") })
                NavigationBarItem(selected = tab == 1, onClick = { tab = 1 }, icon = { Icon(Icons.Outlined.Source, null) }, label = { Text("Sources") })
            }
        },
        containerColor = Page
    ) { padding ->
        if (tab == 0) Explorer(Modifier.padding(padding)) else Sources(Modifier.padding(padding))
    }
}

@Composable
private fun Explorer(modifier: Modifier = Modifier) {
    LazyColumn(modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Card(colors = CardDefaults.cardColors(containerColor = Navy), shape = RoundedCornerShape(22.dp)) {
                Column(Modifier.padding(20.dp)) {
                    Text("Comprendre le monde avec les données", color = Color.White, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(8.dp))
                    Text("Suivre les évolutions, comparer les années et observer les différences entre pays à partir de sources officielles.", color = Color(0xFFE1E9E4))
                    Spacer(Modifier.height(14.dp))
                    Surface(color = Green, shape = RoundedCornerShape(50)) {
                        Text("France · premier périmètre", Modifier.padding(horizontal = 12.dp, vertical = 7.dp), color = Navy, style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
        }
        item { Text("Explorer par thème", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = Navy) }
        items(categories) { category ->
            Card(colors = CardDefaults.cardColors(containerColor = Color.White), shape = RoundedCornerShape(16.dp)) {
                Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    Surface(color = Color(0xFFE8F7ED), shape = RoundedCornerShape(13.dp)) {
                        Icon(category.icon, null, tint = Color(0xFF168A45), modifier = Modifier.padding(11.dp))
                    }
                    Column(Modifier.weight(1f)) {
                        Text(category.name, color = Navy, fontWeight = FontWeight.SemiBold)
                        Text(category.description, color = Color.Gray, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
        item { Text("Les statistiques réelles seront ajoutées avec leurs sources et périodes de référence. Aucun chiffre fictif n'est affiché.", style = MaterialTheme.typography.bodySmall, color = Color.Gray) }
    }
}

@Composable
private fun Sources(modifier: Modifier = Modifier) {
    val sources = listOf("INSEE · France", "Eurostat · Union européenne", "Banque mondiale · Monde", "OCDE · Comparaisons internationales", "OIT / ILOSTAT · Travail", "OMS · Santé", "FAO · Agriculture et alimentation", "Nations unies · Données mondiales")
    LazyColumn(modifier.fillMaxSize(), contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item { Text("Sources officielles", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, color = Navy) }
        item { Text("Les connecteurs seront ajoutés progressivement. Chaque indicateur indiquera sa provenance, son unité, sa période de référence et sa date de mise à jour.", color = Color.Gray) }
        items(sources) { source ->
            Card(colors = CardDefaults.cardColors(containerColor = Color.White)) {
                Text(source, Modifier.fillMaxWidth().padding(16.dp), color = Navy, fontWeight = FontWeight.Medium)
            }
        }
    }
}
