package com.canett.soundbar.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Radio
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Wallpaper
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.canett.soundbar.BarState
import com.canett.soundbar.Engine
import com.canett.soundbar.data.Store
import com.canett.soundbar.radio.Country
import com.canett.soundbar.radio.Station
import com.canett.soundbar.stage.Stage
import com.canett.soundbar.t
import java.text.Normalizer
import java.util.UUID
import kotlin.math.roundToInt

/** Drapeau à partir du code pays (FR → 🇫🇷). */
fun flag(code: String): String {
    if (code.length != 2) return "🌍"
    val up = code.uppercase()
    if (up.any { it !in 'A'..'Z' }) return "🌍"
    return up.map { String(Character.toChars(0x1F1E6 + (it - 'A'))) }.joinToString("")
}

/** Pour chercher sans se soucier des accents ni des majuscules. */
fun fold(s: String): String =
    Normalizer.normalize(s, Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "").lowercase().trim()

@Composable
fun StationLogo(station: Station) {
    Box(
        Modifier
            .size(44.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            Icons.Filled.Radio,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(22.dp),
        )
        if (station.favicon.isNotBlank()) {
            AsyncImage(
                model = station.favicon,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.matchParentSize(),
            )
        }
    }
}

@Composable
fun StationRow(
    station: Station,
    favorite: Boolean,
    playing: Boolean,
    onPlay: () -> Unit,
    onFavorite: () -> Unit,
    extra: @Composable RowScope.() -> Unit = {},
) {
    ListItem(
        modifier = Modifier.clickable(onClick = onPlay),
        leadingContent = { StationLogo(station) },
        headlineContent = {
            Text(
                station.name,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                fontWeight = if (playing) FontWeight.Bold else null,
                color = if (playing) MaterialTheme.colorScheme.primary else Color.Unspecified,
            )
        },
        supportingContent = {
            Text(
                (if (playing) "▶ " else "") + station.details,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        trailingContent = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                extra()
                IconButton(onClick = onFavorite) {
                    Icon(
                        if (favorite) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                        contentDescription = if (favorite) t("station.removeFav") else t("station.addFav"),
                        tint = if (favorite) MaterialTheme.colorScheme.primary else LocalContentColor.current,
                    )
                }
            }
        },
    )
}

@Composable
fun CountryDialog(current: String, onPick: (String) -> Unit, onDismiss: () -> Unit) {
    var countries by remember { mutableStateOf<List<Country>>(emptyList()) }
    var failed by remember { mutableStateOf<String?>(null) }
    var filter by remember { mutableStateOf("") }
    LaunchedEffect(Unit) {
        try {
            countries = com.canett.soundbar.radio.RadioBrowser.countries()
        } catch (e: Exception) {
            failed = e.message ?: "?"
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = { TextButton(onClick = onDismiss) { Text(t("common.close")) } },
        title = { Text(t("country.title")) },
        text = {
            Column {
                OutlinedTextField(
                    value = filter,
                    onValueChange = { filter = it },
                    singleLine = true,
                    placeholder = { Text(t("country.search")) },
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
                val error = failed
                when {
                    error != null -> Text(t("country.unavailable", "e" to error))
                    countries.isEmpty() -> CircularProgressIndicator(Modifier.padding(16.dp))
                    else -> {
                        val f = fold(filter)
                        val shown = countries.filter { f.isEmpty() || fold(it.name).contains(f) || it.code.equals(f, true) }
                        LazyColumn(Modifier.heightIn(max = 420.dp)) {
                            item { CountryLine("🌍", t("country.world"), null, current.isBlank()) { onPick("") } }
                            items(shown, key = { it.code }) { c ->
                                CountryLine(flag(c.code), c.name, c.count, c.code == current) { onPick(c.code) }
                            }
                        }
                    }
                }
            }
        },
    )
}

@Composable
private fun CountryLine(emoji: String, name: String, count: Int?, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(emoji)
        Spacer(Modifier.width(10.dp))
        Text(
            name,
            modifier = Modifier.weight(1f),
            fontWeight = if (selected) FontWeight.Bold else null,
            color = if (selected) MaterialTheme.colorScheme.primary else Color.Unspecified,
        )
        if (count != null) {
            Text("$count", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
fun AddStationDialog(onAdd: (Station) -> Unit, onDismiss: () -> Unit) {
    var name by remember { mutableStateOf("") }
    var url by remember { mutableStateOf("") }
    val valid = url.trim().startsWith("http://", true) || url.trim().startsWith("https://", true)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(t("add.title")) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(t("add.name")) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = url,
                    onValueChange = { url = it },
                    label = { Text(t("add.url")) },
                    placeholder = { Text("https://…/flux.mp3") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(
                    t("add.hint"),
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = valid,
                onClick = {
                    val u = url.trim()
                    val label = name.trim().ifBlank { android.net.Uri.parse(u).host ?: t("add.defaultName") }
                    onAdd(Station(uuid = Station.MANUAL_PREFIX + UUID.randomUUID(), name = label, url = u))
                },
            ) { Text(t("add.add")) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(t("common.cancel")) } },
    )
}

@Composable
fun SwitchRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f).padding(end = 12.dp))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
fun LabeledSlider(
    label: String,
    value: String,
    current: Float,
    range: ClosedFloatingPointRange<Float>,
    steps: Int,
    onChange: (Float) -> Unit,
) {
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, Modifier.weight(1f))
            Text(value, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
        }
        Slider(value = current, onValueChange = onChange, valueRange = range, steps = steps)
    }
}

