package com.neurobot

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.Icon
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.abs

/** Floating menu: drag by the title, "—" minimizes it into a draggable circle. */
class OverlayService : Service() {

    companion object {
        @Volatile
        var running = false
        const val ACTION_STOP = "com.neurobot.STOP"
        const val EXTRA_LAUNCH = "launch"
    }

    private lateinit var wm: WindowManager
    private val handler = Handler(Looper.getMainLooper())
    private lateinit var panel: LinearLayout
    private lateinit var bubble: TextView
    private lateinit var status: TextView
    private lateinit var aiBtn: TextView
    private lateinit var agent: AiAgent
    private lateinit var plp: WindowManager.LayoutParams
    private lateinit var blp: WindowManager.LayoutParams
    private var pickView: FrameLayout? = null
    private var panelShown = false
    private var bubbleShown = false
    private var built = false
    private val lines = ArrayDeque<String>()
    private var tx = 360
    private var ty = 800

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        val dm = resources.displayMetrics
        tx = dm.widthPixels / 2
        ty = dm.heightPixels / 2
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        startFg()
        if (!built) {
            built = true
            buildUi()
            running = true
            log("> online // drag the title")
            if (intent?.getBooleanExtra(EXTRA_LAUNCH, false) == true) {
                handler.postDelayed({ launchGame() }, 700)
            }
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        running = false
        if (::agent.isInitialized) agent.stop()
        handler.removeCallbacksAndMessages(null)
        if (built) {
            endPick()
            removePanel()
            removeBubble()
        }
        super.onDestroy()
    }

