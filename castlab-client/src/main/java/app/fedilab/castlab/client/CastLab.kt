package app.fedilab.castlab.client

import android.content.Context
import android.content.Intent
import android.net.Uri

object CastLab {

    const val PACKAGE = "app.fedilab.castlab"

    private const val PAGE = "https://f-droid.org/packages/$PACKAGE/"

    @JvmStatic
    fun isInstalled(context: Context): Boolean {
        val intent = Intent(CastLabClient.BIND_ACTION).setPackage(PACKAGE)
        return context.packageManager.queryIntentServices(intent, 0).isNotEmpty()
    }

    /**
     * Handled by any F-Droid client, or by the browser
     */
    @JvmStatic
    fun openInstallPage(context: Context): Boolean {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(PAGE))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return try {
            context.startActivity(intent)
            true
        } catch (e: Exception) {
            false
        }
    }
}
