package com.canett.soundbar.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.canett.soundbar.backdrops.Backdrop
import com.canett.soundbar.backdrops.Backdrops
import com.canett.soundbar.backdrops.Tune
import com.canett.soundbar.data.Store
import com.canett.soundbar.events.Anim
import com.canett.soundbar.stage.Stage
import com.canett.soundbar.t
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Nom d'un fond dans l'interface. */
fun backdropName(id: String): String = when (id) {
    "fire" -> t("bg.fire")
    "lava" -> t("bg.lava")
    "eq" -> t("bg.eq")
    "waves" -> t("bg.waves")
    "aurora" -> t("bg.aurora")
    "plasma" -> t("bg.plasma")
    "vinyl" -> t("bg.vinyl")
    "stars" -> t("bg.stars")
    else -> t("bg.none")
}

private fun tuneName(tune: Tune): String = when (tune) {
    Tune.LEVEL -> t("bg.tune.level")
    Tune.COLOR -> t("bg.tune.color")
    Tune.SPEED -> t("bg.tune.speed")
}

private fun knobName(k: Stage.Knob): String = when (k) {
    Stage.Knob.VOLUME -> t("knob.volume")
    Stage.Knob.TUNE -> t("knob.tune")
    Stage.Knob.SCENE -> t("knob.scene")
}

/** Le panneau des fonds, glissé depuis le bas de l'écran. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BackdropSheet(store: Store, onDismiss: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        BackdropPanel(store)
    }
}

@Composable
fun BackdropPanel(store: Store) {
    val ctx = LocalContext.current
    val stage by Stage.state.collectAsState()
    val settings by store.settings.collectAsState()
    Column(
        Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(t("bg.title"), style = MaterialTheme.typography.titleMedium)
        Text(t("bg.help"), style = MaterialTheme.typography.bodySmall)
        if (!stage.supported) {
            Text(t("bg.unsupported"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
        }
        if (stage.hidden) {
            Text(t("bg.hidden"), style = MaterialTheme.typography.bodySmall)
            Button(onClick = { Stage.show() }) { Text(t("bg.showAgain")) }
        }
        if (stage.busy) {
            Text(t("bg.sending"), style = MaterialTheme.typography.bodySmall)
            LinearProgressIndicator(Modifier.fillMaxWidth())
        }

        val choices: List<Backdrop?> = listOf(null) + Backdrops.all
        choices.chunked(2).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                row.forEach { b ->
                    val id = b?.id ?: Backdrops.NONE
                    BackdropCard(
                        backdrop = b,
                        variant = if (b != null && b.id == stage.backdrop) stage.variant else b?.defaultVariant ?: 0,
                        selected = id == stage.backdrop,
                        modifier = Modifier.weight(1f),
                    ) { Stage.select(ctx, id) }
                }
                if (row.size == 1) Spacer(Modifier.weight(1f))
            }
        }

        val current = Backdrops.byId(stage.backdrop)
        if (current != null) {
            Text(tuneName(current.tune), style = MaterialTheme.typography.titleSmall)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                for (v in 0 until current.variants) {
                    FilterChip(
                        selected = v == stage.variant,
                        onClick = { Stage.setVariant(ctx, v) },
                        label = { Text("${v + 1}") },
                    )
                }
            }
        }
        if (settings.showTitles) Text(t("bg.titlesNote"), style = MaterialTheme.typography.bodySmall)

        HorizontalDivider()
        Text(t("knob.title"), style = MaterialTheme.typography.titleSmall)
        val link = when {
            !settings.barControls -> t("knob.off")
            !stage.active -> t("knob.idle")
            stage.link == Stage.Link.ON -> t("knob.on")
            stage.link == Stage.Link.LOST -> t("knob.lost", "e" to (stage.problem ?: "?"))
            else -> t("knob.connecting")
        }
        Text(link, style = MaterialTheme.typography.bodySmall)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            for (k in Stage.Knob.values()) {
                FilterChip(
                    selected = k == stage.knob,
                    onClick = { Stage.setKnob(k) },
                    label = { Text(knobName(k), maxLines = 1) },
                )
            }
        }
        if (stage.active) {
            Text(t("knob.fromApp"), style = MaterialTheme.typography.labelMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedButton(onClick = { Stage.wheel(-1) }) { Text("−") }
                Button(onClick = { Stage.ok() }) { Text("OK") }
                OutlinedButton(onClick = { Stage.wheel(1) }) { Text("+") }
            }
        }
        Text(t("knob.help"), style = MaterialTheme.typography.bodySmall)

        HorizontalDivider()
        Text(t("set.credits"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun BackdropCard(
    backdrop: Backdrop?,
    variant: Int,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val border = if (selected) BorderStroke(2.dp, MaterialTheme.colorScheme.primary) else null
    OutlinedCard(
        modifier = modifier.clickable(onClick = onClick),
        border = border ?: CardDefaults.outlinedCardBorder(),
    ) {
        Column(Modifier.padding(6.dp)) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .aspectRatio(72f / 16f)
                    .clip(RoundedCornerShape(6.dp))
                    .background(Color.Black),
                contentAlignment = Alignment.Center,
            ) {
                if (backdrop != null) {
                    val anim by produceState<Anim?>(null, backdrop.id, variant) {
                        value = withContext(Dispatchers.Default) { backdrop.anim(variant) }
                    }
                    val a = anim
                    if (a != null) AnimPreview(a, Modifier.fillMaxSize()) else CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                } else {
                    Text("—", color = Color.Gray)
                }
            }
            Text(
                backdropName(backdrop?.id ?: Backdrops.NONE),
                style = MaterialTheme.typography.labelMedium,
                fontWeight = if (selected) FontWeight.Bold else null,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
            )
        }
    }
}
