package com.techhelperz.thplayer

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Button
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.appbar.MaterialToolbar

class MeActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        AppSettings.applyTheme(this)
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_me)

        findViewById<MaterialToolbar>(R.id.toolbar)
            .setNavigationOnClickListener { finish() }
        findViewById<Button>(R.id.settingsButton).setOnClickListener {
            startActivity(Intent(this, SettingsActivity::class.java))
        }
        findViewById<Button>(R.id.musicButton).setOnClickListener {
            startActivity(Intent(this, MusicActivity::class.java))
        }
        findViewById<Button>(R.id.liveButton).setOnClickListener {
            startActivity(Intent(this, LiveActivity::class.java))
        }
        findViewById<Button>(R.id.telegramButton).setOnClickListener {
            openUrl("https://t.me/techmalayalamz")
        }
        findViewById<Button>(R.id.githubButton).setOnClickListener {
            openUrl("https://github.com/djanshu/TH-Player")
        }
        findViewById<Button>(R.id.aboutButton).setOnClickListener {
            startActivity(Intent(this, AboutActivity::class.java))
        }
    }

    private fun openUrl(url: String) {
        startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
    }
}
