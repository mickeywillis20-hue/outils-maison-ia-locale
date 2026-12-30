package fr.outilsmaison.ialocale

import android.Manifest
import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.BrightnessAuto
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.HelpOutline
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.delay
import java.util.Locale

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val vm: AppViewModel = viewModel()
            val ui by vm.ui.collectAsStateWithLifecycle()
            val dark = when (ui.themeMode) {
                1 -> false
                2 -> true
                else -> isSystemInDarkTheme()
            }
            AppTheme(dark = dark) {
                AppRoot(vm, ui)
            }
        }
    }
}

private enum class Screen { CHAT, MODELS, HISTORY, HELP, REMOTE }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AppRoot(vm: AppViewModel, ui: UiState) {
    var screen by rememberSaveable { mutableStateOf(Screen.CHAT) }
    var confirmNew by remember { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.importModel(uri)
    }

    val currentModelName = ui.models.firstOrNull { it.path == ui.currentModel }?.name
    val title = when (screen) {
        Screen.CHAT -> "IA locale"
        Screen.MODELS -> "Modèles"
        Screen.HISTORY -> "Historique"
        Screen.HELP -> "Aide"
        Screen.REMOTE -> "Accès à distance"
    }
    val subtitle = when {
        screen != Screen.CHAT -> ""
        currentModelName != null -> currentModelName
        else -> "Aucun modèle importé"
    }

    Scaffold(
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                title = {
                    Column {
                        Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                        if (subtitle.isNotEmpty()) {
                            Text(
                                subtitle,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                },
                navigationIcon = {
                    if (screen != Screen.CHAT) {
                        IconButton(onClick = { screen = Screen.CHAT }) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Retour")
                        }
                    }
                },
                actions = {
                    if (screen == Screen.CHAT) {
                        IconButton(onClick = {
                            if (ui.messages.isEmpty()) vm.newConversation() else confirmNew = true
                        }) {
                            Icon(Icons.Default.Add, contentDescription = "Nouvelle discussion")
                        }
                        IconButton(onClick = { screen = Screen.HISTORY }) {
                            Icon(Icons.Default.History, contentDescription = "Historique")
                        }
                        IconButton(onClick = { screen = Screen.HELP }) {
                            Icon(Icons.Default.HelpOutline, contentDescription = "Aide")
                        }
                        IconButton(onClick = { screen = Screen.REMOTE }) {
                            Icon(Icons.Default.PhoneAndroid, contentDescription = "Accès à distance")
                        }
                    }
                }
            )
        }
    ) { padding ->
        Box(Modifier.padding(padding).fillMaxSize()) {
            when (screen) {
                Screen.CHAT -> ChatScreen(
                    vm = vm,
                    ui = ui,
                    onOpenModels = { screen = Screen.MODELS },
                    onOpenHelp = { screen = Screen.HELP }
                )
                Screen.MODELS -> ModelsScreen(
                    vm = vm,
                    ui = ui,
                    onImport = { picker.launch(arrayOf("*/*")) }
                )
                Screen.HISTORY -> HistoryScreen(
                    ui = ui,
                    onOpen = { id ->
                        vm.selectConversation(id)
                        screen = Screen.CHAT
                    }
                )
                Screen.HELP -> HelpScreen(vm = vm, ui = ui)
                Screen.REMOTE -> RemoteAccessScreen()
            }
        }
    }

    if (confirmNew) {
        AlertDialog(
            onDismissRequest = { confirmNew = false },
            title = { Text("Nouvelle discussion ?") },
            text = {
                Text(
                    "La discussion en cours sera rangée dans l'historique. Rien n'est effacé : " +
                        "tu pourras la retrouver avec le bouton Historique."
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmNew = false
                    vm.newConversation()
                }) { Text("Commencer") }
            },
            dismissButton = {
                TextButton(onClick = { confirmNew = false }) { Text("Annuler") }
            }
        )
    }
}

