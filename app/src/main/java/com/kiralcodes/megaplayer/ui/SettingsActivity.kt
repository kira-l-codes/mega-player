package com.kiralcodes.megaplayer.ui

import android.content.Intent
import android.os.Bundle
import android.view.View
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import androidx.lifecycle.lifecycleScope
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.kiralcodes.megaplayer.BuildConfig
import com.kiralcodes.megaplayer.R
import com.kiralcodes.megaplayer.data.SessionStore
import com.kiralcodes.megaplayer.data.XtreamApi
import com.kiralcodes.megaplayer.databinding.ActivitySettingsBinding
import com.kiralcodes.megaplayer.update.UpdateChecker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class SettingsActivity : AppCompatActivity() {

    private lateinit var binding: ActivitySettingsBinding
    private lateinit var store: SessionStore
    private var updatingLanguage = false

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )
        super.onCreate(savedInstanceState)
        store = SessionStore(this)
        binding = ActivitySettingsBinding.inflate(layoutInflater)
        setContentView(binding.root)
        binding.root.applySystemBarInsets(includeTop = true, includeBottom = true)

        binding.backButton.setOnClickListener { finish() }
        binding.versionText.text = getString(R.string.settings_version, BuildConfig.VERSION_NAME)

        binding.serverValue.text =
            getString(R.string.settings_server) + ": " + (store.server ?: "-")
        binding.usernameValue.text =
            getString(R.string.settings_username) + ": " + (store.username ?: "-")

        binding.changeAccountButton.setOnClickListener { confirmSignOut() }
        binding.checkUpdatesButton.setOnClickListener {
            UpdateChecker.check(this, announceWhenCurrent = true)
        }
        binding.repoButton.setOnClickListener {
            UpdateChecker.open(this, "https://github.com/kira-l-codes/mega-player")
        }

        setUpLanguage()
        loadExpiry()
    }

    private fun setUpLanguage() {
        val current = AppCompatDelegate.getApplicationLocales().toLanguageTags()
        updatingLanguage = true
        val checked = when {
            current.startsWith("ar") -> R.id.langArabic
            current.startsWith("en") -> R.id.langEnglish
            else -> R.id.langSystem
        }
        binding.languageGroup.check(checked)
        updatingLanguage = false

        binding.languageGroup.addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (!isChecked || updatingLanguage) return@addOnButtonCheckedListener
            val tag = when (checkedId) {
                R.id.langEnglish -> "en"
                R.id.langArabic -> "ar"
                else -> ""
            }
            val locales = if (tag.isEmpty()) {
                LocaleListCompat.getEmptyLocaleList()
            } else {
                LocaleListCompat.forLanguageTags(tag)
            }
            AppCompatDelegate.setApplicationLocales(locales)
        }
    }

    private fun loadExpiry() {
        if (!store.isLoggedIn) return
        val api = XtreamApi(store.server!!, store.username!!, store.password!!)
        lifecycleScope.launch {
            val account = withContext(Dispatchers.IO) {
                runCatching { api.authenticate() }.getOrNull()
            } ?: return@launch
            val expires = account.expiresAt
            val text = if (expires == null || expires <= 0) {
                getString(R.string.settings_no_expiry)
            } else {
                SimpleDateFormat("dd/MM/yyyy", Locale.US).format(Date(expires * 1000L))
            }
            binding.expiresValue.text = getString(R.string.settings_expires) + ": " + text
            binding.expiresValue.visibility = View.VISIBLE
        }
    }

    private fun confirmSignOut() {
        MaterialAlertDialogBuilder(this)
            .setMessage(R.string.change_account_confirm)
            .setPositiveButton(R.string.yes) { _, _ ->
                store.clear()
                val intent = Intent(this, LoginActivity::class.java)
                    .putExtra(LoginActivity.EXTRA_SIGNED_OUT, true)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
                startActivity(intent)
                finish()
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }
}
