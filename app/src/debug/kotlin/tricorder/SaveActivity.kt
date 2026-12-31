package tricorder

import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts

/** Only in test builds: puts a file into the downloads as the creator does, twice, and reads it back through its address. */
class SaveActivity : ComponentActivity() {
    private val right = registerForActivityResult(ActivityResultContracts.RequestPermission()) { go() }
    private fun go() { runCatching { check(maySave(this)) { "not allowed" }; List(2) { val u = toDownloads(this, "sheet.pdf", "application/pdf", "%PDF-test".toByteArray()); u.toString() + " = " + contentResolver.openInputStream(u)!!.use { it.readBytes().decodeToString() } } }.fold({ Log.i("tricorder", "saved $it") }, { Log.e("tricorder", "not saved", it) }); finish() }
    override fun onCreate(saved: Bundle?) { super.onCreate(saved); if (maySave(this)) go() else right.launch(android.Manifest.permission.WRITE_EXTERNAL_STORAGE) }
}