@Composable
private fun ChatScreen(vm: AppViewModel, ui: UiState, onOpenModels: () -> Unit, onOpenHelp: () -> Unit) {
    var input by rememberSaveable { mutableStateOf("") }
    val listState = rememberLazyListState()
    val lastMsg = ui.messages.lastOrNull()
    val lastLen = lastMsg?.content?.length ?: 0
    LaunchedEffect(ui.messages.size, lastLen) {
        if (ui.messages.isNotEmpty()) {
            listState.scrollToItem(ui.messages.size - 1)
        }
    }

    Column(Modifier.fillMaxSize().imePadding()) {
        ModelBar(ui = ui, onOpenModels = onOpenModels)

        Box(Modifier.weight(1f).fillMaxWidth()) {
            if (ui.messages.isEmpty()) {
                WelcomeCard(
                    ui = ui,
                    onOpenModels = onOpenModels,
                    onOpenHelp = onOpenHelp,
                    onSuggestion = { text ->
                        if (ui.currentModel != null) {
                            vm.send(text)
                        } else {
                            onOpenModels()
                        }
                    }
                )
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    itemsIndexed(ui.messages) { _, msg -> MessageBubble(msg) }
                }
            }
        }

        ui.error?.let { ErrorBanner(it, onDismiss = vm::clearError) }
        StatsRow(ui)
        SettingsCard(ui = ui, vm = vm)

        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.Bottom
        ) {
            OutlinedTextField(
                value = input,
                onValueChange = { if (it.length <= 4000) input = it },
                modifier = Modifier.weight(1f),
                placeholder = { Text("Écris ton message…") },
                maxLines = 5,
                shape = RoundedCornerShape(24.dp),
                enabled = !ui.generating
            )
            Spacer(Modifier.width(8.dp))
            if (ui.generating) {
                FilledIconButton(
                    onClick = vm::stop,
                    modifier = Modifier.size(52.dp),
                    colors = IconButtonDefaults.filledIconButtonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    )
                ) {
                    Icon(Icons.Default.Stop, contentDescription = "Arrêter la génération")
                }
            } else {
                FilledIconButton(
                    onClick = {
                        val t = input
                        input = ""
                        vm.send(t)
                    },
                    enabled = input.isNotBlank() && !ui.importing,
                    modifier = Modifier.size(52.dp)
                ) {
                    Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Envoyer")
                }
            }
        }
    }
}

@Composable
private fun ModelBar(ui: UiState, onOpenModels: () -> Unit) {
    Surface(color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                Icons.Default.Memory,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(18.dp)
            )
            Spacer(Modifier.width(6.dp))
            val label = ui.models.firstOrNull { it.path == ui.currentModel }
                ?.let { "${it.name} · ${formatBytes(it.sizeBytes)}" }
                ?: "Aucun modèle"
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Spacer(Modifier.width(6.dp))
            MemoryBadge()
            TextButton(onClick = onOpenModels, contentPadding = PaddingValues(horizontal = 8.dp)) {
                Text("Modèles")
            }
        }
    }
}

