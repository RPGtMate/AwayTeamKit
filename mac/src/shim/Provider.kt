@file:Suppress("PackageDirectoryMismatch", "unused")
package android.provider

import android.net.Uri
import java.io.File

object MediaStore { object Downloads { val EXTERNAL_CONTENT_URI = Uri.fromFile(File(System.getProperty("user.home"), "Downloads")); const val DISPLAY_NAME = "_display_name"; const val MIME_TYPE = "mime_type"; const val IS_PENDING = "is_pending" } }
