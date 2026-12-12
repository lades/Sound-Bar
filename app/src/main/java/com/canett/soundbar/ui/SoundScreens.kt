package com.canett.soundbar.ui

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.pm.PackageManager
import android.media.projection.MediaProjectionConfig
import android.media.projection.MediaProjectionManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.canett.soundbar.BarState
import com.canett.soundbar.Engine
import com.canett.soundbar.Tracks
import com.canett.soundbar.bar.Pcm
import com.canett.soundbar.data.Store
import com.canett.soundbar.service.PttRecorder
import com.canett.soundbar.t
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

private fun hasMic(ctx: Context): Boolean =
    ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

/** Demande le micro si besoin, puis lance l'action. */
@Composable
private fun rememberMicGate(): (() -> Unit) -> Unit {
    val ctx = LocalContext.current
    var pending by remember { mutableStateOf<(() -> Unit)?>(null) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        val action = pending
        pending = null
        if (granted) action?.invoke() else BarState.say(t("mic.denied"))
    }
    return { action ->
        if (hasMic(ctx)) {
            action()
        } else {
            pending = action
            launcher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }
}

/** Annonce enregistrée (touché pour parler) et micro en direct. */
@Composable
fun MicScreen(store: Store) {
    val ctx = LocalContext.current
    val settings by store.settings.collectAsState()
    val now by BarState.now.collectAsState()
    val withMic = rememberMicGate()
    val recorder = remember { PttRecorder() }
    var recording by remember { mutableStateOf(false) }
    var seconds by remember { mutableIntStateOf(0) }
    var level by remember { mutableFloatStateOf(0f) }
    val liveMic = now.mode == BarState.Mode.MIC

    fun send() {
        recording = false
        val pcm = recorder.stop()
        if (pcm.size < Pcm.RATE / 2) {
            BarState.say(t("mic.tooShort"))
        } else {
            Engine.sendMessage(ctx, pcm)
        }
    }

    LaunchedEffect(recording) {
        while (recording) {
            seconds = recorder.samples / Pcm.RATE
            level = recorder.level
            if (!recorder.isRunning) {
                send() // limite d'une minute atteinte
                break
            }
            delay(100)
        }
    }

    DisposableEffect(Unit) {
        onDispose { if (recorder.isRunning) recorder.cancel() }
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(t("mic.announce"), style = MaterialTheme.typography.titleMedium, modifier = Modifier.fillMaxWidth())
        Text(
            t("mic.announceHelp"),
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(20.dp))
        val enabled = !liveMic
        val circle = when {
            !enabled -> MaterialTheme.colorScheme.surfaceVariant
            recording -> MaterialTheme.colorScheme.error
            else -> MaterialTheme.colorScheme.primary
        }
        val onCircle = if (recording) MaterialTheme.colorScheme.onError else MaterialTheme.colorScheme.onPrimary
        Box(
            Modifier
                .size(176.dp)
                .clip(CircleShape)
                .background(circle)
                .clickable(enabled = enabled) {
                    if (recording) {
                        send()
                    } else {
                        withMic {
                            if (recorder.start()) {
                                recording = true
                            } else {
                                BarState.say(t("src.micUnavailable"))
                            }
                        }
                    }
                },
            contentAlignment = Alignment.Center,
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(
                    if (recording) Icons.AutoMirrored.Filled.Send else Icons.Filled.Mic,
                    contentDescription = null,
                    tint = onCircle,
                    modifier = Modifier.size(56.dp),
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    if (recording) t("mic.broadcast", "n" to seconds) else t("mic.talk"),
                    color = onCircle,
                    style = MaterialTheme.typography.titleMedium,
                )
            }
        }
        if (recording) {
            Spacer(Modifier.height(12.dp))
            LinearProgressIndicator(progress = { level.coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth(0.6f))
            TextButton(onClick = {
                recorder.cancel()
                recording = false
            }) { Text(t("common.cancel")) }
        }
        if (liveMic) {
            Text(
                t("mic.inUse"),
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(top = 8.dp),
            )
        }
        Spacer(Modifier.height(12.dp))
        SwitchRow(t("mic.chime"), settings.chime) { v -> store.updateSettings { it.copy(chime = v) } }
        OutlinedButton(onClick = { Engine.replayMessage(ctx) }, modifier = Modifier.fillMaxWidth()) {
            Icon(Icons.Filled.Replay, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text(t("mic.replay"))
        }

        HorizontalDivider(Modifier.padding(vertical = 20.dp))

        Text(t("mic.live"), style = MaterialTheme.typography.titleMedium, modifier = Modifier.fillMaxWidth())
        Text(
            t("mic.liveHelp"),
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(12.dp))
        Button(
            onClick = { if (liveMic) Engine.stop(ctx) else withMic { Engine.startMic(ctx) } },
            enabled = !recording,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Icon(if (liveMic) Icons.Filled.Stop else Icons.Filled.Mic, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text(if (liveMic) t("mic.liveStop") else t("mic.liveStart"))
        }
        Spacer(Modifier.height(8.dp))
        LabeledSlider(
            t("mic.gain"),
            "×${settings.micGain.roundToInt()}",
            settings.micGain,
            1f..8f,
            steps = 6,
        ) { v -> store.updateSettings { it.copy(micGain = v.roundToInt().toFloat()) } }
        Text(
            t("mic.gainHelp"),
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

/** Fichiers du téléphone, ou tout le son du téléphone par la capture d'Android. */
@Composable
fun MusicScreen(store: Store) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val now by BarState.now.collectAsState()
    val withMic = rememberMicGate()
    var tracks by remember { mutableStateOf(Engine.pendingFiles) }
    var shuffle by rememberSaveable { mutableStateOf(false) }
    var repeat by rememberSaveable { mutableStateOf(false) }
    var scanning by remember { mutableStateOf(false) }
    val capturing = now.mode == BarState.Mode.CAPTURE

    val pickFiles = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) {
            scope.launch {
                tracks = Tracks.fromUris(ctx, uris)
                Engine.pendingFiles = tracks
            }
        }
    }
    val pickFolder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            scope.launch {
                scanning = true
                tracks = Tracks.fromTree(ctx, uri)
                Engine.pendingFiles = tracks
                scanning = false
                if (tracks.isEmpty()) BarState.say(t("music.emptyFolder"))
            }
        }
    }
    val projection = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val data = result.data
        if (result.resultCode == Activity.RESULT_OK && data != null) {
            Engine.startCapture(ctx, result.resultCode, data)
        } else {
            BarState.say(t("music.captureCancelled"))
        }
    }

    Column(Modifier.fillMaxSize().padding(16.dp)) {
        Text(t("music.title"), style = MaterialTheme.typography.titleMedium)
        Text(
            t("music.help"),
            style = MaterialTheme.typography.bodyMedium,
        )
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { pickFiles.launch(arrayOf("audio/*")) }, modifier = Modifier.weight(1f)) {
                Icon(Icons.Filled.MusicNote, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(t("music.tracks"))
            }
            OutlinedButton(onClick = { pickFolder.launch(null) }, modifier = Modifier.weight(1f)) {
                Icon(Icons.Filled.Folder, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(t("music.folder"))
            }
        }
        if (scanning) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp))
            Text(t("music.scanning"), style = MaterialTheme.typography.bodySmall)
        }
        if (tracks.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    t("music.count", "n" to tracks.size),
                    style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier.weight(1f),
                )
                Text(t("music.shuffle"), style = MaterialTheme.typography.labelMedium)
                Switch(checked = shuffle, onCheckedChange = { shuffle = it }, modifier = Modifier.padding(horizontal = 6.dp))
                Text(t("music.repeat"), style = MaterialTheme.typography.labelMedium)
                Switch(checked = repeat, onCheckedChange = { repeat = it }, modifier = Modifier.padding(start = 6.dp))
            }
            Button(
                onClick = { Engine.playFiles(ctx, tracks, shuffle, repeat) },
                modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
            ) {
                Icon(Icons.Filled.PlayArrow, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text(t("music.play"))
            }
            LazyColumn(Modifier.weight(1f)) {
                itemsIndexed(tracks) { i, track ->
                    Text(
                        "${i + 1}. ${track.name}",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(vertical = 4.dp),
                    )
                }
            }
        } else {
            Spacer(Modifier.weight(1f))
        }

        HorizontalDivider(Modifier.padding(vertical = 12.dp))

        Text(t("music.capture"), style = MaterialTheme.typography.titleMedium)
        if (Build.VERSION.SDK_INT >= 29) {
            Text(
                t("music.captureHelp"),
                style = MaterialTheme.typography.bodyMedium,
            )
            Spacer(Modifier.height(8.dp))
            Button(
                onClick = {
                    if (capturing) {
                        Engine.stop(ctx)
                    } else {
                        withMic {
                            val mpm = ctx.getSystemService(MediaProjectionManager::class.java)
                            val intent = if (Build.VERSION.SDK_INT >= 34) {
                                mpm.createScreenCaptureIntent(MediaProjectionConfig.createConfigForDefaultDisplay())
                            } else {
                                mpm.createScreenCaptureIntent()
                            }
                            projection.launch(intent)
                        }
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(if (capturing) Icons.Filled.Stop else Icons.Filled.PhoneAndroid, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text(if (capturing) t("music.captureStop") else t("music.captureStart"))
            }
        } else {
            Text(t("music.needAndroid10"), style = MaterialTheme.typography.bodyMedium)
        }
    }
}
