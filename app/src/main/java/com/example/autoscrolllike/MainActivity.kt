package com.example.autoscrolllike

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity() {
    private val prefs by lazy { getSharedPreferences("auto_cfg", MODE_PRIVATE) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        val min = findViewById<EditText>(R.id.min)
        val max = findViewById<EditText>(R.id.max)
        val dbl = findViewById<CheckBox>(R.id.dbl)
        val orange = findViewById<CheckBox>(R.id.orange)
        min.setText((prefs.getLong("min_ms", 2000L) / 1000).toString())
        max.setText((prefs.getLong("max_ms", 5000L) / 1000).toString())
        dbl.isChecked = prefs.getBoolean("double_tap", false)
        orange.isChecked = prefs.getBoolean("skip_orange", true)

        val sstart = findViewById<EditText>(R.id.sstart)
        val send = findViewById<EditText>(R.id.send)
        val sms = findViewById<EditText>(R.id.sms)
        sstart.setText(prefs.getInt("swipe_start", 75).toString())
        send.setText(prefs.getInt("swipe_end", 15).toString())
        sms.setText(prefs.getLong("swipe_ms", 180L).toString())

        fun save() {
            prefs.edit()
                .putLong("min_ms", (min.text.toString().toLongOrNull() ?: 2L) * 1000)
                .putLong("max_ms", (max.text.toString().toLongOrNull() ?: 5L) * 1000)
                .putBoolean("double_tap", dbl.isChecked)
                .putBoolean("skip_orange", orange.isChecked)
                .putInt("swipe_start", sstart.text.toString().toIntOrNull() ?: 75)
                .putInt("swipe_end", send.text.toString().toIntOrNull() ?: 15)
                .putLong("swipe_ms", sms.text.toString().toLongOrNull() ?: 180L)
                .apply()
        }

        findViewById<Button>(R.id.access).setOnClickListener {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }
        findViewById<Button>(R.id.pick).setOnClickListener {
            withService { it.showPointPicker() }
        }
        findViewById<Button>(R.id.start).setOnClickListener {
            save()
            withService { it.startAutomation() }
        }
        findViewById<Button>(R.id.stop).setOnClickListener {
            AutoScrollService.instance?.stopAutomation()
        }
        findViewById<Button>(R.id.reset).setOnClickListener {
            prefs.edit().putInt("click_count", 0).apply()
            refresh()
        }
    }

    // Revenir dans l'application arrête le défilement et met le compteur à jour
    override fun onResume() {
        super.onResume()
        AutoScrollService.instance?.stopAutomation()
        refresh()
    }

    private fun refresh() {
        findViewById<TextView>(R.id.count).text = "Clics : ${prefs.getInt("click_count", 0)}"
        findViewById<TextView>(R.id.point).text =
            if (prefs.contains("x")) "Point : X=${prefs.getFloat("x", 0f).toInt()}, Y=${prefs.getFloat("y", 0f).toInt()}"
            else "Point : centre de l'écran"
    }

    private fun withService(action: (AutoScrollService) -> Unit) {
        val service = AutoScrollService.instance
        if (service != null) action(service)
        else Toast.makeText(this, "Activez d'abord l'accessibilité", Toast.LENGTH_LONG).show()
    }
}