@Composable
private fun MemoryBadge() {
    val context = LocalContext.current
    var free by remember { mutableStateOf<Long?>(null) }
    var total by remember { mutableStateOf<Long?>(null) }
    LaunchedEffect(Unit) {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        while (true) {
            val info = ActivityManager.MemoryInfo()
            am.getMemoryInfo(info)
            free = info.availMem
            total = info.totalMem
            delay(2000)
        }
    }
    val f = free
    val t = total
    if (f != null && t != null && t > 0) {
        val usedRatio = (t - f).toFloat() / t.toFloat()
        val color = when {
            usedRatio > 0.85f -> MaterialTheme.colorScheme.error
            usedRatio > 0.7f -> Color(0xFFE08A00)
            else -> Color(0xFF2E9E6B)
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(8.dp).clip(CircleShape).background(color))
            Spacer(Modifier.width(4.dp))
            Text(
                text = "RAM ${formatBytes(f)} libres",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun WelcomeCard(ui: UiState, onOpenModels: () -> Unit, onOpenHelp: () -> Unit, onSuggestion: (String) -> Unit) {
    val hasModel = ui.currentModel != null
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Card(
            shape = RoundedCornerShape(22.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
        ) {
            Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimaryContainer)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        "Bienvenue dans IA locale",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
                Text(
                    "Discute avec une intelligence artificielle directement sur ton téléphone. " +
                        "Pas de compte, pas d'internet : tout reste chez toi.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onPrimaryContainer
                )
            }
        }

        if (!hasModel) {
            Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Première étape : un modèle", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Télécharge un fichier .gguf (par exemple Qwen2.5 3B, environ 1,9 Go), " +
                            "puis importe-le dans l'application. Le guide est dans l'aide.",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Button(onClick = onOpenModels, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Default.Download, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Choisir ou importer un modèle")
                    }
                    OutlinedButton(onClick = onOpenHelp, modifier = Modifier.fillMaxWidth()) {
                        Text("Voir l'aide et les modèles conseillés")
                    }
                }
            }
        } else {
            Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Default.CheckCircle,
                            contentDescription = null,
                            tint = Color(0xFF2E9E6B),
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("Modèle prêt", style = MaterialTheme.typography.titleMedium)
                    }
                    Text(
                        "Écris ta question en bas de l'écran. Pour commencer, tu peux essayer :",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    val ideas = listOf(
                        "Raconte-moi une histoire courte pour mes enfants.",
                        "Explique-moi les fractions simplement.",
                        "Donne-moi trois idées de repas faciles pour ce soir."
                    )
                    for (idea in ideas) {
                        OutlinedButton(
                            onClick = { onSuggestion(idea) },
                            modifier = Modifier.fillMaxWidth(),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                        ) {
                            Text(idea, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }

        Text(
            "Astuce : le premier chargement d'un modèle peut prendre quelques secondes. " +
                "La réponse s'affiche petit à petit ; tu peux l'arrêter avec le bouton rouge.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun MessageBubble(msg: ChatMessage) {
    val isUser = msg.role == "user"
    val bubbleColor = if (isUser) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant
    val textColor = if (isUser) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant
    val shape = if (isUser) {
        RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp, bottomStart = 18.dp, bottomEnd = 4.dp)
    } else {
        RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp, bottomStart = 4.dp, bottomEnd = 18.dp)
    }
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start
    ) {
        Surface(color = bubbleColor, contentColor = textColor, shape = shape, modifier = Modifier.widthIn(max = 320.dp)) {
            SelectionContainer {
                Text(
                    text = if (msg.content.isEmpty() && !isUser) "…" else msg.content,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    style = MaterialTheme.typography.bodyLarge
                )
            }
        }
    }
}

@Composable
private fun ErrorBanner(message: String, onDismiss: () -> Unit) {
    Surface(color = MaterialTheme.colorScheme.errorContainer, contentColor = MaterialTheme.colorScheme.onErrorContainer) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Default.ErrorOutline, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(message, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
            IconButton(onClick = onDismiss) {
                Icon(Icons.Default.Close, contentDescription = "Fermer")
            }
        }
    }
}

@Composable
private fun StatsRow(ui: UiState) {
    if (!ui.generating && ui.lastTokens == 0 && ui.status.isEmpty()) return
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (ui.generating) {
            CircularProgressIndicator(modifier = Modifier.size(12.dp), strokeWidth = 2.dp)
        }
        val tps = String.format(Locale.FRENCH, "%.1f", ui.tokensPerSec)
        val text = when {
            ui.generating && ui.loading -> ui.status
            ui.generating -> "$tps jetons/s · ${ui.lastTokens} jetons"
            else -> "$tps jetons/s · ${ui.lastTokens} jetons (dernière réponse)"
        }
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun SettingsCard(ui: UiState, vm: AppViewModel) {
    var showMore by remember { mutableStateOf(false) }
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp)
    ) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Longueur", style = MaterialTheme.typography.labelLarge, modifier = Modifier.width(74.dp))
                Slider(
                    value = ui.maxTokens.toFloat(),
                    onValueChange = { vm.setMaxTokens(it.toInt()) },
                    valueRange = 64f..2048f,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    "${ui.maxTokens} jetons",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.width(84.dp)
                )
                IconButton(onClick = { showMore = !showMore }, modifier = Modifier.size(36.dp)) {
                    Icon(
                        Icons.Default.Tune,
                        contentDescription = if (showMore) "Masquer les réglages" else "Plus de réglages",
                        modifier = Modifier.size(18.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            if (showMore) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Imagination", style = MaterialTheme.typography.labelLarge, modifier = Modifier.width(74.dp))
                    Slider(
                        value = ui.temperature,
                        onValueChange = { vm.setTemperature(it) },
                        valueRange = 0f..1.2f,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        String.format(Locale.FRENCH, "%.1f", ui.temperature),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.width(84.dp)
                    )
                }
                Text(
                    "Plus la valeur est haute, plus les réponses sont variées. 0 = réponses très sages.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 6.dp)
                )
            }
        }
    }
}

