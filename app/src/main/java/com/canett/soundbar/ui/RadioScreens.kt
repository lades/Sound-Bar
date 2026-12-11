package com.canett.soundbar.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.canett.soundbar.BarState
import com.canett.soundbar.Engine
import com.canett.soundbar.data.Store
import com.canett.soundbar.radio.RadioBrowser
import com.canett.soundbar.radio.Station
import kotlinx.coroutines.launch
import java.util.Locale

private fun countryLabel(code: String): String =
    if (code.isBlank()) "🌍 Monde entier"
    else flag(code) + " " + Locale("", code).getDisplayCountry(Locale.FRENCH).ifBlank { code }

/** Recherche dans l'annuaire mondial Radio Browser. */
@Composable
fun RadioScreen(store: Store) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current
    val settings by store.settings.collectAsState()
    val favorites by store.favorites.collectAsState()
    val now by BarState.now.collectAsState()

    var query by rememberSaveable { mutableStateOf("") }
    var results by remember { mutableStateOf<List<Station>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var canMore by remember { mutableStateOf(false) }
    var countryDialog by remember { mutableStateOf(false) }

    fun search(more: Boolean = false) {
        scope.launch {
            loading = true
            error = null
            try {
                val offset = if (more) results.size else 0
                val page = RadioBrowser.search(query, settings.country, offset)
                results = if (more) (results + page).distinctBy { it.uuid } else page
                canMore = page.size >= RadioBrowser.PAGE
            } catch (e: Exception) {
                error = "Annuaire injoignable : ${e.message ?: "erreur réseau"}"
            } finally {
                loading = false
            }
        }
    }

    LaunchedEffect(settings.country) { search() }

    Column(Modifier.fillMaxSize()) {
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
            singleLine = true,
            placeholder = { Text("Nom, ville, style…") },
            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
            trailingIcon = {
                if (query.isNotEmpty()) {
                    IconButton(onClick = {
                        query = ""
                        search()
                    }) { Icon(Icons.Filled.Clear, contentDescription = "Effacer") }
                }
            },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = {
                focus.clearFocus()
                search()
            }),
        )
        Row(Modifier.padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedButton(onClick = { countryDialog = true }) {
                Icon(Icons.Filled.Public, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(countryLabel(settings.country))
            }
            Spacer(Modifier.weight(1f))
            Text(
                if (query.isBlank()) "Les plus écoutées" else "${results.size} résultat" + if (results.size > 1) "s" else "",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (loading && results.isEmpty()) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
        }
        error?.let {
            Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(16.dp))
        }
        LazyColumn(Modifier.fillMaxSize()) {
            items(results, key = { it.uuid }) { st ->
                StationRow(
                    station = st,
                    favorite = favorites.any { it.uuid == st.uuid },
                    playing = now.mode == BarState.Mode.RADIO && now.stationUuid == st.uuid,
                    onPlay = { Engine.playStation(ctx, st) },
                    onFavorite = { store.toggleFavorite(st) },
                )
            }
            if (canMore) {
                item {
                    TextButton(
                        onClick = { search(more = true) },
                        enabled = !loading,
                        modifier = Modifier.fillMaxWidth().padding(8.dp),
                    ) { Text(if (loading) "Chargement…" else "Plus de résultats") }
                }
            }
            if (!loading && results.isEmpty() && error == null) {
                item { Text("Aucune radio trouvée.", Modifier.padding(16.dp)) }
            }
        }
    }

    if (countryDialog) {
        CountryDialog(
            current = settings.country,
            onPick = { code ->
                store.updateSettings { it.copy(country = code) }
                countryDialog = false
            },
            onDismiss = { countryDialog = false },
        )
    }
}

/** Les radios favorites, dans l'ordre choisi. */
@Composable
fun FavoritesScreen(store: Store) {
    val ctx = LocalContext.current
    val favorites by store.favorites.collectAsState()
    val now by BarState.now.collectAsState()
    var addOpen by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize()) {
        if (favorites.isEmpty()) {
            Text(
                "Aucune radio favorite pour l'instant. Touchez le cœur d'une radio dans l'onglet Radios, " +
                    "ou ajoutez-en une par l'adresse de son flux.",
                Modifier.padding(16.dp),
                style = MaterialTheme.typography.bodyMedium,
            )
        }
        LazyColumn(Modifier.weight(1f)) {
            itemsIndexed(favorites, key = { _, st -> st.uuid }) { i, st ->
                StationRow(
                    station = st,
                    favorite = true,
                    playing = now.mode == BarState.Mode.RADIO && now.stationUuid == st.uuid,
                    onPlay = { Engine.playStation(ctx, st) },
                    onFavorite = { store.toggleFavorite(st) },
                    extra = {
                        IconButton(onClick = { store.moveFavorite(i, -1) }, enabled = i > 0) {
                            Icon(Icons.Filled.KeyboardArrowUp, contentDescription = "Monter")
                        }
                        IconButton(onClick = { store.moveFavorite(i, 1) }, enabled = i < favorites.size - 1) {
                            Icon(Icons.Filled.KeyboardArrowDown, contentDescription = "Descendre")
                        }
                    },
                )
            }
        }
        OutlinedButton(
            onClick = { addOpen = true },
            modifier = Modifier.fillMaxWidth().padding(12.dp),
        ) {
            Icon(Icons.Filled.Add, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text("Ajouter une radio par son adresse")
        }
    }

    if (addOpen) {
        AddStationDialog(
            onAdd = {
                store.addFavorite(it)
                addOpen = false
            },
            onDismiss = { addOpen = false },
        )
    }
}
