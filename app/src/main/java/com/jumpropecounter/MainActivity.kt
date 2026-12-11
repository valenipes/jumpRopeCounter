package com.jumpropecounter

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import android.util.Log
import android.widget.ImageButton
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.view.GravityCompat
import androidx.drawerlayout.widget.DrawerLayout
import androidx.fragment.app.commit
import com.google.android.material.navigation.NavigationView

class MainActivity : AppCompatActivity() {

    private lateinit var drawerLayout: DrawerLayout
    private lateinit var topbarTitle: TextView

    private val REQUEST_RECORD_AUDIO_PERMISSION = 200
    private val TAG = "JumpRopeCounter"

    override fun onCreate(savedInstanceState: Bundle?) {
        // Apply the saved theme before inflating the UI
        ThemeManager.applyTheme(this)

        // Apply the saved language before inflating the UI
        val savedLanguage = LanguageManager.getLanguage(this)
        if (savedLanguage != LanguageManager.SYSTEM) {
            val locale = java.util.Locale.forLanguageTag(savedLanguage)
            java.util.Locale.setDefault(locale)
            val config = resources.configuration
            config.locale = locale
            resources.updateConfiguration(config, resources.displayMetrics)
        }

        super.onCreate(savedInstanceState)

        if (ThemeManager.getTheme(this) == ThemeManager.SYSTEM &&
            android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
            // "system" theme: on Android 12+ apply the phone's dynamic palette
            // (colors extracted from the wallpaper) on top of the base theme
            com.google.android.material.color.DynamicColors.applyToActivityIfAvailable(this)
        }

        setContentView(R.layout.activity_main)

        drawerLayout = findViewById(R.id.drawer_layout)

        // The topbar lives outside the DrawerLayout: the side panel never covers it
        val topbarTitle = findViewById<TextView>(R.id.topbar_title)
        this.topbarTitle = topbarTitle

        val menuButton = findViewById<ImageButton>(R.id.menu_button)
        menuButton.setOnClickListener { openDrawer() }

        val navigationView = findViewById<NavigationView>(R.id.navigation_view)

        // First launch: show the onboarding intro page instead of the main page
        if (!OnboardingManager.isShown(this)) {
            supportFragmentManager.commit {
                replace(R.id.nav_host_container, OnboardingFragment())
            }
        }

        navigationView.setNavigationItemSelectedListener { item ->
            when (item.itemId) {
                R.id.nav_main -> openMain()
                R.id.nav_history -> openHistory()
                R.id.nav_stats -> openStats()
                R.id.nav_calibration -> openCalibration()
                R.id.nav_settings -> openSettings()
            }
            drawerLayout.closeDrawer(GravityCompat.START)
            true
        }

        requestMicPermission()
    }

    /** Requests the microphone permission (called on start, or right after
     *  the onboarding ends so it is not interrupted by the intro page). */
    fun requestMicPermission() {
        ActivityCompat.requestPermissions(
            this,
            arrayOf(Manifest.permission.RECORD_AUDIO),
            REQUEST_RECORD_AUDIO_PERMISSION
        )
    }

    fun openDrawer() {
        drawerLayout.openDrawer(GravityCompat.START)
    }

    /** Sets the title shown in the topbar. */
    fun setTopbarTitle(title: String) {
        topbarTitle.text = title
    }

    /** Opens the main page (recording). */
    fun openMain() {
        supportFragmentManager.commit {
            replace(R.id.nav_host_container, MainFragment())
        }
    }

    /** Opens the history page. */
    private fun openHistory() {
        supportFragmentManager.commit {
            replace(R.id.nav_host_container, HistoryFragment())
        }
    }

    /** Opens the statistics page. */
    private fun openStats() {
        supportFragmentManager.commit {
            replace(R.id.nav_host_container, StatsFragment())
        }
    }

    /** Opens the automatic parameter calibration page. */
    private fun openCalibration() {
        supportFragmentManager.commit {
            replace(R.id.nav_host_container, CalibrationFragment())
        }
    }

    /** Opens the settings page. */
    fun openSettings() {
        supportFragmentManager.commit {
            replace(R.id.nav_host_container, SettingsFragment())
        }
    }

    /** Opens the dedicated language selection page. */
    fun openLanguageSettings() {
        supportFragmentManager.commit {
            replace(R.id.nav_host_container, LanguageSettingsFragment())
        }
    }

    /** Opens the dedicated theme selection page. */
    fun openThemeSettings() {
        supportFragmentManager.commit {
            replace(R.id.nav_host_container, ThemeSettingsFragment())
        }
    }

    /** Opens the advanced settings. */
    fun openAdvancedSettings() {
        supportFragmentManager.commit {
            replace(R.id.nav_host_container, AdvancedSettingsFragment())
        }
    }

    /** Opens the sessions-to-remember limit page. */
    fun openHistoryLimitSettings() {
        supportFragmentManager.commit {
            replace(R.id.nav_host_container, HistoryLimitFragment())
        }
    }

    /** Opens the manual calibration (sliders of the counting parameters). */
    fun openManualCalibration() {
        supportFragmentManager.commit {
            replace(R.id.nav_host_container, ManualCalibrationFragment())
        }
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        when (requestCode) {
            REQUEST_RECORD_AUDIO_PERMISSION -> {
                if (grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                    Log.d(TAG, "Permission granted")
                } else {
                    Toast.makeText(this, getString(R.string.mic_permission), Toast.LENGTH_LONG).show()
                }
            }
        }
    }
}