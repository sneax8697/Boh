package com.example.simpledialer

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.ContentProviderOperation
import android.provider.ContactsContract
import android.text.InputType
import android.view.MotionEvent
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.widget.RadioButton
import android.widget.RadioGroup
import android.app.role.RoleManager
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.provider.ContactsContract.CommonDataKinds.Phone
import android.telecom.TelecomManager
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import android.widget.Toast

class Contact(val name: String, val number: String)

class MainActivity : Activity() {
    private val all = ArrayList<Contact>()
    private val shown = ArrayList<Contact>()
    private val palette = intArrayOf(0xFF6C63FF.toInt(), 0xFF00C9A7.toInt(), 0xFFFF7A59.toInt(),
        0xFF4D9DE0.toInt(), 0xFFE15554.toInt(), 0xFF3BB273.toInt(), 0xFFB085F5.toInt())
    private var number = ""
    private lateinit var numT: TextView
    private lateinit var dialerView: LinearLayout
    private lateinit var contactsView: LinearLayout
    private lateinit var tabDial: TextView
    private lateinit var tabCont: TextView
    private lateinit var search: EditText
    private lateinit var status: TextView
    private lateinit var adapter: BaseAdapter
    private lateinit var fab: TextView
    private var lastPos = -1

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun oval(color: Int) = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(color) }

    private fun circleBtn(label: String, size: Int, color: Int, sp: Float, click: () -> Unit) = TextView(this).apply {
        text = label; textSize = sp; gravity = Gravity.CENTER; setTextColor(Color.WHITE)
        background = oval(color)
        layoutParams = LinearLayout.LayoutParams(dp(size), dp(size)).apply { setMargins(dp(14), dp(6), dp(14), dp(6)) }
        setOnClickListener { click() }
        setOnTouchListener { v, e ->
            if (e.action == MotionEvent.ACTION_DOWN) {
                v.animate().scaleX(0.86f).scaleY(0.86f).setStartDelay(0).setDuration(90)
                    .setInterpolator(DecelerateInterpolator()).start()
            } else if (e.action == MotionEvent.ACTION_UP || e.action == MotionEvent.ACTION_CANCEL) {
                v.animate().scaleX(1f).scaleY(1f).setStartDelay(0).setDuration(240)
                    .setInterpolator(OvershootInterpolator(3f)).start()
            }
            false
        }
    }

    private fun add(s: String) { number += s; showNumber() }

    private fun showNumber() {
        numT.text = number
        numT.textSize = if (number.length > 12) 26f else 36f
        numT.scaleX = 1.12f
        numT.scaleY = 1.12f
        numT.animate().scaleX(1f).scaleY(1f).setStartDelay(0).setDuration(160)
            .setInterpolator(DecelerateInterpolator()).start()
    }

    private fun keypad(): LinearLayout {
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER }
        val keys = listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "*", "0", "#")
        for (r in 0 until 4) {
            val row = LinearLayout(this).apply { gravity = Gravity.CENTER }
            for (c in 0 until 3) {
                val k = keys[r * 3 + c]
                val b = circleBtn(k, 72, 0x22FFFFFF, 28f) { add(k) }
                if (k == "0") b.setOnLongClickListener { add("+"); true }
                b.alpha = 0f
                b.scaleX = 0.5f
                b.scaleY = 0.5f
                b.animate().alpha(1f).scaleX(1f).scaleY(1f).setStartDelay((r * 3 + c) * 40L + 150L)
                    .setDuration(350).setInterpolator(OvershootInterpolator(2f)).start()
                row.addView(b)
            }
            col.addView(row)
        }
        return col
    }

    private fun newRow(): LinearLayout {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), dp(10), dp(16), dp(10))
            layoutParams = ViewGroup.LayoutParams(-1, -2)
        }
        val av = TextView(this).apply {
            textSize = 20f; typeface = Typeface.DEFAULT_BOLD; gravity = Gravity.CENTER; setTextColor(Color.WHITE)
            background = oval(palette[0])
            layoutParams = LinearLayout.LayoutParams(dp(46), dp(46))
        }
        val info = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f).apply { leftMargin = dp(14) }
        }
        info.addView(TextView(this).apply { textSize = 17f; setTextColor(Color.WHITE); maxLines = 1 })
        info.addView(TextView(this).apply { textSize = 13f; setTextColor(0x99FFFFFF.toInt()); maxLines = 1 })
        val ph = TextView(this).apply { text = "✆"; textSize = 22f; setTextColor(0xFF2ECC71.toInt()) }
        row.addView(av); row.addView(info); row.addView(ph)
        return row
    }

    private fun filter(q: String) {
        val s = q.trim().lowercase()
        val d = q.filter { it.isDigit() }
        shown.clear()
        lastPos = -1
        for (c in all) {
            if (s.isEmpty() || c.name.lowercase().contains(s) ||
                (d.isNotEmpty() && c.number.filter { it.isDigit() }.contains(d))) shown.add(c)
        }
        adapter.notifyDataSetChanged()
        status.visibility = if (shown.isEmpty()) View.VISIBLE else View.GONE
    }

    private fun loadContacts() {
        if (checkSelfPermission(Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) {
            status.text = "Tocca qui per consentire l'accesso ai contatti"
            status.visibility = View.VISIBLE
            return
        }
        status.text = "Nessun contatto trovato"
        Thread {
            val list = ArrayList<Contact>()
            val seen = HashSet<String>()
            try {
                contentResolver.query(Phone.CONTENT_URI, arrayOf(Phone.DISPLAY_NAME, Phone.NUMBER), null, null,
                    Phone.DISPLAY_NAME + " COLLATE NOCASE ASC")?.use { c ->
                    while (c.moveToNext()) {
                        val n = c.getString(0) ?: continue
                        val num = c.getString(1) ?: continue
                        val key = n + "|" + num.filter { it.isDigit() || it == '+' }
                        if (seen.add(key)) list.add(Contact(n, num))
                    }
                }
            } catch (e: Exception) { }
            runOnUiThread { all.clear(); all.addAll(list); filter(search.text.toString()) }
        }.start()
    }

    private fun askPerms() {
        val need = listOf(Manifest.permission.CALL_PHONE, Manifest.permission.READ_CONTACTS,
            Manifest.permission.READ_PHONE_STATE, Manifest.permission.WRITE_CONTACTS)
            .filter { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
        if (need.isNotEmpty()) requestPermissions(need.toTypedArray(), 2) else loadContacts()
    }

    private fun toast(t: String) { Toast.makeText(this, t, Toast.LENGTH_SHORT).show() }

    private fun loadAccounts(): List<Pair<String?, String?>> {
        val res = ArrayList<Pair<String?, String?>>()
        try {
            contentResolver.query(ContactsContract.RawContacts.CONTENT_URI,
                arrayOf(ContactsContract.RawContacts.ACCOUNT_NAME, ContactsContract.RawContacts.ACCOUNT_TYPE),
                ContactsContract.RawContacts.DELETED + "=0", null, null)?.use { c ->
                while (c.moveToNext()) {
                    val p = Pair<String?, String?>(c.getString(0), c.getString(1))
                    if (p.first != null && p.second == "com.google" && !res.contains(p)) res.add(p)
                }
            }
        } catch (e: Exception) { }
        return res
    }

    private fun saveContact(name: String, num: String, accName: String?, accType: String?) {
        try {
            val ops = ArrayList<ContentProviderOperation>()
            ops.add(ContentProviderOperation.newInsert(ContactsContract.RawContacts.CONTENT_URI)
                .withValue(ContactsContract.RawContacts.ACCOUNT_TYPE, accType)
                .withValue(ContactsContract.RawContacts.ACCOUNT_NAME, accName)
                .build())
            ops.add(ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI)
                .withValueBackReference(ContactsContract.Data.RAW_CONTACT_ID, 0)
                .withValue(ContactsContract.Data.MIMETYPE,
                    ContactsContract.CommonDataKinds.StructuredName.CONTENT_ITEM_TYPE)
                .withValue(ContactsContract.CommonDataKinds.StructuredName.DISPLAY_NAME, name)
                .build())
            ops.add(ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI)
                .withValueBackReference(ContactsContract.Data.RAW_CONTACT_ID, 0)
                .withValue(ContactsContract.Data.MIMETYPE, Phone.CONTENT_ITEM_TYPE)
                .withValue(Phone.NUMBER, num)
                .withValue(Phone.TYPE, Phone.TYPE_MOBILE)
                .build())
            contentResolver.applyBatch(ContactsContract.AUTHORITY, ops)
            toast("Contatto salvato")
            loadContacts()
        } catch (e: Exception) {
            toast("Impossibile salvare il contatto")
        }
    }

    private fun showAddDialog(prefill: String = "") {
        if (checkSelfPermission(Manifest.permission.WRITE_CONTACTS) != PackageManager.PERMISSION_GRANTED) {
            askPerms()
            return
        }
        val choices = ArrayList<Triple<String, String?, String?>>()
        for (a in loadAccounts()) choices.add(Triple("Google · " + a.first, a.first, a.second))
        choices.add(Triple("Solo sul telefono", null, null))

        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(22), dp(8), dp(22), dp(4))
        }
        val fName = EditText(this).apply {
            hint = "Nome"; setHintTextColor(0x88FFFFFF.toInt()); setTextColor(Color.WHITE)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_WORDS
        }
        val fNum = EditText(this).apply {
            hint = "Numero"; setHintTextColor(0x88FFFFFF.toInt()); setTextColor(Color.WHITE)
            inputType = InputType.TYPE_CLASS_PHONE
            setText(prefill)
        }
        val lbl = TextView(this).apply {
            text = "Salva in:"; textSize = 13f; setTextColor(0x99FFFFFF.toInt())
            setPadding(0, dp(16), 0, dp(4))
        }
        val group = RadioGroup(this)
        for (i in choices.indices) {
            val rb = RadioButton(this).apply { text = choices[i].first; setTextColor(Color.WHITE); id = 1000 + i }
            group.addView(rb)
        }
        group.check(1000)
        box.addView(fName); box.addView(fNum); box.addView(lbl); box.addView(group)

        val dlg = AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("Nuovo contatto")
            .setView(box)
            .setPositiveButton("Salva") { _, _ ->
                val n = fName.text.toString().trim()
                val p = fNum.text.toString().trim()
                if (n.isEmpty() || p.isEmpty()) {
                    toast("Inserisci nome e numero")
                } else {
                    val sel = choices.getOrNull(group.checkedRadioButtonId - 1000)
                    saveContact(n, p, sel?.second, sel?.third)
                }
            }
            .setNegativeButton("Annulla", null)
            .create()
        dlg.window?.setWindowAnimations(android.R.style.Animation_Dialog)
        dlg.show()
    }

    private fun call(num: String) {
        if (num.isBlank()) return
        if (checkSelfPermission(Manifest.permission.CALL_PHONE) != PackageManager.PERMISSION_GRANTED) {
            askPerms(); return
        }
        try {
            getSystemService(TelecomManager::class.java).placeCall(Uri.fromParts("tel", num, null), Bundle())
        } catch (e: Exception) {
            Toast.makeText(this, "Impossibile avviare la chiamata", Toast.LENGTH_SHORT).show()
        }
    }

    private fun showTab(dial: Boolean, anim: Boolean = true) {
        val inV: View = if (dial) dialerView else contactsView
        val outV: View = if (dial) contactsView else dialerView
        outV.visibility = View.GONE
        inV.visibility = View.VISIBLE
        if (anim) {
            inV.alpha = 0f
            inV.translationX = (if (dial) -dp(40) else dp(40)).toFloat()
            inV.animate().alpha(1f).translationX(0f).setStartDelay(0).setDuration(280)
                .setInterpolator(DecelerateInterpolator()).start()
        } else {
            inV.alpha = 1f
            inV.translationX = 0f
        }
        if (dial) {
            fab.visibility = View.GONE
        } else {
            fab.visibility = View.VISIBLE
            if (anim) {
                fab.scaleX = 0f
                fab.scaleY = 0f
                fab.animate().scaleX(1f).scaleY(1f).setStartDelay(150).setDuration(320)
                    .setInterpolator(OvershootInterpolator(2f)).start()
            }
        }
        tabDial.setTextColor(if (dial) 0xFF8AF0D6.toInt() else 0x99FFFFFF.toInt())
        tabCont.setTextColor(if (dial) 0x99FFFFFF.toInt() else 0xFF8AF0D6.toInt())
    }

    private fun requestDialerRole() {
        if (android.os.Build.VERSION.SDK_INT < 29) { askPerms(); return }
        try {
            val rm = getSystemService(RoleManager::class.java)
            if (rm.isRoleAvailable(RoleManager.ROLE_DIALER) && !rm.isRoleHeld(RoleManager.ROLE_DIALER)) {
                startActivityForResult(rm.createRequestRoleIntent(RoleManager.ROLE_DIALER), 1)
            } else askPerms()
        } catch (e: Exception) { askPerms() }
    }

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        actionBar?.hide()
        window.statusBarColor = 0xFF1B1F3B.toInt()
        window.navigationBarColor = 0xFF0B0D1A.toInt()

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            fitsSystemWindows = true
            background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(0xFF1B1F3B.toInt(), 0xFF0B0D1A.toInt()))
        }
        val frame = FrameLayout(this).apply { layoutParams = LinearLayout.LayoutParams(-1, 0, 1f) }

        // Tastiera
        numT = TextView(this).apply {
            textSize = 36f; setTextColor(Color.WHITE); gravity = Gravity.CENTER; maxLines = 1
            layoutParams = LinearLayout.LayoutParams(-1, dp(90))
        }
        val bottom = LinearLayout(this).apply { gravity = Gravity.CENTER }
        bottom.addView(circleBtn("👤", 72, 0x22FFFFFF, 22f) { showAddDialog(number) })
        bottom.addView(circleBtn("✆", 76, 0xFF2ECC71.toInt(), 30f) { call(number) })
        val del = circleBtn("⌫", 72, 0x00000000, 26f) {
            if (number.isNotEmpty()) { number = number.dropLast(1); showNumber() }
        }
        del.setOnLongClickListener { number = ""; showNumber(); true }
        bottom.addView(del)
        dialerView = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER
            layoutParams = FrameLayout.LayoutParams(-1, -1)
        }
        dialerView.addView(numT); dialerView.addView(keypad()); dialerView.addView(bottom)

        // Contatti
        search = EditText(this).apply {
            hint = "Cerca nome o numero"; setHintTextColor(0x88FFFFFF.toInt()); setTextColor(Color.WHITE)
            textSize = 16f; maxLines = 1; isSingleLine = true
            setPadding(dp(20), dp(12), dp(20), dp(12))
            background = GradientDrawable().apply { cornerRadius = dp(28).toFloat(); setColor(0x22FFFFFF) }
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { setMargins(dp(16), dp(16), dp(16), dp(8)) }
            addTextChangedListener(object : TextWatcher {
                override fun afterTextChanged(s: Editable?) { filter(s.toString()) }
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) { }
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) { }
            })
        }
        status = TextView(this).apply {
            text = "Nessun contatto trovato"; textSize = 15f; setTextColor(0x99FFFFFF.toInt()); gravity = Gravity.CENTER
            setPadding(dp(24), dp(40), dp(24), dp(24)); visibility = View.GONE
            setOnClickListener { askPerms() }
        }
        adapter = object : BaseAdapter() {
            override fun getCount() = shown.size
            override fun getItem(i: Int) = shown[i]
            override fun getItemId(i: Int) = i.toLong()
            override fun getView(i: Int, cv: View?, p: ViewGroup?): View {
                val c = shown[i]
                val row = (cv as? LinearLayout) ?: newRow()
                val av = row.getChildAt(0) as TextView
                val info = row.getChildAt(1) as LinearLayout
                av.text = c.name.take(1).uppercase()
                (av.background as GradientDrawable).setColor(palette[Math.abs(c.name.hashCode()) % palette.size])
                (info.getChildAt(0) as TextView).text = c.name
                (info.getChildAt(1) as TextView).text = c.number
                row.animate().cancel()
                if (i > lastPos) {
                    lastPos = i
                    row.alpha = 0f
                    row.translationY = dp(28).toFloat()
                    row.animate().alpha(1f).translationY(0f).setStartDelay(((i % 8) * 35).toLong())
                        .setDuration(320).setInterpolator(DecelerateInterpolator()).start()
                } else {
                    row.alpha = 1f
                    row.translationY = 0f
                }
                return row
            }
        }
        val list = ListView(this).apply {
            divider = null; isFastScrollEnabled = true; this.adapter = this@MainActivity.adapter
            layoutParams = LinearLayout.LayoutParams(-1, 0, 1f)
            setOnItemClickListener { _, _, i, _ -> call(shown[i].number) }
        }
        contactsView = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; visibility = View.GONE
            layoutParams = FrameLayout.LayoutParams(-1, -1)
        }
        contactsView.addView(search); contactsView.addView(status); contactsView.addView(list)

        frame.addView(dialerView); frame.addView(contactsView)
        fab = circleBtn("+", 60, 0xFF2ECC71.toInt(), 30f) { showAddDialog() }
        fab.layoutParams = FrameLayout.LayoutParams(dp(60), dp(60), Gravity.BOTTOM or Gravity.END)
            .apply { setMargins(0, 0, dp(22), dp(22)) }
        fab.elevation = dp(8).toFloat()
        fab.visibility = View.GONE
        frame.addView(fab)

        // Barra schede
        val tabs = LinearLayout(this).apply { setBackgroundColor(0x33000000) }
        tabDial = TextView(this).apply {
            text = "⌨  Tastiera"; textSize = 15f; gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(0, dp(56), 1f); setOnClickListener { showTab(true) }
        }
        tabCont = TextView(this).apply {
            text = "👤  Contatti"; textSize = 15f; gravity
