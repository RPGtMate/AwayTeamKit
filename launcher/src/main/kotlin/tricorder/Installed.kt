package tricorder

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.widget.Toast

/** What Android says about an update. In the manifest and closed to others: up to Android 12 the answer comes in the name of this app, so a permission of the system cannot be asked of it, and it may come when the screen is gone. */
class Installed : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) { when (val s = i.getIntExtra(PackageInstaller.EXTRA_STATUS, -1)) {
        PackageInstaller.STATUS_PENDING_USER_ACTION -> { @Suppress("DEPRECATION") val ask = i.getParcelableExtra<Intent>(Intent.EXTRA_INTENT); if (ask != null) runCatching { c.startActivity(ask.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }
        PackageInstaller.STATUS_SUCCESS, PackageInstaller.STATUS_FAILURE_ABORTED -> Unit
        else -> { Words.start(c); Toast.makeText(c, t("THE UPDATE WAS NOT INSTALLED") + " ($s)", Toast.LENGTH_LONG).show() } } }
}
