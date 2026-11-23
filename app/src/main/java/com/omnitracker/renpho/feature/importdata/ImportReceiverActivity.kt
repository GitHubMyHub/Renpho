package com.omnitracker.renpho.feature.importdata

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.util.Log
import android.widget.Toast
import androidx.core.content.IntentCompat
import com.omnitracker.renpho.MainActivity
import java.io.File

/**
 * Share target: receives a CSV (e.g. Renpho's "Teilen" export), stores a private copy
 * and hands it to the app's import screen.
 */
class ImportReceiverActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val uri = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java) ?: intent.data
        val file = uri?.let { copyToPrivateStorage(it) }
        if (file == null) {
            Toast.makeText(this, "Datei konnte nicht gelesen werden", Toast.LENGTH_LONG).show()
        } else {
            startActivity(
                Intent(this, MainActivity::class.java)
                    .putExtra(MainActivity.EXTRA_IMPORT_FILE, file.absolutePath)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            )
        }
        finish()
    }

    private fun copyToPrivateStorage(uri: Uri): File? = try {
        val dir = File(filesDir, "imports").apply { mkdirs() }
        val target = File(dir, "import-${System.currentTimeMillis()}.csv")
        contentResolver.openInputStream(uri)?.use { input ->
            target.outputStream().use { input.copyTo(it) }
        } ?: return null
        Log.d(TAG, "received ${target.length()} bytes -> ${target.name}")
        target
    } catch (e: Exception) {
        Log.w(TAG, "could not read shared file", e)
        null
    }

    private companion object {
        const val TAG = "ImportReceiver"
    }
}
