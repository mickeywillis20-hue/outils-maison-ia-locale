package fr.outilsmaison.ialocale

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * Redémarre le serveur d'accès à distance après un redémarrage du téléphone
 * (ou une mise à jour de l'application), uniquement si l'utilisateur l'avait laissé activé.
 */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (action == Intent.ACTION_BOOT_COMPLETED || action == Intent.ACTION_MY_PACKAGE_REPLACED) {
            if (RemoteAccess.isEnabled(context)) {
                RemoteAccessService.start(context)
            }
        }
    }
}
