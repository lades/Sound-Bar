package com.canett.soundbar.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material.icons.filled.Wallpaper
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.canett.soundbar.BuildConfig
import com.canett.soundbar.Engine
import com.canett.soundbar.I18n
import com.canett.soundbar.data.Store
import com.canett.soundbar.stage.Stage
import com.canett.soundbar.t
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(store: Store, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val s by store.settings.collectAsState()
    var host by remember { mutableStateOf(s.host) }
    var token by remember { mutableStateOf(s.token) }
    var result by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var languageDialog by remember { mutableStateOf(false) }
    var backdropSheet by remember { mutableStateOf(false) }
    val stage by Stage.state.collectAsState()

    fun launchTask(task: suspend () -> String) {
        scope.launch {
            busy = true
            result = null
            result = task()
            busy = false
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(t("common.settings")) },
                navigationIcon = {
                    IconButton(onClick = onClose) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = t("common.back"))
                    }
                },
            )
        },
    ) { padding ->
        Column(
            Modifier
                .padding(padding)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // La langue en premier : c'est par là qu'on commence quand on ne lit pas celle de l'écran.
            OutlinedButton(onClick = { languageDialog = true }, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Filled.Translate, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                val current = I18n.languages.firstOrNull { it.code == s.language }?.name ?: t("set.languageAuto")
                Text(t("set.language") + " : " + current)
            }

            Text("BusyBar", style = MaterialTheme.typography.titleMedium)
            OutlinedTextField(
                value = host,
                onValueChange = { v ->
                    host = v
                    store.updateSettings { it.copy(host = v.trim()) }
                },
                label = { Text(t("set.host")) },
                placeholder = { Text("192.168.1.50") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = token,
                onValueChange = { v ->
                    token = v
                    store.updateSettings { it.copy(token = v.trim()) }
                },
                label = { Text(t("set.password")) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Text(t("set.barHelp"), style = MaterialTheme.typography.bodySmall)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { launchTask { Engine.test(ctx) } }, enabled = !busy && host.isNotBlank()) {
                    Text(t("set.test"))
                }
                OutlinedButton(onClick = { launchTask { Engine.measure(ctx) } }, enabled = !busy && host.isNotBlank()) {
                    Text(t("set.measure"))
                }
            }
            OutlinedButton(onClick = { launchTask { Engine.testDisplay(ctx) } }, enabled = !busy && host.isNotBlank()) {
                Text(t("set.testDisplay"))
            }
            if (busy) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            result?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }

            HorizontalDivider()
            Text(t("set.sound"), style = MaterialTheme.typography.titleMedium)
            Text(t("set.soundHelp"), style = MaterialTheme.typography.bodySmall)
            LabeledSlider(
                t("set.chunk"),
                "${s.chunkSeconds} s",
                s.chunkSeconds.toFloat(),
                2f..15f,
                steps = 12,
            ) { v -> store.updateSettings { it.copy(chunkSeconds = v.roundToInt()) } }
            Text(t("set.chunkHelp"), style = MaterialTheme.typography.bodySmall)
            LabeledSlider(
                t("set.prebuffer"),
                String.format(I18n.locale, "%.1f s", s.prebufferMs / 1000f),
                s.prebufferMs.toFloat(),
                0f..4000f,
                steps = 7,
            ) { v -> store.updateSettings { it.copy(prebufferMs = (v / 500f).roundToInt() * 500) } }
            Text(t("set.prebufferHelp"), style = MaterialTheme.typography.bodySmall)
            LabeledSlider(
                t("set.lead"),
                "${s.leadMs} ms",
                s.leadMs.toFloat(),
                0f..400f,
                steps = 19,
            ) { v -> store.updateSettings { it.copy(leadMs = (v / 20f).roundToInt() * 20) } }
            Text(t("set.leadHelp"), style = MaterialTheme.typography.bodySmall)
            SwitchRow(t("set.titles"), s.showTitles) { v ->
                store.updateSettings { it.copy(showTitles = v) }
            }
            Text(t("set.titlesHelp"), style = MaterialTheme.typography.bodySmall)
            SwitchRow(t("set.phone"), s.listenOnPhone) { v ->
                store.updateSettings { it.copy(listenOnPhone = v) }
            }
            Text(t("set.phoneHelp"), style = MaterialTheme.typography.bodySmall)

            HorizontalDivider()
            Text(t("bg.title"), style = MaterialTheme.typography.titleMedium)
            OutlinedButton(onClick = { backdropSheet = true }, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Filled.Wallpaper, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(t("set.chooseBackdrop") + " : " + backdropName(stage.backdrop))
            }
            SwitchRow(t("set.controls"), s.barControls) { v ->
                store.updateSettings { it.copy(barControls = v) }
            }
            Text(t("set.controlsHelp"), style = MaterialTheme.typography.bodySmall)

            HorizontalDivider()
            Text(t("set.about"), style = MaterialTheme.typography.titleMedium)
            Text(t("set.aboutText", "v" to BuildConfig.VERSION_NAME), style = MaterialTheme.typography.bodySmall)
            Text(t("set.credits"), style = MaterialTheme.typography.bodySmall)
            Spacer(Modifier.height(24.dp))
        }
    }

    if (backdropSheet) BackdropSheet(store) { backdropSheet = false }

    if (languageDialog) {
        LanguageDialog(
            current = s.language,
            onPick = { code ->
                store.updateSettings { it.copy(language = code) }
                I18n.apply(code)
                languageDialog = false
            },
            onDismiss = { languageDialog = false },
        )
    }
}

@Composable
private fun LanguageDialog(current: String, onPick: (String) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = { TextButton(onClick = onDismiss) { Text(t("common.close")) } },
        title = { Text(t("set.language")) },
        text = {
            LazyColumn(Modifier.heightIn(max = 460.dp)) {
                item {
                    val auto = I18n.languages.firstOrNull { it.code == I18n.systemLanguage() }?.name ?: "English"
                    LanguageLine(t("set.languageAuto") + " (" + auto + ")", current.isBlank()) { onPick("") }
                }
                items(I18n.languages, key = { it.code }) { lang ->
                    LanguageLine(lang.name, lang.code == current) { onPick(lang.code) }
                }
            }
        },
    )
}

@Composable
private fun LanguageLine(name: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 12.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = onClick)
        Spacer(Modifier.width(8.dp))
        Text(
            name,
            fontWeight = if (selected) FontWeight.Bold else null,
            color = if (selected) MaterialTheme.colorScheme.primary else LocalContentColor.current,
        )
    }
}
