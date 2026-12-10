package com.example.simpledialer

import android.app.Activity
import android.app.role.RoleManager
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.Ringtone
import android.media.RingtoneManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.telecom.Call
import android.telecom.CallAudioState
import android.telecom.InCallService
import android.telecom.VideoProfile
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView

fun Activity.requestDialerRole() {
    val rm = getSystemService(RoleManager::class.java)
    if (!rm.isRoleHeld(RoleManager.ROLE_DIALER))
        startActivityForResult(rm.createRequestRoleIntent(RoleManager.ROLE_DIALER), 1)
}

object CallManager {
    var call: Call? = null
    var service: InCallService? = null
    var onChange: (() -> Unit)? = null
    private val cb = object : Call.Callback() {
        override fun onStateChanged(c: Call, s: Int) { onChange?.invoke() }
    }
    fun set(c: Call?) {
        call?.unregisterCallback(cb); call = c; c?.registerCallback(cb); onChange?.invoke()
    }
}

class MyInCallService : InCallService() {
    private var ringtone: Ringtone? = null

    private val ringCb = object : Call.Callback() {
        override fun onStateChanged(c: Call, s: Int) { if (s != Call.STATE_RINGING) stopRing() }
    }

    private fun startRing() {
        try {
            val am = getSystemService(AudioManager::class.java)
            if (am.ringerMode != AudioManager.RINGER_MODE_NORMAL) return
            stopRing()
            val r = RingtoneManager.getRingtone(this, RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE))
                ?: return
            r.audioAttributes = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
            if (android.os.Build.VERSION.SDK_INT >= 28) r.isLooping = true
            r.play()
            ringtone = r
        } catch (e: Exception) { }
    }

    private fun stopRing() {
        try { ringtone?.stop() } catch (e: Exception) { }
        ringtone = null
    }

    override fun onCreate() { super.onCreate(); CallManager.service = this }

    override fun onCallAdded(call: Call) {
        CallManager.set(call)
        if (call.state == Call.STATE_RINGING) {
            call.registerCallback(ringCb)
            startRing()
        }
        startActivity(Intent(this, InCallActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    override fun onCallRemoved(call: Call) {
        call.unregisterCallback(ringCb)
        stopRing()
        CallManager.set(null)
    }

    override fun onDestroy() { stopRing(); super.onDestroy() }
}

class InCallActivity : Activity() {
    private val h = Handler(Looper.getMainLooper())
    private lateinit var nameT: TextView
    private lateinit var numT: TextView
    private lateinit var statusT: TextView
    private lateinit var avatar: TextView
    private lateinit var ringRow: LinearLayout
    private lateinit var ctrlRow: LinearLayout
    private lateinit var muteB: TextView
    private lateinit var spkB: TextView
    private lateinit var holdB: TextView
    private var secs = 0
    private var muted = false
    private var speaker = false
    private var hold = false
    private var closing = false

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun circle(label: String, size: Int, color: Int, click: () -> Unit) = TextView(this).apply {
        text = label; textSize = 24f; gravity = Gravity.CENTER; setTextColor(Color.WHITE)
        background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(color) }
        layoutParams = LinearLayout.LayoutParams(dp(size), dp(size)).apply { setMargins(dp(14), 0, dp(14), 0) }
        setOnClickListener { click() }
    }

    private fun tint(v: TextView, on: Boolean) {
        (v.background as GradientDrawable).setColor(if (on) Color.WHITE else 0x33FFFFFF)
        v.setTextColor(if (on) Color.BLACK else Color.WHITE)
    }

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        setShowWhenLocked(true); setTurnScreenOn(true)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(24), dp(80), dp(24), dp(48))
            background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(0xFF1B1F3B.toInt(), 0xFF0B0D1A.toInt()))
        }
        avatar = TextView(this).apply {
            textSize = 52f; typeface = Typeface.DEFAULT_BOLD; gravity = Gravity.CENTER; setTextColor(Color.WHITE)
            background = GradientDrawable(GradientDrawable.Orientation.TL_BR,
                intArrayOf(0xFF6C63FF.toInt(), 0xFF00C9A7.toInt())).apply { shape = GradientDrawable.OVAL }
            layoutParams = LinearLayout.LayoutParams(dp(130), dp(130))
        }
        nameT = TextView(this).apply {
            textSize = 30f; setTextColor(Color.WHITE); gravity = Gravity.CENTER
            setPadding(0, dp(24), 0, 0)
        }
        numT = TextView(this).apply { textSize = 15f; setTextColor(0x99FFFFFF.toInt()); gravity = Gravity.CENTER }
        statusT = TextView(this).apply {
            textSize = 18f; setTextColor(0xFF8AF0D6.toInt()); gravity = Gravity.CENTER
            setPadding(0, dp(10), 0, 0)
        }
        val spacer = View(this).apply { layoutParams = LinearLayout.LayoutParams(1, 0, 1f) }

        ringRow = LinearLayout(this).apply { gravity = Gravity.CENTER }
        ringRow.addView(circle("✖", 76, 0xFFE53935.toInt()) { CallManager.call?.reject(false, null) })
        ringRow.addView(circle("✆", 76, 0xFF2ECC71.toInt()) { CallManager.call?.answer(VideoProfile.STATE_AUDIO_ONLY) })

        ctrlRow = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER }
        val row = LinearLayout(this).apply { gravity = Gravity.CENTER }
        muteB = circle("🎤", 64, 0x33FFFFFF) {
            muted = !muted
            CallManager.service?.setMuted(muted)
            tint(muteB, muted)
        }
        spkB = circle("🔊", 64, 0x33FFFFFF) {
            speaker = !speaker
            CallManager.service?.setAudioRoute(
                if (speaker) CallAudioState.ROUTE_SPEAKER else CallAudioState.ROUTE_EARPIECE)
            tint(spkB, speaker)
        }
        holdB = circle("⏸", 64, 0x33FFFFFF) {
            hold = !hold
            if (hold) CallManager.call?.hold() else CallManager.call?.unhold()
            tint(holdB, hold)
        }
        row.addView(muteB); row.addView(spkB); row.addView(holdB)
        val end = circle("✖", 76, 0xFFE53935.toInt()) { CallManager.call?.disconnect() }
        (end.layoutParams as LinearLayout.LayoutParams).topMargin = dp(36)
        ctrlRow.addView(row); ctrlRow.addView(end)

        listOf(avatar, nameT, numT, statusT, spacer, ringRow, ctrlRow).forEach {
            root.addView(it, if (it.layoutParams == null) ViewGroup.LayoutParams(-2, -2) else it.layoutParams)
        }
        setContentView(root)
    }

    private val ticker = object : Runnable {
        override fun run() {
            if (CallManager.call?.state == Call.STATE_ACTIVE) { secs++; refresh() }
            h.postDelayed(this, 1000)
        }
    }

    private fun refresh() {
        val c = CallManager.call
        if (c == null || c.state == Call.STATE_DISCONNECTED) {
            statusT.text = "Chiamata terminata"
            if (!closing) { closing = true; h.postDelayed({ finish() }, 700) }
            return
        }
        val num = c.details.handle?.schemeSpecificPart ?: "Sconosciuto"
        val name = c.details.callerDisplayName?.takeIf { it.isNotBlank() } ?: num
        nameT.text = name; numT.text = if (name != num) num else ""
        avatar.text = name.take(1).uppercase()
        statusT.text = when (c.state) {
            Call.STATE_RINGING -> "Chiamata in arrivo"
            Call.STATE_HOLDING -> "In attesa"
            Call.STATE_ACTIVE -> "%02d:%02d".format(secs / 60, secs % 60)
            else -> "Chiamata in corso…"
        }
        val ringing = c.state == Call.STATE_RINGING
        ringRow.visibility = if (ringing) View.VISIBLE else View.GONE
        ctrlRow.visibility = if (ringing) View.GONE else View.VISIBLE
    }

    override fun onResume() {
        super.onResume()
        CallManager.onChange = { runOnUiThread { refresh() } }
        refresh(); h.post(ticker)
    }

    override fun onPause() {
        super.onPause()
        h.removeCallbacks(ticker)
        CallManager.onChange = null
    }
}
