package com.example.simpledialer

import android.Manifest
import android.app.AlertDialog
import android.content.ContentProviderOperation
import android.content.pm.PackageManager
import android.graphics.Color
import android.provider.ContactsContract
import android.provider.ContactsContract.CommonDataKinds.Phone
import android.text.InputType
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.TextView

private fun MainActivity.loadAccounts(): List<Pair<String?, String?>> {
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

private fun MainActivity.saveContact(name: String, num: String, accName: String?, accType: String?) {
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

fun MainActivity.showAddDialog(prefill: String = "") {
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
