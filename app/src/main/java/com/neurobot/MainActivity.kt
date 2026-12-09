package com.neurobot

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.text.InputType
import android.widget.EditText
import android.widget.ScrollView
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView

class MainActivity : Activity() {

    private lateinit var sys: TextView
    private lateinit var startBtn: TextView
    private lateinit var keyField: EditText
    private lateinit var goalField: EditText
    private val handler = Handler(Looper.getMainLooper())

    private fun stepBtn(text: String, color: String, onClick: () -> Unit): TextView {
        val t = label(text, color, 13f, true)
        t.setPadding(dp(16), dp(11), dp(16), dp(11))
        t.background = box("#22000000", color, 22)
        val p = LinearLayout.LayoutParams(dp(250), ViewGroup.LayoutParams.WRAP_CONTENT)
        p.setMargins(0, dp(5), 0, dp(5))
        t.layoutParams = p
        t.setOnClickListener { onClick() }
        return t
    }

    private fun field(hint: String, value: String, secret: Boolean): EditText {
        val e = EditText(this)
        e.hint = hint
        e.setText(value)
        e.setTextColor(Color.parseColor(C.GREEN))
        e.setHintTextColor(Color.parseColor("#5C6B7A"))
        e.textSize = 12f
        e.typeface = Typeface.MONOSPACE
        e.background = box("#CC000000", "#134B55", 8)
        e.setPadding(dp(12), dp(10), dp(12), dp(10))
        e.inputType = if (secret) {
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        } else {
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
        }
        val p = LinearLayout.LayoutParams(dp(250), ViewGroup.LayoutParams.WRAP_CONTENT)
        p.setMargins(0, dp(5), 0, dp(5))
        e.layoutParams = p
        return e
    }

    private fun saveFields() {
        if (::keyField.isInitialized) {
            Prefs.save(this, keyField.text.toString(), goalField.text.toString())
        }
    }

    override fun onPause() {
        saveFields()
        super.onPause()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = Color.parseColor(C.BG)
        window.navigationBarColor = Color.parseColor(C.BG)

        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.gravity = Gravity.CENTER
        root.setBackgroundColor(Color.parseColor(C.BG))
        root.setPadding(dp(24), dp(24), dp(24), dp(24))

        val title = label("NEURO-BOT", C.CYAN, 34f, true)
        title.letterSpacing = 0.18f
        root.addView(title)
        root.addView(label("// AUTOPLAY CORE  v6 + AI  (no root)", C.GREEN, 12f))

        val line = label("━━━━━━━━━━━━━━━━━━━━", "#134B55", 12f)
        line.setPadding(0, dp(16), 0, dp(16))
        root.addView(line)

        sys = label("", C.GREEN, 12f)
        sys.gravity = Gravity.START
        sys.setPadding(dp(16), dp(12), dp(16), dp(12))
        sys.background = box("#CC000000", "#1B5E20", 8)
        root.addView(sys)

        val gap = TextView(this)
        gap.height = dp(14)
        root.addView(gap)

        root.addView(stepBtn("1  ALLOW OVERLAY", C.PURPLE) {
            startActivity(
                Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName"))
            )
        })
        root.addView(stepBtn("2  ENABLE TAP SERVICE", C.YELLOW) {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        })

        keyField = field("3  API key (Gemini or sk-ant-...)", Prefs.apiKey(this), true)
        goalField = field("Goal for the AI", Prefs.goal(this), false)
        root.addView(keyField)
        root.addView(goalField)

        startBtn = label("▶  START", C.CYAN, 20f, true)
        startBtn.setPadding(dp(20), dp(16), dp(20), dp(16))
        val sp = LinearLayout.LayoutParams(dp(250), ViewGroup.LayoutParams.WRAP_CONTENT)
        sp.setMargins(0, dp(22), 0, dp(14))
        startBtn.layoutParams = sp
        startBtn.setOnClickListener { onStartPressed() }
        root.addView(startBtn)

        root.addView(
            label(
                "START opens the game with the menu on top. Press AI \u25B6 in the menu to let the AI play.\n" +
                    "If step 2 is greyed out: App info > ⋮ > Allow restricted settings.",
                "#5C6B7A", 11f
            )
        )

        val scroll = ScrollView(this)
        scroll.isFillViewport = true
        scroll.setBackgroundColor(Color.parseColor(C.BG))
        scroll.addView(root)
        setContentView(scroll)

        if (Build.VERSION.SDK_INT >= 33) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        }
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    private fun onStartPressed() {
        saveFields()
        if (OverlayService.running) {
            startService(
                Intent(this, OverlayService::class.java).setAction(OverlayService.ACTION_STOP)
            )
        } else {
            if (!Settings.canDrawOverlays(this)) {
                startActivity(
                    Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName"))
                )
                return
            }
            val i = Intent(this, OverlayService::class.java)
            i.putExtra(OverlayService.EXTRA_LAUNCH, Config.AUTO_LAUNCH)
            startForegroundService(i)
        }
        handler.postDelayed({ refresh() }, 600)
    }

    private fun refresh() {
        val overlayOk = Settings.canDrawOverlays(this)
        val tapOk = TapService.instance != null
        val menuOn = OverlayService.running
        sys.text = "> OVERLAY : " + (if (overlayOk) "GRANTED" else "DENIED") +
            "\n> TAP SVC : " + (if (tapOk) "ON" else "OFF") +
            "\n> MENU    : " + (if (menuOn) "ONLINE" else "OFFLINE")
        if (menuOn) {
            startBtn.text = "■  STOP"
            startBtn.setTextColor(Color.parseColor(C.RED))
            startBtn.background = box("#1AFF1744", C.RED, 30)
        } else {
            startBtn.text = "▶  START"
            startBtn.setTextColor(Color.parseColor(C.CYAN))
            startBtn.background = box("#1A00E5FF", C.CYAN, 30)
        }
    }
}
