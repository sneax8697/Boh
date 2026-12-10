package com.example.simpledialer

import android.Manifest
import android.app.AlertDialog
import android.content.ContentProviderOperation
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.*
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.provider.ContactsContract
import android.provider.ContactsContract.CommonDataKinds.Phone
import android.text.InputType
import android.view.Gravity
import android.widget.*

fun MainActivity.dark() = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
fun MainActivity.bg() = if (dark()) Color.BLACK else Color.WHITE
fun MainActivity.lime() = if (dark()) 0xFFB6FF3B.toInt() else 0xFF4C8C00.toInt()
fun MainActivity.muted() = if (dark()) 0xFF8C9A78.toInt() else 0xFF6B7A58.toInt()
fun MainActivity.surface() = if (dark()) 0xFF161A12.toInt() else 0xFFF0F5E8.toInt()
fun circle(c: Int) = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(c) }
fun MainActivity.pill(c: Int) = GradientDrawable().apply { cornerRadius = dp(26).toFloat(); setColor(c) }

fun MainActivity.paintBars() {
    window.statusBarColor = bg()
    window.navigationBarColor = bg()
    window.decorView.systemUiVisibility = if (dark()) 0 else 0x2010
}

private class LineIcon(val kind: String, c: Int) : Drawable() {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = c; style = Paint.Style.STROKE; strokeWidth = 1.7f
        strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
    }
    override fun draw(canvas: Canvas) {
        val p = Path()
        fun line(a: Float, b: Float, c: Float, d: Float) { p.moveTo(a, b); p.lineTo(c, d) }
        when (kind) {
            "phone" -> {
                p.moveTo(5f, 3f); p.lineTo(9f, 3f); p.lineTo(11f, 8f); p.lineTo(8.5f, 9.5f)
                p.cubicTo(10f, 12.5f, 11.5f, 14f, 14.5f, 15.5f); p.lineTo(16f, 13f); p.lineTo(21f, 15f)
                p.lineTo(21f, 19f); p.quadTo(21f, 21f, 19f, 21f)
                p.cubicTo(10f, 20.5f, 3.5f, 14f, 3f, 5f); p.quadTo(3f, 3f, 5f, 3f)
            }
            "video" -> {
                p.addRoundRect(RectF(2f, 6f, 15f, 18f), 2f, 2f, Path.Direction.CW)
                p.moveTo(15f, 10f); p.lineTo(22f, 6f); p.lineTo(22f, 18f); p.lineTo(15f, 14f)
            }
            "addUser" -> {
                p.addCircle(9f, 8f, 4f, Path.Direction.CW)
                p.moveTo(2f, 21f); p.cubicTo(3f, 14f, 15f, 14f, 16f, 21f)
                line(19f, 7f, 19f, 13f); line(16f, 10f, 22f, 10f)
            }
            "back" -> {
                p.moveTo(8f, 5f); p.lineTo(22f, 5f); p.lineTo(22f, 19f); p.lineTo(8f, 19f); p.lineTo(2f, 12f); p.close()
                line(12f, 9f, 18f, 15f); line(18f, 9f, 12f, 15f)
            }
            else -> { line(12f, 4f, 12f, 20f); line(4f, 12f, 20f, 12f) }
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

fun MainActivity.iconView(kind: String, c: Int, pad: Int) = ImageView(this).apply {
    setImageDrawable(LineIcon(kind, c))
    setPadding(dp(pad), dp(pad), dp(pad), dp(pad))
}

private fun MainActivity.dialogTheme() = if (dark()) android.R.style.Theme_DeviceDefault_Dialog_Alert
    else android.R.style.Theme_DeviceDefault_Light_Dialog_Alert

private fun MainActivity.open(i: Intent): Boolean = try { startActivity(i); true } catch (e: Exception) { false }

private fun MainActivity.openData(id: Long, mime: String) = open(Intent(Intent.ACTION_VIEW)
    .setDataAndType(Uri.parse("content://com.android.contacts/data/$id"), mime))

private fun MainActivity.appRows(num: String): List<Pair<Long, String>> {
    val res = ArrayList<Pair<Long, String>>()
    try {
        val look = Uri.withAppendedPath(ContactsContract.PhoneLookup.CONTENT_FILTER_URI, Uri.encode(num))
        val cid = contentResolver.query(look, arrayOf(ContactsContract.PhoneLookup._ID), null, null, null)
            ?.use { if (it.moveToFirst()) it.getString(0) else null } ?: return res
        contentResolver.query(ContactsContract.Data.CONTENT_URI,
            arrayOf(ContactsContract.Data._ID, ContactsContract.Data.MIMETYPE),
            ContactsContract.Data.CONTACT_ID + "=?", arrayOf(cid), null)?.use {
            while (it.moveToNext()) res.add(Pair(it.getLong(0), it.getString(1) ?: ""))
        }
    } catch (e: Exception) { }
    return res
}

fun MainActivity.showCard(c: Contact) {
    val rows = appRows(c.number)
    val box = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL
        setPadding(dp(22), dp(22), dp(22), dp(22)); setBackgroundColor(bg())
    }
    fun label(t: String, size: Float, col: Int) = TextView(this).apply {
        text = t; textSize = size; setTextColor(col); gravity = Gravity.CENTER
    }
    box.addView(label(c.name, 24f, lime()))
    box.addView(label(c.number, 15f, muted()))
    val actions = LinearLayout(this).apply { gravity = Gravity.CENTER }
    val callB = iconView("phone", lime(), 18).apply { background = circle(surface()); setOnClickListener { call(c.number) } }
    val videoB = iconView("video", lime(), 18).apply {
        background = circle(surface())
        setOnClickListener {
            val row = rows.firstOrNull { it.second.endsWith("tachyon.phone") }
            if (row == null || !openData(row.first, row.second)) {
                val meet = Intent("com.google.android.apps.tachyon.action.CALL", Uri.fromParts("tel", c.number, null))
                    .setPackage("com.google.android.apps.tachyon")
                if (!open(meet) && !open(Intent(Intent.ACTION_VIEW, Uri.parse("https://meet.google.com/new"))))
                    toast("Google Meet non disponibile")
            }
        }
    }
    for (v in listOf(callB, videoB))
        actions.addView(v, LinearLayout.LayoutParams(dp(64), dp(64)).apply { setMargins(dp(12), dp(16), dp(12), dp(8)) })
    box.addView(actions)
    val apps = listOf("WhatsApp" to "vnd.com.whatsapp.profile", "WhatsApp Business" to "vnd.com.whatsapp.w4b.profile",
        "Telegram" to "org.telegram.messenger.android.profile", "Signal" to "securesms.contact")
    for ((name, key) in apps) {
        val row = rows.firstOrNull { it.second.endsWith(key) } ?: continue
        val b = label("Chatta su $name", 16f, lime()).apply {
            background = pill(surface()); setPadding(dp(16), dp(14), dp(16), dp(14))
            setOnClickListener { openData(row.first, row.second) }
        }
        box.addView(b, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })
    }
    AlertDialog.Builder(this, dialogTheme()).setView(box).create().show()
}

