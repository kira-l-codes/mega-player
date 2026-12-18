package com.kiralcodes.megaplayer.ui

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.view.inputmethod.EditorInfo
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.kiralcodes.megaplayer.R
import com.kiralcodes.megaplayer.data.Account
import com.kiralcodes.megaplayer.data.AccountInfo
import com.kiralcodes.megaplayer.data.AccountStore
import com.kiralcodes.megaplayer.data.XtreamApi
import com.kiralcodes.megaplayer.databinding.ActivityLoginBinding
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** First run, or the last account was removed. Signs in and keeps the account on the phone. */
class LoginActivity : AppCompatActivity() {

    private lateinit var binding: ActivityLoginBinding
    private lateinit var store: AccountStore
    private var loading = false

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )
        super.onCreate(savedInstanceState)
        store = AccountStore(this)
        if (store.isLoggedIn && intent.getBooleanExtra(EXTRA_SIGNED_OUT, false).not()) {
            openMain()
            return
        }
        binding = ActivityLoginBinding.inflate(layoutInflater)
        setContentView(binding.root)
        binding.root.applySystemBarInsets(includeTop = true, includeBottom = true)

        store.accounts().firstOrNull()?.let {
            binding.serverInput.setText(it.server)
            binding.usernameInput.setText(it.username)
        }

        binding.connectButton.setOnClickListener { connect() }
        binding.passwordInput.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_DONE) {
                connect()
                true
            } else {
                false
            }
        }

        if (intent.getBooleanExtra(EXTRA_SIGNED_OUT, false)) {
            showError(getString(R.string.login_failed))
        }
    }

    private fun connect() {
        if (loading) return
        val server = binding.serverInput.text?.toString()?.trim().orEmpty()
        val username = binding.usernameInput.text?.toString()?.trim().orEmpty()
        val password = binding.passwordInput.text?.toString().orEmpty()

        if (server.isEmpty() || username.isEmpty() || password.isEmpty()) {
            showError(getString(R.string.login_missing_fields))
            return
        }

        setLoading(true)
        lifecycleScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching { XtreamApi(server, username, password).authenticate() }
            }
            setLoading(false)
            result.onSuccess { account -> onSignedIn(server, username, password, account) }
                .onFailure { showError(getString(R.string.login_failed)) }
        }
    }

    private fun onSignedIn(server: String, username: String, password: String, info: AccountInfo) {
        val expires = info.expiresAt
        if (expires != null && expires > 0 && expires * 1000L < System.currentTimeMillis()) {
            showError(getString(R.string.login_expired))
            return
        }
        val id = AccountStore.idFor(server, username)
        val existing = store.accounts().firstOrNull { it.id == id }
        store.save(
            Account(
                id = id,
                server = server,
                username = username,
                password = password,
                label = existing?.label ?: username,
                expiresAt = expires,
                addedAt = existing?.addedAt ?: System.currentTimeMillis()
            )
        )
        store.setActive(id)
        openMain()
    }

    private fun setLoading(value: Boolean) {
        loading = value
        binding.progress.visibility = if (value) View.VISIBLE else View.GONE
        binding.connectButton.isEnabled = !value
        binding.connectButton.text =
            getString(if (value) R.string.connecting else R.string.connect)
        if (value) binding.errorText.visibility = View.GONE
    }

    private fun showError(message: String) {
        binding.errorText.text = message
        binding.errorText.visibility = View.VISIBLE
    }

    private fun openMain() {
        startActivity(Intent(this, MainActivity::class.java))
        finish()
    }

    companion object {
        const val EXTRA_SIGNED_OUT = "signed_out"
    }
}
