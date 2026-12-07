package com.vignesh.applock.lock

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.text.InputType
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.GridLayout
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import com.vignesh.applock.R
import com.vignesh.applock.data.LockType

/**
 * Builds the PIN pad, pattern grid, or password box inside [root].
 * @param pinLength saved PIN length (auto-checks when reached). 0 = setup mode, shows an OK key.
 * @param bioAction if not null, a fingerprint button is shown.
 */
class InputPanel(
    private val ctx: Context,
    private val root: FrameLayout,
    val type: LockType,
    private val pinLength: Int,
    private val bioAction: (() -> Unit)?,
    private val onSubmit: (String) -> Unit
) {
    private val dp = ctx.resources.displayMetrics.density
    private val pin = StringBuilder()
    private var dots: TextView? = null
    private var pattern: PatternView? = null
    private var pwd: EditText? = null
    private val white = ContextCompat.getColor(ctx, R.color.lock_text)

    init {
        root.removeAllViews()
        when (type) {
            LockType.PATTERN -> buildPattern()
            LockType.PASSWORD -> buildPassword()
            else -> buildPin()
        }
    }

    fun clear() {
        pin.clear(); updateDots()
        pattern?.reset()
        pwd?.setText("")
    }

    fun showError() {
        root.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        root.animate().translationX(18 * dp).setDuration(50).withEndAction {
            root.animate().translationX(-18 * dp).setDuration(50).withEndAction {
                root.animate().translationX(0f).setDuration(50).start()
            }.start()
        }.start()
        pattern?.showError()
        pin.clear(); updateDots()
        pwd?.setText("")
    }

    // ---------------- PIN ----------------
    private fun buildPin() {
        val col = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
        }
        dots = TextView(ctx).apply {
            setTextColor(white)
            textSize = 26f
            letterSpacing = 0.35f
            gravity = Gravity.CENTER
            setPadding(0, (8 * dp).toInt(), 0, (20 * dp).toInt())
        }
        col.addView(dots, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        val grid = GridLayout(ctx).apply { columnCount = 3 }
        val keys = listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "LEFT", "0", "DEL")
        val size = (72 * dp).toInt()
        val margin = (10 * dp).toInt()
        for (k in keys) {
            val v: View = when (k) {
                "LEFT" -> when {
                    bioAction != null -> bioButton()
                    pinLength == 0 -> keyText("OK", 18f) { submitPin(force = true) }
                    else -> View(ctx)
                }
                "DEL" -> keyText("⌫", 22f) {
                    if (pin.isNotEmpty()) pin.deleteCharAt(pin.length - 1)
                    updateDots()
                }.also { it.setOnLongClickListener { pin.clear(); updateDots(); true } }
                else -> keyText(k, 26f) { press(k) }
            }
            grid.addView(v, GridLayout.LayoutParams().apply {
                width = size; height = size
                setMargins(margin, margin, margin, margin)
            })
        }
        col.addView(grid, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        root.addView(col, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER
        ))
        updateDots()
    }

    private fun keyText(label: String, size: Float, onClick: () -> Unit): TextView =
        TextView(ctx).apply {
            text = label
            textSize = size
            setTextColor(white)
            gravity = Gravity.CENTER
            setBackgroundResource(R.drawable.bg_key)
            isClickable = true
            isFocusable = true
            setOnClickListener {
                it.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                onClick()
            }
        }

    private fun bioButton(): View = ImageButton(ctx).apply {
        setImageResource(R.drawable.ic_fingerprint)
        setBackgroundResource(R.drawable.bg_key)
        imageTintList = ColorStateList.valueOf(Color.parseColor("#8C9EFF"))
        contentDescription = "Use fingerprint or face"
        setOnClickListener { bioAction?.invoke() }
    }

    private fun press(d: String) {
        val max = if (pinLength > 0) pinLength else 8
        if (pin.length >= max) return
        pin.append(d)
        updateDots()
        if (pinLength > 0 && pin.length == pinLength) {
            val s = pin.toString()
            root.postDelayed({ onSubmit(s) }, 90)
        }
    }

    private fun submitPin(force: Boolean) {
        if (force && pin.isNotEmpty()) onSubmit(pin.toString())
    }

    private fun updateDots() {
        val d = dots ?: return
        d.text = if (pinLength > 0) {
            "●".repeat(pin.length) + "○".repeat((pinLength - pin.length).coerceAtLeast(0))
        } else {
            if (pin.isEmpty()) "4 – 8 digits" else "●".repeat(pin.length)
        }
        d.textSize = if (pinLength == 0 && pin.isEmpty()) 16f else 26f
    }

    // ---------------- Pattern ----------------
    private fun buildPattern() {
        val col = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
        }
        pattern = PatternView(ctx).apply {
            onComplete = { seq -> onSubmit(seq.joinToString("-")) }
        }
        col.addView(pattern, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        if (bioAction != null) {
            col.addView(bioButton(), LinearLayout.LayoutParams((64 * dp).toInt(), (64 * dp).toInt()).apply {
                topMargin = (24 * dp).toInt()
            })
        }
        root.addView(col, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER
        ))
    }

    // ---------------- Password ----------------
    private fun buildPassword() {
        val col = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding((8 * dp).toInt(), (24 * dp).toInt(), (8 * dp).toInt(), 0)
        }
        pwd = EditText(ctx).apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            imeOptions = EditorInfo.IME_ACTION_DONE
            setTextColor(white)
            setHintTextColor(Color.parseColor("#6B7480"))
            hint = "Password"
            textSize = 18f
            isSingleLine = true
            backgroundTintList = ColorStateList.valueOf(Color.parseColor("#8C9EFF"))
            setOnEditorActionListener { _, action, _ ->
                if (action == EditorInfo.IME_ACTION_DONE) { submitPwd(); true } else false
            }
        }
        col.addView(pwd, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        val ok = Button(ctx).apply {
            text = if (pinLength == 0) "OK" else "Unlock"
            setOnClickListener { submitPwd() }
        }
        col.addView(ok, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            topMargin = (16 * dp).toInt()
        })
        if (bioAction != null) {
            col.addView(bioButton(), LinearLayout.LayoutParams((64 * dp).toInt(), (64 * dp).toInt()).apply {
                topMargin = (24 * dp).toInt()
            })
        }
        root.addView(col, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP
        ))
        pwd?.post {
            pwd?.requestFocus()
            ctx.getSystemService(InputMethodManager::class.java)?.showSoftInput(pwd, InputMethodManager.SHOW_IMPLICIT)
        }
    }

    private fun submitPwd() {
        val s = pwd?.text?.toString() ?: return
        if (s.isNotEmpty()) onSubmit(s)
    }

    fun hideKeyboard() {
        pwd?.let { ctx.getSystemService(InputMethodManager::class.java)?.hideSoftInputFromWindow(it.windowToken, 0) }
    }
}
