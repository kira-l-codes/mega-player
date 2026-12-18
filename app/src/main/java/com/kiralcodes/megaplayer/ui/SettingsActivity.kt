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
import com.kiralcodes.megaplayer.BuildConfig
import com.kiralcodes.megaplayer.R
import com.kiralcodes.megaplayer.data.AccountStore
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
    private lateinit var store: AccountStore
    private var updatingLanguage = false

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )
        super.onCreate(savedInstanceState)
        store = AccountStore(this)
        binding = ActivitySettingsBinding.inflate(layoutInflater)
        setContentView(binding.root)
        binding.root.applySystemBarInsets(includeTop = true, includeBottom = true)

        binding.backButton.setOnClickListener { finish() }
        binding.versionText.text = getString(R.string.settings_version, BuildConfig.VERSION_NAME)

        val account = store.active()
        binding.serverValue.text =
            getString(R.string.settings_server) + ": " + (account?.server ?: "-")
        binding.usernameValue.text =
            getString(R.string.settings_username) + ": " + (account?.username ?: "-")

        binding.changeAccountButton.text = getString(R.string.manage_accounts)
        binding.changeAccountButton.setOnClickListener {
            startActivity(Intent(this, AccountsActivity::class.java))
        }
        binding.checkUpdatesButton.setOnClickListener {
            UpdateChecker.check(this, announceWhenCurrent = true)
        }
        binding.repoButton.setOnClickListener {
            UpdateChecker.open(this, "https://github.com/kira-l-codes/mega-player")
        }

        setUpLanguage()
        showStoredExpiry()
        refreshExpiry()
    }

    override fun onResume() {
        super.onResume()
        if (!::store.isInitialized) return
        val account = store.active() ?: return
        binding.serverValue.text = getString(R.string.settings_server) + ": " + account.server
        binding.usernameValue.text = getString(R.string.settings_username) + ": " + account.username
        showStoredExpiry()
    }

    private fun showStoredExpiry() {
        val expires = store.active()?.expiresAt
        binding.expiresValue.text = getString(R.string.settings_expires) + ": " + expiryText(expires)
        binding.expiresValue.visibility = View.VISIBLE
    }

    private fun expiryText(expires: Long?): String =
        if (expires == null || expires <= 0L) {
            getString(R.string.settings_no_expiry)
        } else {
            SimpleDateFormat("dd/MM/yyyy", Locale.US).format(Date(expires * 1000L))
        }

    /** The stored date is shown at once; the server confirms it in the background. */
    private fun refreshExpiry() {
        val account = store.active() ?: return
        val api = XtreamApi(account.server, account.username, account.password)
        lifecycleScope.launch {
            val info = withContext(Dispatchers.IO) {
                runCatching { api.authenticate() }.getOrNull()
            } ?: return@launch
            store.save(account.copy(expiresAt = info.expiresAt))
            showStoredExpiry()
        }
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
}
