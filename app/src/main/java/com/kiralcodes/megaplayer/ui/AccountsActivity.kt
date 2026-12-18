package com.kiralcodes.megaplayer.ui

import android.graphics.Color
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageButton
import android.widget.TextView
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.card.MaterialCardView
import com.kiralcodes.megaplayer.R
import com.kiralcodes.megaplayer.data.Account
import com.kiralcodes.megaplayer.data.AccountStore
import com.kiralcodes.megaplayer.databinding.ActivityAccountsBinding
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * The accounts on this phone: a card each with the initial, the name, the account type and the
 * expiry, a gear to edit, and a dashed tile to add one. The active card is outlined.
 *
 * This screen is only ever opened from the profile menu; the app never starts here.
 */
class AccountsActivity : AppCompatActivity() {

    private lateinit var binding: ActivityAccountsBinding
    private lateinit var store: AccountStore
    private lateinit var adapter: AccountsAdapter

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT)
        )
        super.onCreate(savedInstanceState)
        store = AccountStore(this)
        binding = ActivityAccountsBinding.inflate(layoutInflater)
        setContentView(binding.root)
        binding.accountsRoot.applySystemBarInsets(includeTop = true, includeBottom = true)

        binding.backButton.setOnClickListener { finish() }
        adapter = AccountsAdapter(
            onCard = { account -> pick(account) },
            onGear = { account -> edit(account) },
            onAdd = { edit(null) }
        )
        binding.accountsRecycler.layoutManager = GridLayoutManager(this, 2)
        binding.accountsRecycler.adapter = adapter
    }

    override fun onResume() {
        super.onResume()
        if (::adapter.isInitialized) render()
    }

    private fun render() {
        val accounts = store.accounts()
        val activeId = store.active()?.id
        val entries = accounts.map { AccountsAdapter.Entry(it, it.id == activeId) } +
            AccountsAdapter.Entry(null, false)
        adapter.submit(entries)
    }

    private fun pick(account: Account) {
        if (store.active()?.id == account.id) return
        store.setActive(account.id)
        finish()
    }

    private fun edit(account: Account?) {
        AccountEditorDialog.show(this, account) { render() }
    }
}

/** Cards for the accounts, plus the dashed tile that adds one. */
class AccountsAdapter(
    private val onCard: (Account) -> Unit,
    private val onGear: (Account) -> Unit,
    private val onAdd: () -> Unit
) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {

    data class Entry(val account: Account?, val active: Boolean)

    private val items = ArrayList<Entry>()

    fun submit(entries: List<Entry>) {
        items.clear()
        items.addAll(entries)
        notifyDataSetChanged()
    }

    override fun getItemCount(): Int = items.size

    override fun getItemViewType(position: Int): Int =
        if (items[position].account == null) TYPE_ADD else TYPE_CARD

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val inflater = LayoutInflater.from(parent.context)
        return if (viewType == TYPE_ADD) {
            AddHolder(inflater.inflate(R.layout.item_account_add, parent, false))
        } else {
            CardHolder(inflater.inflate(R.layout.item_account_card, parent, false))
        }
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        val entry = items[position]
        if (holder is CardHolder && entry.account != null) {
            holder.bind(entry.account, entry.active)
        }
    }

    private inner class CardHolder(view: View) : RecyclerView.ViewHolder(view) {
        private val card: MaterialCardView = view.findViewById(R.id.card)
        private val initial: TextView = view.findViewById(R.id.initial)
        private val name: TextView = view.findViewById(R.id.accountName)
        private val type: TextView = view.findViewById(R.id.accountType)
        private val expiry: TextView = view.findViewById(R.id.accountExpiry)
        private val gear: ImageButton = view.findViewById(R.id.gear)

        fun bind(account: Account, active: Boolean) {
            initial.text = AccountStore.initial(account.label)
            name.text = account.label
            type.text = itemView.context.getString(R.string.xtream_codes)
            expiry.text = when {
                account.expiresAt == null || account.expiresAt <= 0L ->
                    itemView.context.getString(R.string.account_no_expiry)

                else -> itemView.context.getString(
                    R.string.account_expiry,
                    SimpleDateFormat("dd/MM/yyyy", Locale.US).format(Date(account.expiresAt * 1000L))
                )
            }
            card.strokeColor = itemView.context.getColor(if (active) R.color.accent else R.color.divider)
            card.strokeWidth = if (active) (2 * itemView.resources.displayMetrics.density).toInt() else 1
            card.setOnClickListener { onCard(account) }
            gear.setOnClickListener { onGear(account) }
        }
    }

    private inner class AddHolder(view: View) : RecyclerView.ViewHolder(view) {
        init {
            view.setOnClickListener { onAdd() }
        }
    }

    private companion object {
        const val TYPE_CARD = 0
        const val TYPE_ADD = 1
    }
}
