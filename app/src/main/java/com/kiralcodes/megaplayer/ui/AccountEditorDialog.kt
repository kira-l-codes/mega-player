package com.kiralcodes.megaplayer.ui

import android.content.DialogInterface
import android.view.View
import android.widget.EditText
import android.widget.ProgressBar
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.kiralcodes.megaplayer.R
import com.kiralcodes.megaplayer.data.Account
import com.kiralcodes.megaplayer.data.AccountStore
import com.kiralcodes.megaplayer.data.CatalogueStore
import com.kiralcodes.megaplayer.data.UserDataStore
import com.kiralcodes.megaplayer.data.XtreamApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Add or edit one account. Nothing is saved until the server accepts the login, so a card on this
 * screen always points at a subscription that really works.
 */
object AccountEditorDialog {

    fun show(activity: AppCompatActivity, account: Account?, onSaved: () -> Unit) {
        val view = activity.layoutInflater.inflate(R.layout.dialog_account, null)
        val title: TextView = view.findViewById(R.id.dialogTitle)
        val nameInput: EditText = view.findViewById(R.id.nameInput)
        val serverInput: EditText = view.findViewById(R.id.serverInput)
        val usernameInput: EditText = view.findViewById(R.id.usernameInput)
        val passwordInput: EditText = view.findViewById(R.id.passwordInput)
        val errorText: TextView = view.findViewById(R.id.errorText)
        val progress: ProgressBar = view.findViewById(R.id.progress)
        val deleteButton: TextView = view.findViewById(R.id.deleteButton)
        val testButton: android.widget.Button = view.findViewById(R.id.testButton)
        val testResult: View = view.findViewById(R.id.testResult)
        val testTitle: TextView = view.findViewById(R.id.testTitle)
        val testDetail: TextView = view.findViewById(R.id.testDetail)

        title.text = activity.getString(
            if (account == null) R.string.add_account else R.string.edit_account
        )
        if (account != null) {
            nameInput.setText(account.label)
            serverInput.setText(account.server)
            usernameInput.setText(account.username)
            passwordInput.setText(account.password)
            deleteButton.visibility = View.VISIBLE
        }

        val dialog = MaterialAlertDialogBuilder(activity)
            .setView(view)
            .setNegativeButton(R.string.cancel, null)
            .setPositiveButton(R.string.save, null)
            .create()

        var working = false

        testButton.setOnClickListener {
            val server = serverInput.text?.toString()?.trim().orEmpty()
            val username = usernameInput.text?.toString()?.trim().orEmpty()
            val password = passwordInput.text?.toString().orEmpty()
            if (server.isEmpty() || username.isEmpty() || password.isEmpty()) {
                errorText.text = activity.getString(R.string.login_missing_fields)
                errorText.visibility = View.VISIBLE
                return@setOnClickListener
            }
            errorText.visibility = View.GONE
            testResult.visibility = View.GONE
            progress.visibility = View.VISIBLE
            activity.lifecycleScope.launch {
                val info = withContext(Dispatchers.IO) {
                    runCatching { XtreamApi(server, username, password).authenticate() }.getOrNull()
                }
                progress.visibility = View.GONE
                if (info == null) {
                    errorText.text = activity.getString(R.string.login_failed)
                    errorText.visibility = View.VISIBLE
                    return@launch
                }
                testTitle.text = activity.getString(R.string.connected)
                testDetail.text = if (info.expiresAt == null || info.expiresAt <= 0L) {
                    activity.getString(R.string.connected_no_expiry, info.username)
                } else {
                    activity.getString(
                        R.string.connected_detail,
                        info.username,
                        java.text.SimpleDateFormat("d MMM yyyy", java.util.Locale.US)
                            .format(java.util.Date(info.expiresAt * 1000L))
                    )
                }
                testResult.visibility = View.VISIBLE
            }
        }

        fun setWorking(value: Boolean) {
            working = value
            progress.visibility = if (value) View.VISIBLE else View.GONE
            dialog.getButton(DialogInterface.BUTTON_POSITIVE).isEnabled = !value
            if (value) errorText.visibility = View.GONE
        }

        fun save() {
            if (working) return
            val server = serverInput.text?.toString()?.trim().orEmpty()
            val username = usernameInput.text?.toString()?.trim().orEmpty()
            val password = passwordInput.text?.toString().orEmpty()
            val label = nameInput.text?.toString()?.trim().orEmpty().ifBlank { username }
            if (server.isEmpty() || username.isEmpty() || password.isEmpty()) {
                errorText.text = activity.getString(R.string.login_missing_fields)
                errorText.visibility = View.VISIBLE
                return
            }
            setWorking(true)
            activity.lifecycleScope.launch {
                val result = withContext(Dispatchers.IO) {
                    runCatching { XtreamApi(server, username, password).authenticate() }
                }
                setWorking(false)
                result.onSuccess { info ->
                    val fresh = Account(
                        id = AccountStore.idFor(server, username),
                        server = server,
                        username = username,
                        password = password,
                        label = label,
                        expiresAt = info.expiresAt,
                        addedAt = account?.addedAt ?: System.currentTimeMillis()
                    )
                    val store = AccountStore(activity)
                    if (account != null && account.id != fresh.id) {
                        store.remove(account.id)
                        val catalogue = CatalogueStore(activity)
                        catalogue.clear(catalogue.accountKey(account.server, account.username))
                        UserDataStore(activity, account.id).clear()
                    }
                    store.save(fresh)
                    if (account == null) store.setActive(fresh.id)
                    dialog.dismiss()
                    onSaved()
                }.onFailure {
                    errorText.text = activity.getString(R.string.test_failed)
                    errorText.visibility = View.VISIBLE
                }
            }
        }

        deleteButton.setOnClickListener {
            if (account == null) return@setOnClickListener
            MaterialAlertDialogBuilder(activity)
                .setTitle(R.string.delete_account_title)
                .setMessage(activity.getString(R.string.delete_account_message, account.label))
                .setPositiveButton(R.string.remove) { _, _ ->
                    val store = AccountStore(activity)
                    store.remove(account.id)
                    val catalogue = CatalogueStore(activity)
                    catalogue.clear(catalogue.accountKey(account.server, account.username))
                    UserDataStore(activity, account.id).clear()
                    dialog.dismiss()
                    onSaved()
                }
                .setNegativeButton(R.string.cancel, null)
                .show()
        }

        dialog.setOnShowListener {
            dialog.getButton(DialogInterface.BUTTON_POSITIVE).setOnClickListener { save() }
        }
        dialog.show()
    }
}
