package com.vignesh.applock.ui

import android.content.Context
import android.graphics.Typeface
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.SwitchCompat
import com.vignesh.applock.LockEngine
import com.vignesh.applock.data.Prefs
import com.vignesh.applock.lock.LockActivity

/** Every AppLock screen extends this: it asks for your lock before showing anything. */
abstract class SecureActivity : AppCompatActivity() {

    override fun onStart() {
        super.onStart()
        LockEngine.expectReturnUntil = 0L
        if (Prefs.setupDone(this) && !LockEngine.selfUnlocked) {
            LockActivity.startSelf(this)
        }
    }

    /** Open a system settings page without AppLock locking itself while you're there. */
    fun openSystem(intent: android.content.Intent) {
        LockEngine.expectReturn()
        try {
            startActivity(intent)
        } catch (e: Exception) {
            LockEngine.expectReturnUntil = 0L
            android.widget.Toast.makeText(this, "Couldn't open that screen on this phone", android.widget.Toast.LENGTH_SHORT).show()
        }
    }
}

/** Tiny helper to build simple settings lists in code. */
class Rows(private val ctx: Context) {
    private val dp = ctx.resources.displayMetrics.density
    val list = LinearLayout(ctx).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(0, 0, 0, (32 * dp).toInt())
    }
    val scroll = ScrollView(ctx).apply { addView(list) }

    fun clear() = list.removeAllViews()

    fun header(text: String) {
        list.addView(TextView(ctx).apply {
            this.text = text
            setTypeface(typeface, Typeface.BOLD)
            textSize = 13f
            setTextColor(0xFF3D5AFE.toInt())
            setPadding((16 * dp).toInt(), (20 * dp).toInt(), (16 * dp).toInt(), (6 * dp).toInt())
        })
    }

    fun note(text: String) {
        list.addView(TextView(ctx).apply {
            this.text = text
            textSize = 13f
            alpha = 0.75f
            setPadding((16 * dp).toInt(), (4 * dp).toInt(), (16 * dp).toInt(), (8 * dp).toInt())
        })
    }

    fun row(
        title: String,
        summary: String? = null,
        checked: Boolean? = null,
        enabled: Boolean = true,
        onClick: (() -> Unit)? = null
    ): View {
        val row = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding((16 * dp).toInt(), (12 * dp).toInt(), (16 * dp).toInt(), (12 * dp).toInt())
            val tv = TypedValue()
            ctx.theme.resolveAttribute(android.R.attr.selectableItemBackground, tv, true)
            setBackgroundResource(tv.resourceId)
            isEnabled = enabled
            alpha = if (enabled) 1f else 0.45f
        }
        val texts = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        texts.addView(TextView(ctx).apply { text = title; textSize = 16f })
        if (summary != null) texts.addView(TextView(ctx).apply { text = summary; textSize = 13f; alpha = 0.7f })
        row.addView(texts, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        if (checked != null) {
            row.addView(SwitchCompat(ctx).apply {
                isChecked = checked
                isClickable = false
                isFocusable = false
            })
        }
        if (enabled && onClick != null) row.setOnClickListener { onClick() }
        list.addView(row)
        return row
    }
}