private fun openUrl(ctx: Context, url: String) {
    try {
        ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
    } catch (_: Throwable) {
        Toast.makeText(ctx, "Aucun navigateur trouvé. Copie le lien depuis l'aide.", Toast.LENGTH_LONG).show()
    }
}

@Composable
private fun ModelsScreen(vm: AppViewModel, ui: UiState, onImport: () -> Unit) {
    var pendingDelete by remember { mutableStateOf<ModelFile?>(null) }
    val ctx = LocalContext.current

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Modèles sur le téléphone", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Un modèle est un fichier .gguf. L'import en fait une copie dans l'application : " +
                            "le fichier d'origine n'est pas effacé. Rien n'est supprimé sans ta permission.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Button(onClick = onImport, enabled = !ui.importing, modifier = Modifier.fillMaxWidth()) {
                        if (ui.importing) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary
                            )
                            Spacer(Modifier.width(8.dp))
                            Text("Import en cours…")
                        } else {
                            Icon(Icons.Default.FolderOpen, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text("Importer un fichier .gguf")
                        }
                    }
                }
            }
        }

        if (ui.models.isEmpty()) {
            item {
                Text(
                    "Aucun modèle pour l'instant. Importe un fichier .gguf ou télécharge un modèle conseillé ci-dessous.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        items(ui.models, key = { it.path }) { m ->
            val selected = m.path == ui.currentModel
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(
                    containerColor = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
                )
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp)) {
                    RadioButton(selected = selected, onClick = { vm.selectModel(m.path) }, enabled = !ui.generating)
                    Column(Modifier.weight(1f)) {
                        Text(m.name, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(formatBytes(m.sizeBytes), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    IconButton(onClick = { pendingDelete = m }, enabled = !ui.generating) {
                        Icon(Icons.Default.Delete, contentDescription = "Supprimer", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }

        item {
            Spacer(Modifier.height(4.dp))
            Text("Modèles conseillés", style = MaterialTheme.typography.titleMedium)
            Text(
                "Le bouton ouvre le navigateur pour télécharger le fichier. Reviens ensuite ici pour l'importer.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        items(RECOMMENDED_MODELS, key = { it.url }) { r ->
            RecommendedCard(r, onOpen = { openUrl(ctx, r.url) })
        }

        item {
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer)
            ) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Quel modèle choisir avec 12 Go ?", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onTertiaryContainer)
                    Text(
                        "• 1 à 4B en Q4 : confortable (environ 1 à 3 Go de RAM).\n" +
                            "• 7 à 8B en Q4 : passe, mais serré (environ 5 à 6 Go de RAM).\n" +
                            "Android garde une partie des 12 Go pour lui. Détails dans l'aide.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onTertiaryContainer
                    )
                }
            }
        }
    }

    pendingDelete?.let { m ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text("Supprimer ce modèle ?") },
            text = {
                Text(
                    "Le fichier « ${m.name} » sera effacé de l'application. Tu devras le télécharger et " +
                        "l'importer de nouveau pour l'utiliser. Ton historique de discussion n'est pas touché."
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    pendingDelete = null
                    vm.deleteModel(m)
                }) { Text("Supprimer", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) { Text("Garder") }
            }
        )
    }
}

