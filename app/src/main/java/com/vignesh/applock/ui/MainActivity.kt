package com.vignesh.applock.ui

import android.content.Intent
import android.graphics.drawable.Drawable
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.ImageView
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.widget.SwitchCompat
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.vignesh.applock.LockEngine
import com.vignesh.applock.R
import com.vignesh.applock.data.AppConfig
import com.vignesh.applock.data.LockType
import com.vignesh.applock.data.Prefs
import com.vignesh.applock.service.GuardService
import com.vignesh.applock.service.NewAppChecker
import com.vignesh.applock.service.Perms

class MainActivity : SecureActivity() {

    data class AppItem(val pkg: String, val label: String, val icon: Drawable?)

    private var all: List<AppItem> = emptyList()
    private var shown: List<AppItem> = emptyList()
    private lateinit var adapter: Adapter
    private lateinit var search: EditText

    private val firstSetup = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        if (r.resultCode == RESULT_OK) {
            Prefs.setSetupDone(this, true)
            LockEngine.selfUnlocked = true
            NewAppChecker.check(this)
            startActivity(Intent(this, PermissionsActivity::class.java).putExtra(PermissionsActivity.EXTRA_FIRST, true))
        } else {
            finish()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        search = findViewById(R.id.search)
        adapter = Adapter()
        findViewById<RecyclerView>(R.id.list).apply {
            layoutManager = LinearLayoutManager(this@MainActivity)
            adapter = this@MainActivity.adapter
        }
        search.addTextChangedListener(object : TextWatcher {
            override fun afterTextChanged(s: Editable?) = filter()
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
        })
        findViewById<View>(R.id.statusCard).setOnClickListener {
            startActivity(Intent(this, PermissionsActivity::class.java))
        }

        if (!Prefs.setupDone(this)) {
            firstSetup.launch(
                Intent(this, CredentialSetupActivity::class.java)
                    .putExtra(CredentialSetupActivity.EXTRA_TYPE, LockType.PIN.name)
                    .putExtra(CredentialSetupActivity.EXTRA_MASTER, true)
                    .putExtra(CredentialSetupActivity.EXTRA_TITLE, "Welcome! Create your main PIN")
            )
        }
        loadApps()
    }

    override fun onResume() {
        super.onResume()
        if (Prefs.setupDone(this)) GuardService.start(this)
        updateStatus()
        sortAndFilter()
    }

    private fun updateStatus() {
        val title = findViewById<TextView>(R.id.statusTitle)
        val text = findViewById<TextView>(R.id.statusText)
        val card = findViewById<View>(R.id.statusCard)
        val acc = Perms.accessibility(this)
        val usage = Perms.usageAccess(this)
        val overlay = Perms.overlay(this)
        val count = Prefs.apps(this).size
        if (acc || (usage && overlay)) {
            title.text = "🔒 Protection is ON"
            val missing = listOf(
                "battery" to Perms.battery(this),
                "display over apps" to overlay,
                "usage access" to usage
            ).filter { !it.second }.map { it.first }
            text.text = "$count app${if (count == 1) "" else "s"} locked." +
                if (missing.isNotEmpty()) " Tap to finish setup: ${missing.joinToString()}." else " Everything is set."
            card.setBackgroundColor(0x1A2E7D32)
        } else {
            title.text = "⚠️ Protection is OFF"
            text.text = "Tap here and turn on Accessibility for AppLock. Without it, apps won't lock."
            card.setBackgroundColor(0x33E65100)
        }
    }

    private fun loadApps() {
        Thread {
            val pm = packageManager
            val i = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            val items = pm.queryIntentActivities(i, 0)
                .map { it.activityInfo.applicationInfo }
                .distinctBy { it.packageName }
                .filter { it.packageName != packageName }
                .map { ai ->
                    AppItem(ai.packageName, ai.loadLabel(pm).toString(), try { ai.loadIcon(pm) } catch (e: Exception) { null })
                }
            runOnUiThread {
                all = items
                findViewById<View>(R.id.loading).visibility = View.GONE
                sortAndFilter()
            }
        }.start()
    }