private fun modeIcon(mode: BarState.Mode): ImageVector = when (mode) {
    BarState.Mode.MIC -> Icons.Filled.Mic
    BarState.Mode.FILES -> Icons.Filled.LibraryMusic
    BarState.Mode.CAPTURE -> Icons.Filled.PhoneAndroid
    else -> Icons.Filled.Radio
}

private fun statsLine(n: BarState.Now): String {
    val parts = ArrayList<String>()
    parts += if (n.playing) t("now.onBar") else t("now.preparing")
    if (n.kbPerSec > 0) parts += t("now.speed", "n" to n.kbPerSec)
    if (n.latencyMs > 0) parts += t("now.delay", "n" to (n.latencyMs + 500) / 1000)
    if (n.gaps > 0) parts += t("now.gaps", "n" to n.gaps)
    if (n.dropped > 0) parts += t("now.dropped", "n" to n.dropped)
    return parts.joinToString(" · ")
}

/** Bandeau « en cours » au-dessus des onglets : titre, état, volume de la barre, arrêt. */
@Composable
fun NowPlayingCard(store: Store) {
    val now by BarState.now.collectAsState()
    if (now.mode == BarState.Mode.IDLE) return
    val ctx = LocalContext.current
    val settings by store.settings.collectAsState()
    var volume by remember { mutableFloatStateOf(settings.volume.toFloat()) }
    LaunchedEffect(now.mode) {
        Engine.readVolume(ctx)?.let { v ->
            volume = v.toFloat()
            store.updateSettings { it.copy(volume = v) }
        }
    }
    // La molette de la barre fait bouger le curseur.
    val stage by Stage.state.collectAsState()
    LaunchedEffect(stage.volume) {
        if (stage.volume >= 0) volume = stage.volume.toFloat()
    }
    var sheet by remember { mutableStateOf(false) }
    if (sheet) BackdropSheet(store) { sheet = false }
    Surface(color = MaterialTheme.colorScheme.surfaceVariant, tonalElevation = 3.dp) {
        Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(modeIcon(now.mode), contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        now.title,
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val line = now.detail.ifBlank { if (now.error) "" else now.status }
                    if (line.isNotBlank()) {
                        Text(line, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Text(
                        if (now.error) now.status else statsLine(now),
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        color = if (now.error) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (now.mode != BarState.Mode.MIC) {
                    IconButton(onClick = { sheet = true }) {
                        Icon(
                            Icons.Filled.Wallpaper,
                            contentDescription = t("bg.open"),
                            tint = if (stage.hidden) MaterialTheme.colorScheme.error else LocalContentColor.current,
                        )
                    }
                }
                if (now.mode == BarState.Mode.FILES) {
                    IconButton(onClick = { Engine.next(ctx) }) { Icon(Icons.Filled.SkipNext, contentDescription = t("now.next")) }
                }
                IconButton(onClick = { Engine.stop(ctx) }) { Icon(Icons.Filled.Stop, contentDescription = t("now.stop")) }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    Icons.AutoMirrored.Filled.VolumeUp,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Slider(
                    value = volume,
                    onValueChange = { volume = it },
                    onValueChangeFinished = {
                        val v = volume.roundToInt()
                        Engine.setVolume(ctx, v)
                        store.updateSettings { it.copy(volume = v) }
                    },
                    valueRange = 0f..100f,
                    modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
                )
                Text("${volume.roundToInt()}%", style = MaterialTheme.typography.labelSmall, modifier = Modifier.width(40.dp))
            }
        }
    }
}
