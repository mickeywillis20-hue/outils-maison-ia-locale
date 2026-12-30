package fr.outilsmaison.ialocale

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.delay

private data class RemoteUiState(
    val running: Boolean = false,
    val enabled: Boolean = false,
    val tailscaleIp: String? = null,
    val tailscaleInstalled: Boolean = false,
    val token: String = "",
    val accessibility: Boolean = false,
    val batteryOk: Boolean = false,
    val notifications: Boolean = true
)

@Composable
fun RemoteAccessScreen() {
    val ctx = LocalContext.current
    var state by remember { mutableStateOf(RemoteUiState()) }
    var showRotate by remember { mutableStateOf(false) }
    val clipboard = LocalClipboardManager.current

    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) {
            Toast.makeText(ctx, "Notifications autorisées", Toast.LENGTH_SHORT).show()
        } else {
            Toast.makeText(ctx, "Sans notifications, Android peut arrêter le serveur plus facilement.", Toast.LENGTH_LONG).show()
        }
    }

    LaunchedEffect(Unit) {
        while (true) {
            state = RemoteUiState(
                running = RemoteAccessService.running,
                enabled = RemoteAccess.isEnabled(ctx),
                tailscaleIp = RemoteAccess.tailscaleIp(),
                tailscaleInstalled = RemoteAccess.isTailscaleInstalled(ctx),
                token = RemoteAccess.token(ctx),
                accessibility = RemoteAccess.isAccessibilityEnabled(ctx),
                batteryOk = RemoteAccess.isIgnoringBatteryOptimizations(ctx),
                notifications = NotificationManagerCompat.from(ctx).areNotificationsEnabled()
            )
            delay(800)
        }
    }

    fun startServer() {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        RemoteAccessService.start(ctx)
    }

    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (state.running || state.enabled) {
            Button(
                onClick = { RemoteAccessService.stop(ctx) },
                modifier = Modifier.fillMaxWidth().height(68.dp),
                shape = RoundedCornerShape(18.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError
                )
            ) {
                Icon(Icons.Default.Lock, contentDescription = null)
                Spacer(Modifier.width(10.dp))
                Text(
                    "COUPER L'ACCÈS",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        SectionCard(title = if (state.running) "Serveur actif" else "Serveur arrêté") {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(10.dp).clip(CircleShape).background(
                        if (state.running) Color(0xFF2E9E6B) else MaterialTheme.colorScheme.outline
                    )
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    if (state.running) "En écoute sur Tailscale" else "Aucune écoute",
                    style = MaterialTheme.typography.bodyMedium
                )
            }
            Text(
                text = if (state.tailscaleIp != null) "Adresse fixe : ${state.tailscaleIp}:${RemoteAccess.PORT}" else "Adresse fixe : Tailscale n'est pas connecté",
                style = MaterialTheme.typography.titleSmall
            )
            Text(
                "Le port ${RemoteAccess.PORT} ne change jamais. L'adresse Tailscale ne change jamais non plus.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (!state.running) {
                Button(onClick = { startServer() }, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Default.PhoneAndroid, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Activer l'accès à distance")
                }
            }
        }

        SectionCard(title = "À vérifier une fois") {
            ChecklistRow(
                ok = state.tailscaleIp != null,
                title = "Tailscale connecté",
                hint = "Installe l'application Tailscale, connecte-toi, puis active le VPN."
            )
            if (state.tailscaleIp == null) {
                OutlinedButton(
                    onClick = {
                        val i = ctx.packageManager.getLaunchIntentForPackage("com.tailscale.ipn")
                        if (i != null) {
                            try {
                                ctx.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                            } catch (_: Throwable) {
                            }
                        } else {
                            openTailscalePage(ctx)
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) { Text(if (state.tailscaleInstalled) "Ouvrir Tailscale" else "Installer Tailscale") }
            }
            ChecklistRow(
                ok = state.accessibility,
                title = "Service d'accessibilité activé",
                hint = "Nécessaire pour voir l'écran et toucher à ta place. Dans la liste, choisis « Contrôle à distance (IA locale) » et active-le."
            )
            if (!state.accessibility) {
                OutlinedButton(
                    onClick = {
                        try {
                            ctx.startActivity(
                                Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            )
                        } catch (_: Throwable) {
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Ouvrir les réglages d'accessibilité") }
            }
            ChecklistRow(
                ok = state.batteryOk,
                title = "Batterie sans restriction",
                hint = "Pour qu'Android ne coupe pas le serveur en arrière-plan."
            )
            if (!state.batteryOk) {
                OutlinedButton(
                    onClick = {
                        try {
                            ctx.startActivity(
                                Intent(
                                    Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                                    Uri.parse("package:${ctx.packageName}")
                                ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            )
                        } catch (_: Throwable) {
                            try {
                                ctx.startActivity(
                                    Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                )
                            } catch (_: Throwable) {
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Autoriser en arrière-plan") }
            }
            ChecklistRow(
                ok = state.notifications,
                title = "Notifications autorisées",
                hint = "La notification permanente affiche l'état et permet de couper l'accès."
            )
            if (!state.notifications) {
                OutlinedButton(
                    onClick = {
                        if (Build.VERSION.SDK_INT >= 33) {
                            notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        } else {
                            try {
                                ctx.startActivity(
                                    Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                                        .putExtra(Settings.EXTRA_APP_PACKAGE, ctx.packageName)
                                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                )
                            } catch (_: Throwable) {
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Autoriser les notifications") }
            }
        }

        SectionCard(title = "Jeton d'accès (mot de passe)") {
            Text(
                "C'est le mot de passe que je dois présenter à chaque connexion. Garde-le secret. Tu peux le changer quand tu veux : l'ancien ne fonctionne plus.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            SelectionContainer {
                Text(state.token, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = {
                        clipboard.setText(AnnotatedString(state.token))
                        Toast.makeText(ctx, "Jeton copié", Toast.LENGTH_SHORT).show()
                    },
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Copier")
                }
                OutlinedButton(onClick = { showRotate = true }, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Nouveau jeton")
                }
            }
        }

        SectionCard(title = "Risques et limites") {
            Text(
                "• Un accès à distance permet de voir l'écran, toucher, taper et ouvrir des applis. Toute personne qui a ton compte Tailscale ET ce jeton peut le faire.\n" +
                    "• Le serveur n'écoute que sur l'adresse Tailscale : ni le Wi-Fi, ni Internet ne peuvent l'atteindre.\n" +
                    "• Impossible de déverrouiller ton code ou ton empreinte. Certaines applis (banques) bloquent la capture d'écran.\n" +
                    "• Pour tout couper : le gros bouton rouge ci-dessus, ou la notification « COUPER L'ACCÈS ». Tu peux aussi désactiver le service d'accessibilité ou Tailscale.\n" +
                    "• Le téléphone doit rester allumé, déverrouillé une première fois après un redémarrage, avec Tailscale connecté.",
                style = MaterialTheme.typography.bodySmall
            )
        }

        Spacer(Modifier.height(8.dp))
    }

    if (showRotate) {
        AlertDialog(
            onDismissRequest = { showRotate = false },
            title = { Text("Changer le jeton ?") },
            text = {
                Text(
                    "L'ancien jeton ne fonctionnera plus. Il faudra me donner le nouveau pour que je puisse continuer à accéder au téléphone."
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    showRotate = false
                    val t = RemoteAccess.rotateToken(ctx)
                    state = state.copy(token = t)
                    Toast.makeText(ctx, "Nouveau jeton créé", Toast.LENGTH_SHORT).show()
                }) { Text("Changer", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { showRotate = false }) { Text("Annuler") }
            }
        )
    }
}

private fun openTailscalePage(ctx: Context) {
    try {
        ctx.startActivity(
            Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/apps/details?id=com.tailscale.ipn"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    } catch (_: Throwable) {
        Toast.makeText(ctx, "Ouvre le Play Store et cherche « Tailscale ».", Toast.LENGTH_LONG).show()
    }
}

@Composable
private fun SectionCard(title: String, content: @Composable () -> Unit) {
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
private fun ChecklistRow(ok: Boolean, title: String, hint: String) {
    Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Icon(
            if (ok) Icons.Default.CheckCircle else Icons.Default.Warning,
            contentDescription = null,
            tint = if (ok) Color(0xFF2E9E6B) else Color(0xFFE08A00),
            modifier = Modifier.size(18.dp)
        )
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(hint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