    private fun sortAndFilter() {
        val locked = Prefs.apps(this)
        all = all.sortedWith(compareBy<AppItem> { it.pkg !in locked }.thenBy { it.label.lowercase() })
        filter()
    }

    private fun filter() {
        val q = search.text.toString().trim().lowercase()
        shown = if (q.isEmpty()) all else all.filter { it.label.lowercase().contains(q) || it.pkg.contains(q) }
        adapter.notifyDataSetChanged()
    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menu.add(0, 1, 0, "Settings").setShowAsAction(MenuItem.SHOW_AS_ACTION_IF_ROOM)
        menu.add(0, 2, 1, "Intruder photos")
        menu.add(0, 3, 2, "Permissions & battery")
        menu.add(0, 4, 3, "Lock all apps")
        menu.add(0, 5, 4, "Unlock all apps")
        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        when (item.itemId) {
            1 -> startActivity(Intent(this, SettingsActivity::class.java))
            2 -> startActivity(Intent(this, IntrudersActivity::class.java))
            3 -> startActivity(Intent(this, PermissionsActivity::class.java))
            4 -> {
                val t = Prefs.defaultType(this)
                all.forEach { if (Prefs.appConfig(this, it.pkg) == null) Prefs.saveApp(this, AppConfig(it.pkg, t)) }
                sortAndFilter(); GuardService.start(this)
            }
            5 -> {
                com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
                    .setTitle("Remove all locks?")
                    .setMessage("Every app will open without a lock.")
                    .setPositiveButton("Remove") { _, _ ->
                        Prefs.apps(this).keys.toList().forEach { Prefs.removeApp(this, it) }
                        sortAndFilter(); GuardService.start(this)
                    }
                    .setNegativeButton("Cancel", null)
                    .show()
            }
            else -> return super.onOptionsItemSelected(item)
        }
        return true
    }

    inner class Adapter : RecyclerView.Adapter<Adapter.VH>() {
        inner class VH(v: View) : RecyclerView.ViewHolder(v) {
            val icon: ImageView = v.findViewById(R.id.icon)
            val name: TextView = v.findViewById(R.id.name)
            val detail: TextView = v.findViewById(R.id.detail)
            val toggle: SwitchCompat = v.findViewById(R.id.toggle)
        }

        override fun onCreateViewHolder(p: ViewGroup, t: Int) =
            VH(LayoutInflater.from(p.context).inflate(R.layout.item_app, p, false))

        override fun getItemCount() = shown.size

        override fun onBindViewHolder(h: VH, pos: Int) {
            val item = shown[pos]
            val cfg = Prefs.appConfig(this@MainActivity, item.pkg)
            h.icon.setImageDrawable(item.icon)
            h.name.text = item.label
            h.detail.text = if (cfg == null) "Not locked" else buildString {
                append("🔒 ").append(cfg.type.label)
                if (cfg.custom != null) append(" · own code")
                if (cfg.fakeCrash) append(" · fake crash")
            }
            h.detail.setTextColor(
                if (cfg == null) 0xFF888888.toInt() else ContextCompat.getColor(this@MainActivity, R.color.brand)
            )
            h.toggle.setOnCheckedChangeListener(null)
            h.toggle.isChecked = cfg != null
            h.toggle.setOnCheckedChangeListener { _, on ->
                if (on) Prefs.saveApp(this@MainActivity, AppConfig(item.pkg, Prefs.defaultType(this@MainActivity)))
                else Prefs.removeApp(this@MainActivity, item.pkg)
                GuardService.start(this@MainActivity)
                h.itemView.post {
                    val p = h.bindingAdapterPosition
                    if (p != RecyclerView.NO_POSITION) notifyItemChanged(p)
                }
            }
            h.itemView.setOnClickListener {
                startActivity(Intent(this@MainActivity, AppConfigActivity::class.java).putExtra(AppConfigActivity.EXTRA_PKG, item.pkg))
            }
        }
    }
}
