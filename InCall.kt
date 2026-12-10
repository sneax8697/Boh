package com.example.simpledialer

import android.app.Activity
import android.app.role.RoleManager
import android.content.Intent
import android.content.res.Configuration
import android.graphics.*
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.Ringtone
import android.media.RingtoneManager
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.VibrationEffect
import android.os.Vibrator
import android.provider.ContactsContract.PhoneLookup
import android.telecom.Call
import android.telecom.CallAudioState
import android.telecom.InCallService
import android.telecom.VideoProfile
import android.view.Gravity
import android.view.View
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
        override fun onStateChanged(c: Call, s: Int) { if (s != Call.STATE_RINGING) stopRing(); proximity() }
    }

    private val prox by lazy {
        getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK, "dialer:prox")
    }

    // schermo spento vicino all'orecchio, tranne in vivavoce
    private fun proximity() {
        try {
            val talking = calls.any { it.state == Call.STATE_CONNECTING || it.state == Call.STATE_DIALING ||
                it.state == Call.STATE_ACTIVE }
            val need = talking && callAudioState?.route != CallAudioState.ROUTE_SPEAKER
            if (need && !prox.isHeld) prox.acquire()
            else if (!need && prox.isHeld) prox.release()
        } catch (e: Exception) { }
    }

    override fun onCallAudioStateChanged(audioState: CallAudioState?) { proximity() }

    override fun onSilenceRinger() { stopRing() }

    private fun startRing() {
        try {
            val am = getSystemService(AudioManager::class.java)
            stopRing()
            if (am.ringerMode == AudioManager.RINGER_MODE_SILENT) return
            val attrs = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
            getSystemService(Vibrator::class.java)
                .vibrate(VibrationEffect.createWaveform(longArrayOf(0, 1000, 1000), 0), attrs)
            if (am.ringerMode != AudioManager.RINGER_MODE_NORMAL) return
            val r = RingtoneManager.getRingtone(this, RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE))
                ?: return
            r.audioAttributes = attrs
            if (android.os.Build.VERSION.SDK_INT >= 28) r.isLooping = true
            r.play()
            ringtone = r
        } catch (e: Exception) { }
    }

    private fun stopRing() {
        try { ringtone?.stop() } catch (e: Exception) { }
        ringtone = null
        try { getSystemService(Vibrator::class.java).cancel() } catch (e: Exception) { }
    }

    override fun onCreate() { super.onCreate(); CallManager.service = this }

    override fun onCallAdded(call: Call) {
        CallManager.set(call)
        call.registerCallback(ringCb)
        if (call.state == Call.STATE_RINGING) startRing()
        proximity()
        startActivity(Intent(this, InCallActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    override fun onCallRemoved(call: Call) {
        call.unregisterCallback(ringCb)
        stopRing()
        val other = calls.firstOrNull { it != call }
        CallManager.set(other)
        if (other?.state == Call.STATE_HOLDING) other.unhold()
        proximity()
    }

    override fun onDestroy() {
        stopRing()
        try { if (prox.isHeld) prox.release() } catch (e: Exception) { }
        super.onDestroy()
    }
}

private class CallIcon(val kind: String, c: Int) : Drawable() {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = c; strokeWidth = 1.7f; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
        style = if (kind == "end" || kind == "keys") Paint.Style.FILL else Paint.Style.STROKE
    }
    override fun draw(canvas: Canvas) {
        val p = Path()
        fun line(a: Float, b: Float, c: Float, d: Float) { p.moveTo(a, b); p.lineTo(c, d) }
        when (kind) {
            "speaker" -> {
                p.moveTo(3f, 9f); p.lineTo(7f, 9f); p.lineTo(12f, 4f); p.lineTo(12f, 20f)
                p.lineTo(7f, 15f); p.lineTo(3f, 15f); p.close()
                p.moveTo(15f, 9f); p.quadTo(17.5f, 12f, 15f, 15f)
                p.moveTo(18f, 6f); p.quadTo(23f, 12f, 18f, 18f)
            }
            "video" -> {
                p.addRoundRect(RectF(2f, 6f, 15f, 18f), 2f, 2f, Path.Direction.CW)
                p.moveTo(15f, 10f); p.lineTo(22f, 6f); p.lineTo(22f, 18f); p.lineTo(15f, 14f)
            }
            "mic" -> {
                p.addRoundRect(RectF(9f, 2f, 15f, 14f), 3f, 3f, Path.Direction.CW)
                p.moveTo(5f, 11f); p.cubicTo(5f, 20f, 19f, 20f, 19f, 11f)
                line(12f, 18f, 12f, 22f); line(3f, 3f, 21f, 21f)
            }
            "add" -> { line(12f, 4f, 12f, 20f); line(4f, 12f, 20f, 12f) }
            "keys" -> for (x in 0..2) for (y in 0..2) p.addCircle(5f + x * 7, 5f + y * 7, 2.2f, Path.Direction.CW)
            "end" -> {
                p.moveTo(2f, 13f); p.cubicTo(7f, 7f, 17f, 7f, 22f, 13f); p.lineTo(19f, 17f)
                p.lineTo(16f, 15f); p.lineTo(16f, 12f); p.quadTo(12f, 11f, 8f, 12f)
                p.lineTo(8f, 15f); p.lineTo(5f, 17f); p.close()
            }
            else -> {
                p.moveTo(5f, 3f); p.lineTo(9f, 3f); p.lineTo(11f, 8f); p.lineTo(8.5f, 9.5f)
                p.cubicTo(10f, 12.5f, 11.5f, 14f, 14.5f, 15.5f); p.lineTo(16f, 13f); p.lineTo(21f, 15f)
                p.lineTo(21f, 19f); p.quadTo(21f, 21f, 19f, 21f)
                p.cubicTo(10f, 20.5f, 3.5f, 14f, 3f, 5f); p.quadTo(3f, 3f, 5f, 3f)
            }
        }
        canvas.save()
        canvas.translate(bounds.left.toFloat(), bounds.top.toFloat())
        canvas.scale(bounds.width() / 24f, bounds.height() / 24f)
        canvas.drawPath(p, paint)
        canvas.restore()
    }
    override fun setAlpha(a: Int) { paint.alpha = a }
    override fun setColorFilter(f: ColorFilter?) { paint.colorFilter = f }
    @Deprecated("Deprecated in Java")
    override fun getOpacity() = PixelFormat.TRANSLUCENT
}

class InCallActivity : Activity() {
    private val h = Handler(Looper.getMainLooper())
    private lateinit var statusT: TextView
    private lateinit var nameT: TextView
    private lateinit var numT: TextView
    private lateinit var pad: LinearLayout
    private lateinit var grid: LinearLayout
    private lateinit var ringRow: LinearLayout
    private var muted = false
    private var speaker = false
    private var closing = false
    private var lastNum = ""
    private var lastName = ""

    private val dark get() = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
    private val back get() = if (dark) Color.BLACK else Color.WHITE
    private val ink get() = if (dark) Color.WHITE else Color.BLACK
    private val lime get() = if (dark) 0xFFB6FF3B.toInt() else 0xFF4C8C00.toInt()
    private val soft get() = if (dark) 0xFF1C2016.toInt() else 0xFFEDF2E4.toInt()
    private val grey = 0xFF8A8F84.toInt()
    private val red = 0xFFFF453A.toInt()

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun oval(c: Int) = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(c) }
    private fun label(size: Float, col: Int) = TextView(this).apply {
        textSize = size; setTextColor(col); gravity = Gravity.CENTER
    }

    private fun button(kind: String, name: String, bg: Int, fg: Int, click: (View) -> Unit): LinearLayout {
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL }
        val icon = View(this).apply { background = CallIcon(kind, fg) }
        val round = LinearLayout(this).apply {
            gravity = Gravity.CENTER; background = oval(bg); setOnClickListener { click(this) }
        }
        round.addView(icon, LinearLayout.LayoutParams(dp(32), dp(32)))
        box.addView(round, LinearLayout.LayoutParams(dp(76), dp(76)))
        box.addView(label(13f, ink).apply { text = name; setPadding(0, dp(6), 0, 0) })
        box.layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
        return box
    }

    private fun toggle(v: View, kind: String, on: Boolean) {
        v.background = oval(if (on) lime else soft)
        (v as LinearLayout).getChildAt(0).background = CallIcon(kind, if (on) back else ink)
    }

    private fun video() {
        val num = CallManager.call?.details?.handle?.schemeSpecificPart ?: return
        try {
            startActivity(Intent("com.google.android.apps.tachyon.action.CALL", Uri.fromParts("tel", num, null))
                .setPackage("com.google.android.apps.tachyon"))
        } catch (e: Exception) {
            try { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://meet.google.com/new"))) }
            catch (x: Exception) { }
        }
    }

    private fun keypad() = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL; visibility = View.GONE
        for (keys in listOf("123", "456", "789", "*0#")) {
            val row = LinearLayout(context).apply { gravity = Gravity.CENTER }
            for (k in keys) {
                val b = label(24f, ink).apply {
                    text = k.toString(); background = oval(soft)
                    setOnClickListener {
                        val c = CallManager.call
                        c?.playDtmfTone(k)
                        h.postDelayed({ c?.stopDtmfTone() }, 150)
                    }
                }
                row.addView(b, LinearLayout.LayoutParams(dp(60), dp(60)).apply { setMargins(dp(14), dp(4), dp(14), dp(4)) })
            }
            addView(row)
        }
    }

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        setShowWhenLocked(true); setTurnScreenOn(true)
        actionBar?.hide()
        window.statusBarColor = back
        window.navigationBarColor = back
        window.decorView.systemUiVisibility = if (dark) 0 else 0x2010

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; fitsSystemWindows = true; setBackgroundColor(back)
        }
        statusT = label(18f, grey).apply { setPadding(0, dp(48), 0, dp(4)) }
        nameT = label(34f, ink).apply { typeface = Typeface.DEFAULT_BOLD }
        numT = label(15f, grey)
        pad = keypad()

        grid = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val top = LinearLayout(this)
        top.addView(button("speaker", "Altoparlante", soft, ink) {
            speaker = !speaker
            CallManager.service?.setAudioRoute(
                if (speaker) CallAudioState.ROUTE_SPEAKER else CallAudioState.ROUTE_WIRED_OR_EARPIECE)
            toggle(it, "speaker", speaker)
        })
        top.addView(button("video", "Videochiama", soft, ink) { video() })
        top.addView(button("mic", "Muto", soft, ink) {
            muted = !muted
            CallManager.service?.setMuted(muted)
            toggle(it, "mic", muted)
        })
        val low = LinearLayout(this)
        low.addView(button("add", "Aggiungi", soft, ink) {
            startActivity(Intent(this, MainActivity::class.java))
        })
        low.addView(button("end", "Chiudi", red, Color.WHITE) { CallManager.call?.disconnect() })
        low.addView(button("keys", "Tastierino", soft, ink) {
            val open = pad.visibility != View.VISIBLE
            pad.visibility = if (open) View.VISIBLE else View.GONE
            toggle(it, "keys", open)
        })
        grid.addView(top)
        grid.addView(low, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(24) })

        ringRow = LinearLayout(this)
        ringRow.addView(button("end", "Rifiuta", red, Color.WHITE) { CallManager.call?.reject(false, null) })
        ringRow.addView(button("phone", "Rispondi", lime, back) {
            CallManager.call?.answer(VideoProfile.STATE_AUDIO_ONLY)
        })

        root.addView(statusT); root.addView(nameT); root.addView(numT)
        root.addView(View(this), LinearLayout.LayoutParams(1, 0, 1f))
        root.addView(pad, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(20) })
        for (v in listOf(grid, ringRow))
            root.addView(v, LinearLayout.LayoutParams(-1, -2).apply { setMargins(dp(16), 0, dp(16), dp(40)) })
        setContentView(root)
    }

    private fun contactName(num: String): String? = try {
        val uri = Uri.withAppendedPath(PhoneLookup.CONTENT_FILTER_URI, Uri.encode(num))
        contentResolver.query(uri, arrayOf(PhoneLookup.DISPLAY_NAME), null, null, null)
            ?.use { if (it.moveToFirst()) it.getString(0) else null }
    } catch (e: Exception) { null }

    private fun refresh() {
        val c = CallManager.call
        if (c == null || c.state == Call.STATE_DISCONNECTED) {
            statusT.text = "Chiamata terminata"
            if (!closing) {
                closing = true
                h.postDelayed({
                    closing = false
                    val now = CallManager.call
                    if (now == null || now.state == Call.STATE_DISCONNECTED) finish() else refresh()
                }, 700)
            }
            return
        }
        val num = c.details.handle?.schemeSpecificPart ?: "Sconosciuto"
        if (num != lastNum) { lastNum = num; lastName = contactName(num) ?: num }
        nameT.text = lastName
        numT.text = if (lastName != num) num else ""
        val secs = (System.currentTimeMillis() - c.details.connectTimeMillis) / 1000
        statusT.text = when (c.state) {
            Call.STATE_RINGING -> "Chiamata in arrivo"
            Call.STATE_HOLDING -> "In attesa"
            Call.STATE_ACTIVE -> "%02d:%02d".format(secs / 60, secs % 60)
            else -> "Sto chiamando…"
        }
        val ringing = c.state == Call.STATE_RINGING
        ringRow.visibility = if (ringing) View.VISIBLE else View.GONE
        grid.visibility = if (ringing) View.GONE else View.VISIBLE
    }

    private val ticker = object : Runnable {
        override fun run() { refresh(); h.postDelayed(this, 1000) }
    }

    override fun onResume() {
        super.onResume()
        CallManager.onChange = { runOnUiThread { refresh() } }
        h.post(ticker)
    }

    override fun onPause() {
        super.onPause()
        h.removeCallbacks(ticker)
        CallManager.onChange = null
    }
}
