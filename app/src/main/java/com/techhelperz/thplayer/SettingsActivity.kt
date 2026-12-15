package com.techhelperz.thplayer

import android.content.Intent
import android.os.Bundle
import android.widget.Button
import android.widget.RadioGroup
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.switchmaterial.SwitchMaterial

class SettingsActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        AppSettings.applyTheme(this)
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_settings)

        findViewById<MaterialToolbar>(R.id.toolbar)
            .setNavigationOnClickListener { finish() }

        val themeGroup = findViewById<RadioGroup>(R.id.themeGroup)
        themeGroup.check(
            when (AppSettings.themeMode(this)) {
                AppSettings.THEME_DAY -> R.id.themeDay
                AppSettings.THEME_SYSTEM -> R.id.themeSystem
                else -> R.id.themeNight
            }
        )
        themeGroup.setOnCheckedChangeListener { _, checkedId ->
            val mode = when (checkedId) {
                R.id.themeDay -> AppSettings.THEME_DAY
                R.id.themeSystem -> AppSettings.THEME_SYSTEM
                else -> AppSettings.THEME_NIGHT
            }
            if (mode != AppSettings.themeMode(this)) {
                AppSettings.setThemeMode(this, mode)
                recreate()
            }
        }

        val viewGroup = findViewById<RadioGroup>(R.id.viewGroup)
        viewGroup.check(
            when (AppSettings.viewType(this)) {
                AppSettings.VIEW_GRID -> R.id.viewGrid
                AppSettings.VIEW_SMALL_CARDS -> R.id.viewSmall
                else -> R.id.viewList
            }
        )
        viewGroup.setOnCheckedChangeListener { _, checkedId ->
            AppSettings.setViewType(
                this,
                when (checkedId) {
                    R.id.viewGrid -> AppSettings.VIEW_GRID
                    R.id.viewSmall -> AppSettings.VIEW_SMALL_CARDS
                    else -> AppSettings.VIEW_LIST
                }
            )
        }

        val prefs = getSharedPreferences("settings", MODE_PRIVATE)
        val backgroundSwitch = findViewById<SwitchMaterial>(R.id.backgroundPlaySwitch)
        backgroundSwitch.isChecked = prefs.getBoolean("background_play", false)
        backgroundSwitch.setOnCheckedChangeListener { _, isChecked ->
            prefs.edit().putBoolean("background_play", isChecked).apply()
        }

        findViewById<Button>(R.id.musicButton).setOnClickListener {
            startActivity(Intent(this, MusicActivity::class.java))
        }
        findViewById<Button>(R.id.aboutButton).setOnClickListener {
            startActivity(Intent(this, AboutActivity::class.java))
        }
    }
}