private fun MainActivity.googleAccounts(): List<String> {
    val res = ArrayList<String>()
    try {
        contentResolver.query(ContactsContract.RawContacts.CONTENT_URI,
            arrayOf(ContactsContract.RawContacts.ACCOUNT_NAME),
            ContactsContract.RawContacts.ACCOUNT_TYPE + "='com.google'", null, null)?.use {
            while (it.moveToNext()) { val n = it.getString(0); if (n != null && n !in res) res.add(n) }
        }
    } catch (e: Exception) { }
    return res
}

private fun MainActivity.saveContact(name: String, num: String, account: String?) {
    try {
        val ops = ArrayList<ContentProviderOperation>()
        ops.add(ContentProviderOperation.newInsert(ContactsContract.RawContacts.CONTENT_URI)
            .withValue(ContactsContract.RawContacts.ACCOUNT_TYPE, if (account == null) null else "com.google")
            .withValue(ContactsContract.RawContacts.ACCOUNT_NAME, account).build())
        fun data(mime: String) = ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI)
            .withValueBackReference(ContactsContract.Data.RAW_CONTACT_ID, 0)
            .withValue(ContactsContract.Data.MIMETYPE, mime)
        ops.add(data(ContactsContract.CommonDataKinds.StructuredName.CONTENT_ITEM_TYPE)
            .withValue(ContactsContract.CommonDataKinds.StructuredName.DISPLAY_NAME, name).build())
        ops.add(data(Phone.CONTENT_ITEM_TYPE).withValue(Phone.NUMBER, num)
            .withValue(Phone.TYPE, Phone.TYPE_MOBILE).build())
        contentResolver.applyBatch(ContactsContract.AUTHORITY, ops)
        toast("Contatto salvato")
        loadContacts()
    } catch (e: Exception) { toast("Impossibile salvare il contatto") }
}

fun MainActivity.showAddDialog(prefill: String = "") {
    if (checkSelfPermission(Manifest.permission.WRITE_CONTACTS) != PackageManager.PERMISSION_GRANTED) {
        toast("Consenti l'accesso ai contatti e riprova")
        askPerms()
        return
    }
    val accounts = googleAccounts()
    val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(22), dp(8), dp(22), dp(4)) }
    val fName = EditText(this).apply {
        hint = "Nome"; inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_WORDS
    }
    val fNum = EditText(this).apply { hint = "Numero"; inputType = InputType.TYPE_CLASS_PHONE; setText(prefill) }
    val group = RadioGroup(this)
    val choices = accounts.map { "Google · $it" } + "Solo sul telefono"
    for (i in choices.indices) group.addView(RadioButton(this).apply { text = choices[i]; id = 1000 + i })
    group.check(1000)
    box.addView(fName); box.addView(fNum); box.addView(group)
    AlertDialog.Builder(this, dialogTheme()).setTitle("Nuovo contatto").setView(box)
        .setPositiveButton("Salva") { _, _ ->
            val n = fName.text.toString().trim()
            val p = fNum.text.toString().trim()
            if (n.isEmpty() || p.isEmpty()) toast("Inserisci nome e numero")
            else saveContact(n, p, accounts.getOrNull(group.checkedRadioButtonId - 1000))
        }
        .setNegativeButton("Annulla", null).show()
}
