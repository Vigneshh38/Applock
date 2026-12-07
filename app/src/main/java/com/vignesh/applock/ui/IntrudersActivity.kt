package com.vignesh.applock.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Bundle
import android.view.LayoutInflater
import android.view.Menu
import android.view.MenuItem
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.vignesh.applock.LockEngine
import com.vignesh.applock.R
import com.vignesh.applock.lock.IntruderCamera
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Gallery of intruder photos. Tap to view big, long-press to delete. */
class IntrudersActivity : SecureActivity() {

    private var files: List<File> = emptyList()
    private lateinit var list: RecyclerView
    private lateinit var empty: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        title = "Intruder photos"
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        val root = android.widget.FrameLayout(this)
        list = RecyclerView(this).apply { layoutManager = GridLayoutManager(this@IntrudersActivity, 2) }
        empty = TextView(this).apply {
            text = "No intruders yet 🎉\nPhotos appear here when someone types a wrong code."
            gravity = android.view.Gravity.CENTER
            setPadding(48, 48, 48, 48)
        }
        root.addView(list)
        root.addView(empty)
        setContentView(root)
        list.adapter = Adapter()
    }

    override fun onSupportNavigateUp(): Boolean { finish(); return true }

    override fun onResume() {
        super.onResume()
        reload()
    }

    private fun reload() {
        files = (IntruderCamera.dir(this).listFiles()?.toList() ?: emptyList())
            .filter { it.name.endsWith(".jpg") }
            .sortedByDescending { it.lastModified() }
        empty.visibility = if (files.isEmpty()) android.view.View.VISIBLE else android.view.View.GONE
        list.adapter?.notifyDataSetChanged()
    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menu.add(0, 1, 0, "Delete all")
        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        if (item.itemId == 1) {
            MaterialAlertDialogBuilder(this)
                .setTitle("Delete all photos?")
                .setPositiveButton("Delete") { _, _ -> files.forEach { it.delete() }; reload() }
                .setNegativeButton("Cancel", null)
                .show()
            return true
        }
        return super.onOptionsItemSelected(item)
    }

    private fun caption(f: File): String {
        val parts = f.nameWithoutExtension.split("_", limit = 2)
        val time = parts.getOrNull(0)?.toLongOrNull()?.let {
            SimpleDateFormat("d MMM, h:mm a", Locale.getDefault()).format(Date(it))
        } ?: ""
        val pkg = parts.getOrNull(1) ?: ""
        val app = when (pkg) {
            LockEngine.GUARD -> "AppLock settings"
            packageName -> "AppLock"
            else -> try { packageManager.getApplicationInfo(pkg, 0).loadLabel(packageManager).toString() } catch (e: Exception) { pkg }
        }
        return "$app\n$time"
    }

    private fun load(f: File, maxSide: Int): Bitmap? {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(f.absolutePath, o)
        var sample = 1
        while (o.outWidth / sample > maxSide || o.outHeight / sample > maxSide) sample *= 2
        return BitmapFactory.decodeFile(f.absolutePath, BitmapFactory.Options().apply { inSampleSize = sample })
    }

    inner class Adapter : RecyclerView.Adapter<Adapter.VH>() {
        inner class VH(v: android.view.View) : RecyclerView.ViewHolder(v) {
            val photo: ImageView = v.findViewById(R.id.photo)
            val caption: TextView = v.findViewById(R.id.caption)
        }

        override fun onCreateViewHolder(p: ViewGroup, t: Int) =
            VH(LayoutInflater.from(p.context).inflate(R.layout.item_intruder, p, false))

        override fun getItemCount() = files.size

        override fun onBindViewHolder(h: VH, pos: Int) {
            val f = files[pos]
            h.photo.setImageBitmap(load(f, 400))
            h.caption.text = caption(f)
            h.itemView.setOnClickListener {
                val iv = ImageView(this@IntrudersActivity).apply {
                    adjustViewBounds = true
                    setImageBitmap(load(f, 1400))
                }
                MaterialAlertDialogBuilder(this@IntrudersActivity)
                    .setTitle(caption(f).replace("\n", " · "))
                    .setView(iv)
                    .setPositiveButton("Close", null)
                    .setNegativeButton("Delete") { _, _ -> f.delete(); reload() }
                    .show()
            }
            h.itemView.setOnLongClickListener {
                MaterialAlertDialogBuilder(this@IntrudersActivity)
                    .setTitle("Delete this photo?")
                    .setPositiveButton("Delete") { _, _ -> f.delete(); reload() }
                    .setNegativeButton("Cancel", null)
                    .show()
                true
            }
        }
    }
}
