package com.example.mobile.util

import android.content.Context
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import com.example.mobile.data.remote.ApiSyncManager
import com.example.mobile.data.remote.ServerConfig

object ServerSettingsDialog {

    fun show(context: Context, onSynced: (() -> Unit)? = null) {
        val container = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            val pad = FormatUtils.dp(context, 20)
            setPadding(pad, FormatUtils.dp(context, 12), pad, 0)
        }
        val etUrl = EditText(context).apply {
            hint = ServerConfig.DEFAULT_BASE_URL
            setText(ServerConfig.getInstance().getBaseUrl())
        }
        container.addView(etUrl)

        AlertDialog.Builder(context)
            .setTitle("Server XAMPP (MySQL API)")
            .setMessage(
                "Wi-Fi sama dengan laptop:\n${ServerConfig.DEFAULT_BASE_URL}\n\n" +
                    "Lewat kabel USB (adb reverse tcp:8443 tcp:443):\n${ServerConfig.USB_REVERSE_BASE_URL}"
            )
            .setView(container)
            .setPositiveButton("Simpan & Tes") { _, _ ->
                ServerConfig.getInstance().setBaseUrl(etUrl.text?.toString().orEmpty())
                Toast.makeText(context, "Menguji koneksi ke server XAMPP...", Toast.LENGTH_SHORT).show()
                ApiSyncManager.testConnection { res ->
                    res.onSuccess { msg ->
                        Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                        ApiSyncManager.pullAllFromServer { synced ->
                            if (synced) onSynced?.invoke()
                        }
                    }.onFailure { err ->
                        Toast.makeText(
                            context,
                            "Belum terhubung ke XAMPP: ${err.message}",
                            Toast.LENGTH_LONG
                        ).show()
                    }
                }
            }
            .setNeutralButton("Pakai Kabel USB") { _, _ ->
                ServerConfig.getInstance().setBaseUrl(ServerConfig.USB_REVERSE_BASE_URL)
                Toast.makeText(context, "URL diubah ke ${ServerConfig.USB_REVERSE_BASE_URL}", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("Tutup", null)
            .show()
    }
}
