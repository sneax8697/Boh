package com.example.simpledialer
import android.Manifest
import android.app.AlertDialog
import android.app.Dialog
import android.content.ContentProviderOperation
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.*
import android.net.Uri
import android.provider.ContactsContract
import android.provider.ContactsContract.CommonDataKinds.Phone
import android.provider.ContactsContract.CommonDataKinds.Photo as PH
import android.provider.ContactsContract.CommonDataKinds.StructuredName as SN
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.animation.AccelerateInterpolator
import android.view.animation.DecelerateInterpolator
import android.view.inputmethod.InputMethodManager
import android.widget.*
fun MainActivity.avatar(bm: Bitmap?) = ImageView(this).apply {
background = Glyph("user", 0); scaleType = ImageView.ScaleType.CENTER_CROP
outlineProvider = object : android.view.ViewOutlineProvider() {
override fun getOutline(v: View, o: Outline) { o.setOval(0, 0, v.width, v.height) }
}
clipToOutline = true
if (bm != null) setImageBitmap(bm)
}
fun MainActivity.contactPhoto(id: Long): Bitmap? = try {
ContactsContract.Contacts.openContactPhotoInputStream(contentResolver,
Uri.withAppendedPath(ContactsContract.Contacts.CONTENT_URI, id.toString()), true)?.use { BitmapFactory.decodeStream(it) }
} catch (e: Exception) { null }
fun MainActivity.showPage(page: View): () -> Unit {
var closing = false
var close: () -> Unit = { }
val dlg = object : Dialog(this, if (dark()) android.R.style.Theme_DeviceDefault_NoActionBar
else android.R.style.Theme_DeviceDefault_Light_NoActionBar) {
override fun onBackPressed() { close() }
}
close = {
if (!closing) {
closing = true
getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(page.windowToken, 0)
page.animate().alpha(0f).translationY(dp(40).toFloat()).setDuration(200)
.setInterpolator(AccelerateInterpolator()).withEndAction { dlg.dismiss() }.start()
}
}
dlg.setContentView(page)
dlg.window?.apply { setLayout(-1, -1); statusBarColor = bg(); navigationBarColor = bg()
setBackgroundDrawable(android.graphics.drawable.ColorDrawable(Color.TRANSPARENT)) }
page.alpha = 0f; page.translationY = dp(40).toFloat()
dlg.show()
page.animate().alpha(1f).translationY(0f).setDuration(300).setInterpolator(DecelerateInterpolator(2f)).start()
return close
}
fun MainActivity.showCard(c: Contact) {
var close: () -> Unit = { }
val page = LinearLayout(this).apply {
orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL; fitsSystemWindows = true
setBackgroundColor(bg()); setPadding(dp(20), dp(16), dp(20), dp(24))
}
val top = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
top.addView(TextView(this).apply { text = "←"; textSize = 28f; setTextColor(testo()); gravity = Gravity.CENTER
setOnClickListener { close() } }, LP(dp(48), dp(48)))
top.addView(View(this), LP(0, 1, 1f))
top.addView(TextView(this).apply { text = "Modifica"; textSize = 18f; setTextColor(lime())
setPadding(dp(16), dp(12), dp(16), dp(12)); setOnClickListener { form(c, "") { close() } } })
page.addView(top, LP(-1, -2))
page.addView(avatar(contactPhoto(c.id)), LP(dp(160), dp(160)).apply { topMargin = dp(32); bottomMargin = dp(24) })
page.addView(TextView(this).apply { text = c.name; textSize = 30f; typeface = Typeface.DEFAULT_BOLD
setTextColor(testo()); gravity = Gravity.CENTER })
page.addView(TextView(this).apply { text = c.number; textSize = 18f; setTextColor(muted()); gravity = Gravity.CENTER
setPadding(0, dp(8), 0, 0) })
page.addView(View(this), LP(1, 0, 1f))
page.addView(TextView(this).apply { text = "Chiama"; textSize = 20f; setTextColor(Color.BLACK)
gravity = Gravity.CENTER; background = pill(lime()); setOnClickListener { call(c.number) } }, LP(-1, dp(56)))
close = showPage(page)
}
fun MainActivity.names(c: Contact): Pair<String, String> {
try {
contentResolver.query(ContactsContract.Data.CONTENT_URI, arrayOf(SN.GIVEN_NAME, SN.FAMILY_NAME),
"contact_id=? AND mimetype=?", arrayOf(c.id.toString(), SN.CONTENT_ITEM_TYPE), null)?.use {
if (it.moveToFirst()) {
val f = it.getString(0) ?: ""; val l = it.getString(1) ?: ""
if ((f + l).isNotEmpty()) return Pair(f, l)
}
}
} catch (e: Exception) { }
return Pair(c.name, "")
}
fun MainActivity.update(c: Contact, first: String, last: String, num: String): Boolean = try {
var raw = -1L
contentResolver.query(ContactsContract.RawContacts.CONTENT_URI, arrayOf("_id"), "contact_id=? AND deleted=0",
arrayOf(c.id.toString()), null)?.use { if (it.moveToFirst()) raw = it.getLong(0) }
if (raw < 0) false else {
val d = ContactsContract.Data.CONTENT_URI
val r = raw.toString()
val ops = ArrayList<ContentProviderOperation>()
ops.add(ContentProviderOperation.newDelete(d).withSelection("raw_contact_id=? AND mimetype=?", arrayOf(r, SN.CONTENT_ITEM_TYPE)).build())
ops.add(ContentProviderOperation.newInsert(d).withValue("raw_contact_id", raw).withValue("mimetype", SN.CONTENT_ITEM_TYPE)
.withValue(SN.GIVEN_NAME, first).withValue(SN.FAMILY_NAME, last).build())
ops.add(ContentProviderOperation.newUpdate(d).withSelection("raw_contact_id=? AND mimetype=? AND data1=?",
arrayOf(r, Phone.CONTENT_ITEM_TYPE, c.number)).withValue(Phone.NUMBER, num).build())
photo?.let {
ops.add(ContentProviderOperation.newDelete(d).withSelection("raw_contact_id=? AND mimetype=?", arrayOf(r, PH.CONTENT_ITEM_TYPE)).build())
ops.add(ContentProviderOperation.newInsert(d).withValue("raw_contact_id", raw).withValue("mimetype", PH.CONTENT_ITEM_TYPE)
.withValue(PH.PHOTO, it).build())
}
contentResolver.applyBatch(ContactsContract.AUTHORITY, ops)
true
}
} catch (e: Exception) { false }
fun MainActivity.newContact(prefill: String = "") { form(null, prefill) }
fun MainActivity.form(c: Contact?, prefill: String, onDone: () -> Unit = { }) {
if (checkSelfPermission(Manifest.permission.WRITE_CONTACTS) != PackageManager.PERMISSION_GRANTED) {
toast("Consenti l'accesso ai contatti e riprova"); askPerms(); return
}
photo = null
var closeIt: () -> Unit = { }
val page = LinearLayout(this).apply {
orientation = LinearLayout.VERTICAL; fitsSystemWindows = true
setBackgroundColor(bg()); setPadding(dp(28), dp(36), dp(28), dp(24))
}
page.addView(TextView(this).apply {
text = if (c == null) "Nuovo Contatto" else "Modifica contatto"; textSize = 32f; typeface = Typeface.DEFAULT_BOLD; setTextColor(testo())
})
val pick = FrameLayout(this).apply {
setOnClickListener { startActivityForResult(Intent(Intent.ACTION_GET_CONTENT).setType("image/*"), 3) }
}
val pic = avatar(if (c != null) contactPhoto(c.id) else null)
photoView = pic
pick.addView(pic, FP(dp(140), dp(140)))
pick.addView(iconView("plus", Color.BLACK, 8).apply { background = circle(lime()) },
FP(dp(42), dp(42), Gravity.BOTTOM or Gravity.END))
page.addView(pick, LP(dp(146), dp(146)).apply {
gravity = Gravity.CENTER_HORIZONTAL; setMargins(0, dp(28), 0, dp(24)) })
fun row(name: String, v: View) {
val line = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
line.addView(TextView(this).apply { text = name; textSize = 18f; setTextColor(testo()) }, LP(dp(96), -2))
line.addView(v, LP(0, -2, 1f))
page.addView(line, LP(-1, dp(56)))
}
fun field(type: Int) = EditText(this).apply {
inputType = type; setTextColor(testo())
backgroundTintList = android.content.res.ColorStateList.valueOf(testo())
}
val words = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_WORDS
val nm = if (c != null) names(c) else Pair("", "")
val first = field(words).apply { setText(nm.first) }
val last = field(words).apply { setText(nm.second) }
val num = field(InputType.TYPE_CLASS_PHONE).apply { setText(c?.number ?: prefill) }
row("Nome", first); row("Cognome", last); row("Numero", num)
var chosen = Triple("", null as String?, null as Int?)
if (c == null) {
val list = places()
chosen = list[0]
val dest = TextView(this).apply {
text = chosen.first + "  ▾"; textSize = 15f; setTextColor(testo())
background = pill(surface()); setPadding(dp(14), dp(10), dp(14), dp(10))
}
dest.setOnClickListener {
AlertDialog.Builder(this).setTitle("Salva in")
.setItems(list.map { it.first }.toTypedArray()) { _, i ->
chosen = list[i]; dest.text = chosen.first + "  ▾"
}.show()
}
row("Salva in", dest)
}
page.addView(View(this), LP(1, 0, 1f))
val ok = TextView(this).apply {
text = "Salva"; textSize = 20f; setTextColor(Color.BLACK); gravity = Gravity.CENTER
background = pill(lime())
setOnClickListener {
val f = first.text.toString().trim()
val l = last.text.toString().trim()
val n = num.text.toString().trim()
if ((f + l).isEmpty() || n.isEmpty()) toast("Inserisci nome e numero")
else if (c != null) {
if (update(c, f, l, n)) { toast("Contatto aggiornato"); closeIt(); loadContacts(); onDone() }
else toast("Impossibile modificare questo contatto")
} else if (save(f, l, n, chosen.second, chosen.third)) {
toast(if (chosen.third != null && photo != null) "Salvato sulla SIM (senza foto)" else "Contatto salvato")
closeIt(); loadContacts()
} else toast("Impossibile salvare qui")
}
}
page.addView(ok, LP(dp(160), dp(52)).apply { gravity = Gravity.END })
closeIt = showPage(page)
}
