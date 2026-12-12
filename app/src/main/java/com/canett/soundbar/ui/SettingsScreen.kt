package com.canett.soundbar.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.canett.soundbar.BuildConfig
import com.canett.soundbar.Engine
import com.canett.soundbar.data.Store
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
                title = { Text("Réglages") },
                navigationIcon = {
                    IconButton(onClick = onClose) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Retour")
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
            Text("BusyBar", style = MaterialTheme.typography.titleMedium)
            OutlinedTextField(
                value = host,
                onValueChange = { v ->
                    host = v
                    store.updateSettings { it.copy(host = v.trim()) }
                },
                label = { Text("Adresse IP de la BusyBar") },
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
                label = { Text("Mot de passe de l'API en Wi-Fi") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Text(
                "Sur la BusyBar : Wi-Fi configuré, adresse IP fixe si possible (bail réservé sur la box), " +
                    "et accès à l'API HTTP en Wi-Fi activé. Son interface web, http://adresse-de-la-barre, permet tout cela.",
                style = MaterialTheme.typography.bodySmall,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { launchTask { Engine.test(ctx) } }, enabled = !busy && host.isNotBlank()) {
                    Text("Tester")
                }
                OutlinedButton(onClick = { launchTask { Engine.measure(ctx) } }, enabled = !busy && host.isNotBlank()) {
                    Text("Mesurer le débit")
                }
            }
            OutlinedButton(onClick = { launchTask { Engine.testDisplay(ctx) } }, enabled = !busy && host.isNotBlank()) {
                Text("Tester l'affichage")
            }
            if (busy) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            result?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }

            HorizontalDivider()
            Text("Son", style = MaterialTheme.typography.titleMedium)
            Text(
                "La barre ne lit que des fichiers : le son part en tranches, chacune envoyée pendant que la précédente joue. " +
                    "Ces réglages valent pour la prochaine lecture.",
                style = MaterialTheme.typography.bodySmall,
            )
            LabeledSlider(
                "Longueur des tranches",
                "${s.chunkSeconds} s",
                s.chunkSeconds.toFloat(),
                2f..15f,
                steps = 12,
            ) { v -> store.updateSettings { it.copy(chunkSeconds = v.roundToInt()) } }
            Text("Plus long : moins de risques de blanc, mais plus de décalage.", style = MaterialTheme.typography.bodySmall)
            LabeledSlider(
                "Marge au démarrage",
                "%.1f s".format(s.prebufferMs / 1000f),
                s.prebufferMs.toFloat(),
                0f..4000f,
                steps = 7,
            ) { v -> store.updateSettings { it.copy(prebufferMs = (v / 500f).roundToInt() * 500) } }
            Text("Réserve contre les hoquets du Wi-Fi.", style = MaterialTheme.typography.bodySmall)
            LabeledSlider(
                "Anticipation entre deux tranches",
                "${s.leadMs} ms",
                s.leadMs.toFloat(),
                0f..400f,
                steps = 19,
            ) { v -> store.updateSettings { it.copy(leadMs = (v / 20f).roundToInt() * 20) } }
            Text(
                "Un petit blanc entre deux tranches : augmentez. La fin de chaque tranche est mangée : baissez.",
                style = MaterialTheme.typography.bodySmall,
            )
            SwitchRow("Afficher la radio et le titre sur la barre", s.showTitles) { v ->
                store.updateSettings { it.copy(showTitles = v) }
            }
            Text(
                "Le nom de la radio, puis « radio - titre » quand la radio envoie ses titres (toutes ne le font pas). " +
                    "Coupé par défaut : en Wi-Fi, le firmware 1.2.4 peut bloquer toute l'API au deuxième affichage " +
                    "(il faut alors débrancher la barre). « Tester l'affichage » dit ce que répond la barre.",
                style = MaterialTheme.typography.bodySmall,
            )
            SwitchRow("Écouter aussi sur le téléphone", s.listenOnPhone) { v ->
                store.updateSettings { it.copy(listenOnPhone = v) }
            }
            Text(
                "Le téléphone joue alors en avance sur la barre, d'à peu près une tranche.",
                style = MaterialTheme.typography.bodySmall,
            )

            HorizontalDivider()
            Text("À propos", style = MaterialTheme.typography.titleMedium)
            Text(
                "Sound Bar ${BuildConfig.VERSION_NAME}. Annuaire des radios : Radio Browser (radio-browser.info), " +
                    "libre et collaboratif. Rien n'est collecté : l'appli ne parle qu'à l'annuaire, aux radios et à votre BusyBar.",
                style = MaterialTheme.typography.bodySmall,
            )
            Spacer(Modifier.height(24.dp))
        }
    }
}
