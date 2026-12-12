package com.canett.soundbar.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ClearAll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.canett.soundbar.BarState
import com.canett.soundbar.Engine
import com.canett.soundbar.data.Store
import com.canett.soundbar.events.Anim
import com.canett.soundbar.events.EventDef
import com.canett.soundbar.events.Events
import com.canett.soundbar.events.Param
import com.canett.soundbar.events.Pix
import com.canett.soundbar.t
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** L'animation telle que la barre la jouera, LED par LED. */
@Composable
fun AnimPreview(anim: Anim, modifier: Modifier = Modifier) {
    var frame by remember(anim) { mutableIntStateOf(0) }
    LaunchedEffect(anim) {
        while (true) {
            delay(1000L / anim.fps.coerceAtLeast(1))
            frame = (frame + 1) % anim.frames.size
        }
    }
    Canvas(modifier.clip(RoundedCornerShape(8.dp)).background(Color.Black)) {
        val pixels = anim.frames[frame % anim.frames.size]
        val cw = size.width / anim.width
        val ch = size.height / anim.height
        val radius = minOf(cw, ch) * 0.42f
        for (y in 0 until anim.height) {
            for (x in 0 until anim.width) {
                val c = pixels[y * anim.width + x]
                if (c != Pix.BLACK) {
                    drawCircle(Color(c), radius, Offset(x * cw + cw / 2f, y * ch + ch / 2f))
                }
            }
        }
    }
}

/** Les messages à envoyer sur la barre, chacun avec son animation. */
@Composable
fun EventsScreen(store: Store) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var open by remember { mutableStateOf<EventDef?>(null) }

    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(t("ev.help"), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            Spacer(Modifier.width(8.dp))
            OutlinedButton(onClick = { scope.launch { BarState.say(Engine.clearEvents(ctx)) } }) {
                Icon(Icons.Filled.ClearAll, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(t("ev.clear"), maxLines = 1)
            }
        }
        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 100.dp),
            contentPadding = PaddingValues(12.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            items(Events.all, key = { it.id }) { ev ->
                Card(Modifier.clickable { open = ev }) {
                    Column(
                        Modifier.fillMaxWidth().padding(10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        AnimPreview(ev.anim, Modifier.size(64.dp))
                        Spacer(Modifier.height(8.dp))
                        Text(
                            ev.label,
                            style = MaterialTheme.typography.labelLarge,
                            textAlign = TextAlign.Center,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }

    open?.let { ev -> EventDialog(ev, store, onDismiss = { open = null }) }
}

private val durations = intArrayOf(15, 60, 300, 1800, 0)

private fun durationLabel(seconds: Int): String = when {
    seconds == 0 -> t("ev.untilCleared")
    seconds < 60 -> t("ev.seconds", "n" to seconds)
    else -> t("ev.minutes", "n" to seconds / 60)
}

@Composable
private fun EventDialog(event: EventDef, store: Store, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf(store.memory("${event.id}.name")) }
    var day by remember { mutableStateOf(store.memory("${event.id}.day")) }
    // Le texte suit le prénom et le jour, jusqu'à ce qu'on l'écrive soi-même.
    var custom by remember {
        mutableStateOf(if (event.id == "custom") store.memory("custom.text").ifBlank { null } else null)
    }
    val text = custom ?: event.barText(name, day)
    var seconds by remember { mutableIntStateOf(event.seconds) }
    var sound by remember { mutableStateOf(event.jingle != null) }
    var sending by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = { if (!sending) onDismiss() },
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                AnimPreview(event.anim, Modifier.size(48.dp))
                Spacer(Modifier.width(12.dp))
                Text(event.label, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (Param.NAME in event.params) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text(t("ev.name")) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                if (Param.DAY in event.params) {
                    OutlinedTextField(
                        value = day,
                        onValueChange = { day = it },
                        label = { Text(t("ev.day")) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                OutlinedTextField(
                    value = text,
                    onValueChange = { custom = it },
                    label = { Text(t("ev.text")) },
                    supportingText = { Text(t("ev.textHint")) },
                    minLines = 2,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (custom != null && event.id != "custom") {
                    TextButton(onClick = { custom = null }) { Text(t("ev.reset")) }
                }
                Text(t("ev.duration"), style = MaterialTheme.typography.labelLarge)
                Row(
                    Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    for (d in durations) {
                        val label = durationLabel(d)
                        if (d == seconds) {
                            Button(onClick = { seconds = d }, contentPadding = PaddingValues(horizontal = 12.dp)) {
                                Text(label, maxLines = 1)
                            }
                        } else {
                            OutlinedButton(onClick = { seconds = d }, contentPadding = PaddingValues(horizontal = 12.dp)) {
                                Text(label, maxLines = 1)
                            }
                        }
                    }
                }
                if (event.jingle != null) {
                    SwitchRow(t("ev.sound"), sound) { sound = it }
                }
            }
        },
        confirmButton = {
            Button(
                enabled = !sending && text.isNotBlank(),
                onClick = {
                    sending = true
                    store.remember("${event.id}.name", name)
                    store.remember("${event.id}.day", day)
                    if (event.id == "custom") store.remember("custom.text", text)
                    scope.launch {
                        val message = Engine.sendEvent(ctx, event, text, seconds, sound)
                        sending = false
                        BarState.say(message)
                        onDismiss()
                    }
                },
            ) { Text(if (sending) t("radio.loading") else t("ev.send")) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !sending) { Text(t("common.cancel")) }
        },
    )
}
