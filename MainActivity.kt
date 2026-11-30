package com.example.batteryscan

import android.app.Activity
import android.app.AppOpsManager
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.os.Bundle
import android.os.PowerManager
import android.os.Process
import android.provider.Settings
import android.net.Uri
import android.view.Gravity
import android.widget.*

class MainActivity : Activity() {
    private lateinit var out: TextView

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(32, 64, 32, 32) }
        val btn = Button(this).apply { text = "DETEKSI PENGURAS BATERAI"; textSize = 18f; setPadding(0, 48, 0, 48) }
        out = TextView(this).apply { textSize = 14f; gravity = Gravity.START; setPadding(0, 32, 0, 0) }
        root.addView(btn)
        root.addView(ScrollView(this).apply { addView(out) })
        setContentView(root)
        btn.setOnClickListener { scan() }
    }

    private fun hasUsageAccess(): Boolean {
        val ops = getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
        return ops.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), packageName) == AppOpsManager.MODE_ALLOWED
    }

    private fun scan() {
        if (!hasUsageAccess()) {
            Toast.makeText(this, "Izinkan 'Akses data penggunaan' untuk Battery Scan, lalu tekan tombol lagi", Toast.LENGTH_LONG).show()
            startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
            return
        }
        val usm = getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
        val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
        val now = System.currentTimeMillis()
        val stats = usm.queryUsageStats(UsageStatsManager.INTERVAL_DAILY, now - 24L * 3600_000, now)
            .groupBy { it.packageName }
            .mapValues { e -> e.value.sumOf { it.totalTimeInForeground } }
        val rows = stats.mapNotNull { (pkg, fg) ->
            val info = try { packageManager.getApplicationInfo(pkg, 0) } catch (e: Exception) { return@mapNotNull null }
            if (info.flags and ApplicationInfo.FLAG_SYSTEM != 0 || pkg == packageName) return@mapNotNull null
            val minutes = fg / 60_000.0
            val unrestricted = pm.isIgnoringBatteryOptimizations(pkg)
            // Skor heuristik: lama dipakai + penalti jika bebas dari pembatasan baterai
            val score = minutes + if (unrestricted) 30 else 0
            Triple(packageManager.getApplicationLabel(info).toString(), minutes to unrestricted, score)
        }.filter { it.third > 5 }.sortedByDescending { it.third }.take(10)

        out.text = if (rows.isEmpty()) "Tidak ada data. Pakai HP beberapa jam lalu coba lagi." else
            "10 app terboros (24 jam terakhir):\n\n" + rows.mapIndexed { i, (name, d, score) ->
                val level = if (score > 120) "TINGGI" else if (score > 45) "SEDANG" else "RENDAH"
                "${i + 1}. $name — $level\n    layar aktif ${"%.0f".format(d.first)} mnt" +
                    if (d.second) ", bebas pembatasan baterai" else ""
            }.joinToString("\n\n") + "\n\nTips: Pengaturan > Aplikasi > Baterai > Dibatasi untuk app TINGGI."
    }
}