    // ---------- foreground notification ----------
    private fun startFg() {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel("bot", "NEURO-BOT", NotificationManager.IMPORTANCE_LOW)
        )
        val stopIntent = PendingIntent.getService(
            this, 1,
            Intent(this, OverlayService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE
        )
        val stopAction = Notification.Action.Builder(
            Icon.createWithResource(this, android.R.drawable.ic_delete), "STOP", stopIntent
        ).build()
        val n = Notification.Builder(this, "bot")
            .setContentTitle("NEURO-BOT running")
            .setContentText("Tap STOP to close the menu")
            .setSmallIcon(android.R.drawable.ic_menu_manage)
            .addAction(stopAction)
            .build()
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(1, n)
        }
    }

    // ---------- helpers ----------
    private fun log(msg: String) {
        lines.addLast(msg)
        while (lines.size > 5) lines.removeFirst()
        status.text = lines.joinToString("\n")
    }

    private fun makeLp(w: Int, h: Int): WindowManager.LayoutParams {
        val p = WindowManager.LayoutParams(
            w, h,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        )
        p.gravity = Gravity.TOP or Gravity.LEFT
        return p
    }

    private fun row(vararg v: View): LinearLayout {
        val r = LinearLayout(this)
        r.orientation = LinearLayout.HORIZONTAL
        for (x in v) r.addView(x)
        return r
    }

    private fun attachDrag(
        handle: View, lp: WindowManager.LayoutParams, target: View, onTap: (() -> Unit)? = null
    ) {
        var sx = 0
        var sy = 0
        var dx = 0f
        var dy = 0f
        var moved = false
        handle.setOnTouchListener { _, e ->
            when (e.action) {
                MotionEvent.ACTION_DOWN -> {
                    sx = lp.x
                    sy = lp.y
                    dx = e.rawX
                    dy = e.rawY
                    moved = false
                }
                MotionEvent.ACTION_MOVE -> {
                    val mx = e.rawX - dx
                    val my = e.rawY - dy
                    if (abs(mx) > dp(6) || abs(my) > dp(6)) moved = true
                    if (moved) {
                        lp.x = (sx + mx).toInt()
                        lp.y = (sy + my).toInt()
                        wm.updateViewLayout(target, lp)
                    }
                }
                MotionEvent.ACTION_UP -> {
                    if (!moved) onTap?.invoke()
                }
            }
            true
        }
    }

    // ---------- add / remove views ----------
    private fun addPanel() {
        if (!panelShown) {
            wm.addView(panel, plp)
            panelShown = true
        }
    }

    private fun removePanel() {
        if (panelShown) {
            try { wm.removeView(panel) } catch (_: Exception) {}
            panelShown = false
        }
    }

    private fun addBubble() {
        if (!bubbleShown) {
            wm.addView(bubble, blp)
            bubbleShown = true
        }
    }

    private fun removeBubble() {
        if (bubbleShown) {
            try { wm.removeView(bubble) } catch (_: Exception) {}
            bubbleShown = false
        }
    }

    private fun minimize() {
        blp.x = plp.x
        blp.y = plp.y
        removePanel()
        addBubble()
    }

    private fun expand() {
        plp.x = blp.x
        plp.y = blp.y
        removeBubble()
        addPanel()
    }

    // ---------- pick a tap target ----------
    private fun endPick() {
        pickView?.let {
            try { wm.removeView(it) } catch (_: Exception) {}
        }
        pickView = null
    }

    private fun startPick() {
        if (pickView != null) return
        log("> PICK: tap any spot")
        val v = FrameLayout(this)
        v.setBackgroundColor(Color.parseColor("#22000000"))
        v.setOnTouchListener { _, e ->
            if (e.action == MotionEvent.ACTION_DOWN) {
                tx = e.rawX.toInt()
                ty = e.rawY.toInt()
                handler.post {
                    endPick()
                    log("> TARGET $tx,$ty")
                }
            }
            true
        }
        val p = WindowManager.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        )
        wm.addView(v, p)
        pickView = v
    }

    // ---------- actions ----------
    private fun launchGame() {
        val it = packageManager.getLaunchIntentForPackage(Config.GAME_PKG)
        if (it == null) {
            log("> ERR game not installed")
            return
        }
        it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        startActivity(it)
        log("> launching game")
    }

    private fun tapTest() {
        log("> tap $tx,$ty in 3s")
        handler.postDelayed({
            val ok = TapService.tap(tx.toFloat(), ty.toFloat()) { done ->
                handler.post { log(if (done) "> tapped" else "> tap cancelled") }
            }
            if (!ok) log("> ERR enable Tap Service first")
        }, 3000)
    }

    private fun setHidden(h: Boolean) {
        val vis = if (h) View.INVISIBLE else View.VISIBLE
        if (panelShown) panel.visibility = vis
        if (bubbleShown) bubble.visibility = vis
    }

    private fun aiIdle() {
        aiBtn.text = "AI \u25B6"
        aiBtn.setTextColor(Color.parseColor(C.PURPLE))
    }

    private fun toggleAi() {
        if (agent.isActive) {
            agent.stop()
            log("> AI stopping...")
        } else {
            aiBtn.text = "AI \u25A0"
            aiBtn.setTextColor(Color.parseColor(C.RED))
            log("> AI starting")
            agent.start()
        }
    }

    // ---------- build UI ----------
    private fun buildUi() {
        panel = LinearLayout(this)
        panel.orientation = LinearLayout.VERTICAL
        panel.background = box("#EE070B16", C.CYAN, 12)
        panel.setPadding(dp(8), dp(6), dp(8), dp(8))

        val head = LinearLayout(this)
        head.orientation = LinearLayout.HORIZONTAL
        head.gravity = Gravity.CENTER_VERTICAL

        val title = label("◢ NEURO-BOT ◣", C.CYAN, 13f, true)
        title.setPadding(dp(6), dp(6), dp(6), dp(6))
        title.layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        head.addView(title)

        val minBtn = label("—", C.CYAN, 16f, true)
        minBtn.setPadding(dp(10), dp(2), dp(10), dp(2))
        minBtn.background = box("#33000000", C.CYAN, 6)
        minBtn.setOnClickListener { minimize() }
        head.addView(minBtn)
        panel.addView(head)

        status = label("> booting...", C.GREEN, 10f)
        status.gravity = Gravity.START
        status.minWidth = dp(210)
        status.setPadding(dp(8), dp(4), dp(8), dp(6))
        status.background = box("#CC000000", "#1B5E20", 6)
        panel.addView(status)

        val launchBtn = neonButton("LAUNCH", C.CYAN) { launchGame() }
        val pickBtn = neonButton("PICK", C.MINT) { startPick() }
        val tapBtn = neonButton("TAP", C.YELLOW) { tapTest() }
        val killBtn = neonButton("KILL", C.RED) { stopSelf() }
        aiBtn = neonButton("AI \u25B6", C.PURPLE) { toggleAi() }
        agent = AiAgent(
            this,
            { m -> handler.post { log(m) } },
            { hide -> handler.post { setHidden(hide) } },
            { handler.post { aiIdle() } }
        )
        panel.addView(row(launchBtn, pickBtn))
        panel.addView(row(tapBtn, killBtn))
        panel.addView(row(aiBtn))

        bubble = label("◈", C.CYAN, 22f)
        val oval = GradientDrawable()
        oval.shape = GradientDrawable.OVAL
        oval.setColor(Color.parseColor("#EE070B16"))
        oval.setStroke(dp(2), Color.parseColor(C.CYAN))
        bubble.background = oval

        plp = makeLp(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        plp.x = dp(20)
        plp.y = dp(160)
        blp = makeLp(dp(54), dp(54))
        blp.x = plp.x
        blp.y = plp.y

        attachDrag(title, plp, panel)
        attachDrag(bubble, blp, bubble) { expand() }

        addPanel()
    }
}
