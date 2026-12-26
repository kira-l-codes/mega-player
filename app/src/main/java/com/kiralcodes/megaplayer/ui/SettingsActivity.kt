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
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.kiralcodes.megaplayer.data.AccountStore
import com.kiralcodes.megaplayer.data.ArtworkTrace
import com.kiralcodes.megaplayer.data.FanartClient
import com.kiralcodes.megaplayer.data.FanartKeyStore
import com.kiralcodes.megaplayer.data.KeyCheck
import com.kiralcodes.megaplayer.data.OmdbClient
import com.kiralcodes.megaplayer.data.OmdbKeyStore
import com.kiralcodes.megaplayer.data.PlayerSettings
import com.kiralcodes.megaplayer.data.TrendRead
import com.kiralcodes.megaplayer.data.TrendReader
import com.kiralcodes.megaplayer.data.TrendStore
import com.kiralcodes.megaplayer.data.UserDataStore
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
    private lateinit var playerSettings: PlayerSettings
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
        binding.versionText.text = BuildConfig.VERSION_NAME

        val account = store.active()
        binding.usernameValue.text = account?.username ?: "-"
        binding.serverValue.text = account?.server ?: "-"

        binding.changeAccountButton.setOnClickListener {
            startActivity(Intent(this, AccountsActivity::class.java))
        }
        binding.checkUpdatesButton.setOnClickListener {
            UpdateChecker.check(this, announceWhenCurrent = true)
        }
        binding.reportButton.setOnClickListener { CrashActivity.startDiagnostics(this) }
        binding.repoButton.setOnClickListener {
            UpdateChecker.open(this, "https://github.com/kira-l-codes/mega-player")
        }

        setUpOutsideData()
        showArtworkTrace()
        setUpLanguage()
        setUpPlayback()
        setUpCache()
        setUpHistory()
        setUpChart()
        showStoredExpiry()
        refreshExpiry()
    }

    override fun onResume() {
        super.onResume()
        if (!::store.isInitialized) return
        val account = store.active() ?: return
        binding.serverValue.text = account.server
        binding.usernameValue.text = account.username
        showStoredExpiry()
    }

    private fun showStoredExpiry() {
        val expires = store.active()?.expiresAt
        binding.expiresValue.text = getString(R.string.settings_expires) + " · " + expiryText(expires)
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

    /**
     * The two optional keys: OMDb and fanart.tv. Both are empty until the owner pastes one, and
     * both live here rather than in the build, so a published APK carries no key at all.
     *
     * Typing changes nothing: one Save stores both fields and says so on the screen. Testing uses
     * what is in the field, so a key can be checked before it is kept.
     */
    private fun setUpOutsideData() {
        val omdb = OmdbKeyStore(this)
        val fanart = FanartKeyStore(this)
        binding.omdbKeyField.setText(omdb.key)
        binding.fanartKeyField.setText(fanart.key)

        binding.omdbKeyField.addTextChangedListener(clearedWhileTyping(binding.omdbTestResult))
        binding.fanartKeyField.addTextChangedListener(clearedWhileTyping(binding.fanartTestResult))

        binding.saveKeysButton.setOnClickListener {
            val omdbValue = binding.omdbKeyField.text.toString().trim()
            val fanartValue = binding.fanartKeyField.text.toString().trim()
            val changed = omdbValue != omdb.key || fanartValue != fanart.key
            omdb.key = omdbValue
            fanart.key = fanartValue
            if (changed) {
                // Every remembered answer was worked out with the old keys: they are all stale now.
                FanartClient.clearCache(this)
                binding.omdbTestResult.text = ""
                binding.fanartTestResult.text = ""
            }
            binding.keysSavedText.visibility = View.VISIBLE
            binding.keysSavedText.setText(R.string.settings_key_saved)
        }

        binding.omdbTestButton.setOnClickListener { checkKey(omdb = true) }
        binding.fanartTestButton.setOnClickListener { checkKey(omdb = false) }
    }

    /** Editing a field retires its old answer: what it said was about the old text. */
    private fun clearedWhileTyping(label: android.widget.TextView) =
        object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
            override fun afterTextChanged(s: android.text.Editable?) {
                label.text = ""
                binding.keysSavedText.visibility = View.GONE
            }
        }

    /** The Test button: one real call to the service with whatever is in the field right now. */
    private fun checkKey(omdb: Boolean) {
        val label = if (omdb) binding.omdbTestResult else binding.fanartTestResult
        val typed = if (omdb) {
            binding.omdbKeyField.text.toString().trim()
        } else {
            binding.fanartKeyField.text.toString().trim()
        }
        label.setText(R.string.settings_key_testing)
        lifecycleScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    if (omdb) OmdbClient(this@SettingsActivity).check(typed)
                    else FanartClient(this@SettingsActivity).check(typed)
                }.getOrDefault(KeyCheck.NO_ANSWER)
            }
            val stored = if (omdb) {
                OmdbKeyStore(this@SettingsActivity).key
            } else {
                FanartKeyStore(this@SettingsActivity).key
            }
            if (result == KeyCheck.OK && typed != stored) {
                // It works, but the app will not use it until it is kept.
                label.setText(R.string.settings_key_works_unsaved)
            } else {
                label.setText(labelFor(result))
            }
        }
    }

    private fun labelFor(result: KeyCheck): Int = when (result) {
        KeyCheck.OK -> R.string.settings_key_working
        KeyCheck.REJECTED -> R.string.settings_key_rejected
        KeyCheck.MISSING -> R.string.settings_key_missing
        KeyCheck.NO_ANSWER -> R.string.settings_key_no_answer
    }

    /** The last hero artwork attempt, in plain words, so a missing picture can be read off the phone. */
    private fun showArtworkTrace() {
        val line = ArtworkTrace.read(this)
        binding.artworkTrace.visibility = if (line.isBlank()) View.GONE else View.VISIBLE
        binding.artworkTrace.text = line
    }

    /** The Playback section: the engine, and the switches the player reads when it opens a stream. */
    private fun setUpPlayback() {
        playerSettings = PlayerSettings(this)
        binding.engineValue.text = engineLabel(playerSettings.engine)
        binding.engineRow.setOnClickListener { chooseEngine() }

        binding.switchAutoPlayNext.isChecked = playerSettings.autoPlayNext
        binding.switchAutoPlayNext.setOnCheckedChangeListener { _, checked ->
            playerSettings.autoPlayNext = checked
        }
        binding.switchPip.isChecked = playerSettings.pictureInPicture
        binding.switchPip.setOnCheckedChangeListener { _, checked ->
            playerSettings.pictureInPicture = checked
        }
        binding.switchPassthrough.isChecked = playerSettings.audioPassthrough
        binding.switchPassthrough.setOnCheckedChangeListener { _, checked ->
            playerSettings.audioPassthrough = checked
        }
        binding.switchHardware.isChecked = playerSettings.hardwareDecoding
        binding.switchHardware.setOnCheckedChangeListener { _, checked ->
            playerSettings.hardwareDecoding = checked
        }
        binding.switchHeroMotion.isChecked = playerSettings.heroMotion
        binding.switchHeroMotion.setOnCheckedChangeListener { _, checked ->
            playerSettings.heroMotion = checked
        }
        binding.switchOrientationLock.isChecked = playerSettings.orientationLock
        binding.switchOrientationLock.setOnCheckedChangeListener { _, checked ->
            playerSettings.orientationLock = checked
        }
        binding.switchSsa.isChecked = playerSettings.ssaSubtitles
        binding.switchSsa.setOnCheckedChangeListener { _, checked ->
            playerSettings.ssaSubtitles = checked
        }

        binding.seekValue.text = getString(R.string.seek_value, playerSettings.seekSeconds)
        binding.seekRow.setOnClickListener {
            val steps = listOf(5, 10, 15, 30)
            val index = steps.indexOf(playerSettings.seekSeconds).let { if (it < 0) 1 else it }
            val next = steps[(index + 1) % steps.size]
            playerSettings.seekSeconds = next
            binding.seekValue.text = getString(R.string.seek_value, next)
        }
    }

    /** The image and catalogue caches: how much they hold, and a way to drop them. */
    private fun setUpCache() {
        showCacheSize()
        binding.clearCacheRow.setOnClickListener {
            runCatching { cacheDir.listFiles()?.forEach { file -> file.deleteRecursively() } }
            runCatching { coil.Coil.imageLoader(this).diskCache?.clear() }
            showCacheSize()
        }
    }

    /**
     * The watch history, in the one place a control like this belongs: it empties what feeds
     * Recently watched and Continue watching, so it says that plainly before and after it runs.
     */
    private fun setUpHistory() {
        showHistoryCount()
        binding.clearHistoryRow.setOnClickListener { confirmClearHistory() }
    }

    private fun showHistoryCount() {
        val account = store.active()
        val count = account?.let { UserDataStore(this, it.id).recents().size } ?: 0
        binding.historyValue.text = if (count == 0) {
            getString(R.string.settings_history_empty)
        } else {
            getString(R.string.settings_history_count, count)
        }
    }

    private fun confirmClearHistory() {
        val account = store.active() ?: return
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.settings_clear_history_title)
            .setMessage(R.string.settings_clear_history_message)
            .setNegativeButton(R.string.cancel, null)
            .setPositiveButton(R.string.settings_clear_history_confirm) { _, _ ->
                UserDataStore(this, account.id).clearHistory()
                showHistoryCount()
                com.google.android.material.snackbar.Snackbar
                    .make(binding.root, R.string.settings_history_cleared, 2500)
                    .show()
            }
            .show()
    }

    private fun showCacheSize() {
        val bytes = cacheDir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
        binding.cacheValue.text = when {
            bytes <= 0L -> getString(R.string.settings_cache_empty)
            bytes < 1024L * 1024L -> String.format(Locale.US, "%d KB", bytes / 1024L)
            else -> String.format(Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0))
        }
    }

    /**
     * What the chart did the last time it was read, and a tap to read it now. The row on the home
     * screen says the same thing; this line is where it can be checked without hunting for the row.
     */
    private fun setUpChart() {
        showChartStatus()
        binding.chartRow.setOnClickListener { readChart() }
    }

    private fun showChartStatus() {
        val account = store.active()
        if (account == null) {
            binding.chartValue.text = getString(R.string.chart_never)
            return
        }
        val trends = TrendStore(this, account.id)
        val status = trends.status(isSeries = false)
        binding.chartValue.text = when (status.read) {
            TrendRead.NONE -> getString(R.string.chart_never)
            TrendRead.OK -> getString(
                R.string.chart_read,
                clock(status.at),
                trends.entries(isSeries = false).size
            )

            TrendRead.FAILED -> getString(
                R.string.chart_failed,
                clock(status.at),
                chartReason(this, status.reason) ?: getString(R.string.reason_data)
            )
        }
    }

    private fun clock(at: Long): String =
        if (at <= 0L) "" else SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(at))

    private fun readChart() {
        val account = store.active() ?: return
        val trends = TrendStore(this, account.id)
        binding.chartValue.text = getString(R.string.chart_reading)
        lifecycleScope.launch {
            val api = XtreamApi(account.server, account.username, account.password)
            for (isSeries in listOf(false, true)) {
                val result = TrendReader.read(api, isSeries)
                val entries = result.getOrNull()
                if (entries == null) {
                    val error = result.exceptionOrNull() ?: Exception(TrendReader.DATA)
                    trends.markFailed(isSeries, TrendReader.reason(error))
                } else {
                    trends.save(isSeries, entries)
                }
            }
            showChartStatus()
        }
    }

    private fun engineLabel(engine: String): String = getString(
        when (engine) {
            PlayerSettings.ENGINE_EXO -> R.string.engine_exo
            PlayerSettings.ENGINE_MPV -> R.string.engine_mpv
            else -> R.string.engine_auto
        }
    )

    private fun chooseEngine() {
        val values = arrayOf(
            PlayerSettings.ENGINE_AUTO,
            PlayerSettings.ENGINE_EXO,
            PlayerSettings.ENGINE_MPV
        )
        val labels = values.map { engineLabel(it) }.toTypedArray()
        val current = values.indexOf(playerSettings.engine).coerceAtLeast(0)
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.engine_label)
            .setSingleChoiceItems(labels, current) { dialog, which ->
                playerSettings.engine = values[which]
                binding.engineValue.text = labels[which]
                dialog.dismiss()
            }
            .show()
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