@Composable
private fun RecommendedCard(r: RecommendedModel, onOpen: () -> Unit) {
    val tagColor = if (r.level == "Confortable") Color(0xFF2E9E6B) else Color(0xFFE08A00)
    Card(shape = RoundedCornerShape(16.dp)) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(r.title, style = MaterialTheme.typography.titleSmall)
                    Text(r.sizeLabel, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Surface(color = tagColor.copy(alpha = 0.15f), shape = RoundedCornerShape(8.dp)) {
                    Text(
                        r.level,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                        style = MaterialTheme.typography.labelSmall,
                        color = tagColor
                    )
                }
            }
            Text(r.subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            OutlinedButton(onClick = onOpen, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("Télécharger sur Hugging Face")
            }
        }
    }
}

@Composable
private fun HistoryScreen(ui: UiState, onOpen: (Long) -> Unit) {
    val ordered = ui.conversations.reversed()
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Text(
                "Tes discussions sont enregistrées sur le téléphone. Rien n'est effacé automatiquement.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        items(ordered, key = { it.id }) { c ->
            val current = c.id == ui.currentConversationId
            Card(
                modifier = Modifier.fillMaxWidth().clickable { onOpen(c.id) },
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(
                    containerColor = if (current) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
                )
            ) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            c.title,
                            style = MaterialTheme.typography.titleSmall,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        if (current) {
                            Text(
                                "En cours",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                    val last = c.messages.lastOrNull()
                    val preview = if (c.messages.isEmpty()) "Discussion vide" else (last?.content ?: "").replace("\n", " ")
                    Text(
                        "${c.messages.size} message(s) · $preview",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun HelpScreen(vm: AppViewModel, ui: UiState) {
    val ctx = LocalContext.current
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        HelpCard(title = "Ton téléphone et la mémoire") {
            Text(
                "Ton téléphone a 12 Go de mémoire vive (RAM). Android en utilise déjà une partie " +
                    "(souvent 3 à 4 Go), donc il reste environ 7 à 8 Go pour les applications. " +
                    "Un modèle a besoin de sa place pour le fichier et pour la conversation en cours : " +
                    "garde toujours une marge de sécurité.",
                style = MaterialTheme.typography.bodyMedium
            )
        }

        HelpCard(title = "Les trois paliers avec 12 Go de RAM") {
            TierRow(
                dot = Color(0xFF2E9E6B),
                title = "Confortable : 3 à 4B en Q4",
                text = "Environ 2 Go pour le fichier. C'est le bon choix au quotidien : réponses rapides " +
                    "et mémoire tranquille. Exemples : Qwen2.5 3B Instruct, Llama 3.2 3B Instruct, Gemma 2 2B."
            )
            TierRow(
                dot = Color(0xFF2E9E6B),
                title = "Très confortable : 1 à 2B en Q4",
                text = "Environ 1 Go pour le fichier. Le plus rapide, parfait pour les questions simples " +
                    "et les petits résumés. Exemple : Qwen2.5 1.5B Instruct."
            )
            TierRow(
                dot = Color(0xFFE08A00),
                title = "Serré : 7 à 8B en Q4",
                text = "Environ 4,7 Go pour le fichier, et 1 Go de plus pour la conversation. Ça passe sur 12 Go, " +
                    "mais Android garde moins de marge : ferme les autres applis, évite les très longues " +
                    "conversations et réduis la longueur de réponse. Exemple : Qwen2.5 7B Instruct."
            )
            Text(
                "Règle simple : « Q4 » ou « Q4_K_M » dans le nom du fichier = bonne qualité pour une taille raisonnable.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        HelpCard(title = "Modèle conseillé") {
            Text(
                "Le choix conseillé est Qwen2.5 3B Instruct en Q4_K_M (environ 1,9 Go). " +
                    "Il répond bien en français et tourne à l'aise sur ton téléphone.",
                style = MaterialTheme.typography.bodyMedium
            )
            RECOMMENDED_MODELS.take(1).forEach { r ->
                OutlinedButton(onClick = { openUrl(ctx, r.url) }, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Télécharger Qwen2.5 3B (Hugging Face)")
                }
            }
        }

        HelpCard(title = "Mode d'emploi") {
            StepRow(1, "Installer l'application", "Ouvre le lien de l'APK sur le téléphone, télécharge le fichier, puis touche-le pour l'installer.")
            StepRow(2, "Autoriser les sources inconnues", "Android demande l'autorisation d'installer des applications inconnues : touche « Paramètres », active l'autorisation pour le navigateur ou le gestionnaire de fichiers, puis reviens et touche « Installer ».")
            StepRow(3, "Télécharger le modèle", "Dans l'écran « Modèles », touche « Télécharger sur Hugging Face » pour Qwen2.5 3B. Attends la fin du téléchargement (environ 1,9 Go), puis reviens dans l'application.")
            StepRow(4, "Importer le modèle", "Touche « Importer un fichier .gguf » et choisis le fichier dans « Téléchargements ». L'application en fait une copie ; le fichier d'origine reste où il est.")
            StepRow(5, "Première discussion", "Écris un message en bas de l'écran et touche l'avion en papier. La réponse arrive petit à petit. Le bouton rouge arrête la génération. Le curseur « Longueur » règle la taille maximale de la réponse.")
        }

        HelpCard(title = "Thème") {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = ui.themeMode == 0,
                    onClick = { vm.setThemeMode(0) },
                    label = { Text("Système") },
                    leadingIcon = { Icon(Icons.Default.BrightnessAuto, contentDescription = null, modifier = Modifier.size(16.dp)) }
                )
                FilterChip(
                    selected = ui.themeMode == 1,
                    onClick = { vm.setThemeMode(1) },
                    label = { Text("Clair") },
                    leadingIcon = { Icon(Icons.Default.LightMode, contentDescription = null, modifier = Modifier.size(16.dp)) }
                )
                FilterChip(
                    selected = ui.themeMode == 2,
                    onClick = { vm.setThemeMode(2) },
                    label = { Text("Sombre") },
                    leadingIcon = { Icon(Icons.Default.DarkMode, contentDescription = null, modifier = Modifier.size(16.dp)) }
                )
            }
        }

        HelpCard(title = "Accès à distance (optionnel)") {
            Text(
                "L'écran « Accès à distance » (icône téléphone en haut de l'écran de discussion) permet de laisser un assistant distant agir sur le téléphone. " +
                    "Le serveur n'écoute que sur l'adresse Tailscale, sur le port fixe 8765, et exige un jeton secret. Rien n'est actif tant que tu n'as pas appuyé sur « Activer l'accès à distance ». " +
                    "Le gros bouton rouge « COUPER L'ACCÈS » arrête tout immédiatement. Pour couper complètement, tu peux aussi désactiver le service d'accessibilité ou Tailscale.",
                style = MaterialTheme.typography.bodyMedium
            )
        }

        HelpCard(title = "Vie privée et fonctionnement") {
            Text(
                "• Aucun compte, aucune inscription, aucune publicité.\n" +
                    "• La discussion se fait entièrement sur le téléphone et n'utilise pas Internet. La permission Internet sert seulement à l'accès à distance optionnel (écran « Accès à distance »), qui n'écoute que sur ton réseau Tailscale et seulement quand tu l'actives.\n" +
                    "• Le moteur est llama.cpp (logiciel libre, licence MIT), compilé pour les téléphones arm64.\n" +
                    "• Le calcul se fait sur le processeur du téléphone, avec tous ses cœurs. Le GPU (Vulkan) n'est pas utilisé dans cette version.\n" +
                    "• Tes discussions sont gardées dans l'application. Rien n'est effacé sans ton accord.",
                style = MaterialTheme.typography.bodySmall
            )
            Text(
                "IA locale pour Julu · version 1.1 · moteur llama.cpp b4870",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun HelpCard(title: String, content: @Composable () -> Unit) {
    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            content()
        }
    }
}

@Composable
private fun TierRow(dot: Color, title: String, text: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(Modifier.padding(top = 6.dp).size(10.dp).clip(CircleShape).background(dot))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun StepRow(number: Int, title: String, text: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(
            modifier = Modifier.size(24.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary),
            contentAlignment = Alignment.Center
        ) {
            Text("$number", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onPrimary, fontWeight = FontWeight.Bold)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
