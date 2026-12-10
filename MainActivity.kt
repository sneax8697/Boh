package com.example.simpledialer
import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.app.Dialog
import android.content.ContentProviderOperation
import android.content.ContentValues
import android.graphics.*
import android.graphics.drawable.Drawable
import android.provider.ContactsContract
import android.telephony.SubscriptionManager
import android.app.role.RoleManager
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioManager
import android.media.ToneGenerator
import android.net.Uri
import android.os.Bundle
import android.os.Build
import android.provider.ContactsContract.CommonDataKinds.StructuredName as SN
import android.provider.ContactsContract.CommonDataKinds.Photo as PH
import android.text.InputType
import android.provider.ContactsContract.CommonDataKinds.Phone
import android.telecom.TelecomManager
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.MotionEvent
import android.view.KeyEvent
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.view.animation.AccelerateInterpolator
import android.view.animation.DecelerateInterpolator
import android.widget.*
typealias LP = LinearLayout.LayoutParams
typealias FP = FrameLayout.LayoutParams
class Contact(val name: String, val number: String, val id: Long = 0)
private class Glyph(val kind: String, val c: Int) : Drawable() {
private val p = Paint(Paint.ANTI_ALIAS_FLAG)
override fun draw(canvas: Canvas) {
canvas.save()
canvas.scale(bounds.width() / 24f, bounds.height() / 24f)
if (kind == "search") {
p.color = c; p.style = Paint.Style.STROKE; p.strokeWidth = 1.8f; p.strokeCap = Paint.Cap.ROUND
canvas.drawCircle(10f, 10f, 7f, p); canvas.drawLine(15f, 15f, 21f, 21f, p)
} else {
p.color = 0xFFC4C6C8.toInt(); canvas.drawCircle(12f, 12f, 12f, p)
p.color = 0xFFF0F0F0.toInt(); canvas.drawCircle(12f, 9.5f, 4.3f, p)
val body = Path().apply { addOval(RectF(4f, 16f, 20f, 30f), Path.Direction.CW) }
body.op(Path().apply { addCircle(12f, 12f, 12f, Path.Direction.CW) }, Path.Op.INTERSECT)
canvas.drawPath(body, p)
}
canvas.restore()
}
override fun setAlpha(a: Int) { p.alpha = a }
override fun setColorFilter(f: ColorFilter?) { p.colorFilter = f }
override fun getOpacity() = PixelFormat.TRANSLUCENT
}
class MainActivity : Activity() {
lateinit var headT: TextView
lateinit var searchB: View
var photo: ByteArray? = null
var photoView: ImageView? = null
val all = ArrayList<Contact>()
val shown = ArrayList<Contact>()
var number = ""
var tone: ToneGenerator? = null
lateinit var numT: TextView
lateinit var dialerView: LinearLayout
lateinit var contactsView: LinearLayout
lateinit var tabDial: TextView
lateinit var tabCont: TextView
lateinit var search: EditText
lateinit var status: TextView
lateinit var adapter: BaseAdapter
lateinit var fab: ImageView
fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
fun toast(t: String) { Toast.makeText(this, t, Toast.LENGTH_SHORT).show() }
fun testo() = if (dark()) Color.WHITE else Color.BLACK
fun press(i: Int, key: String) {
number += key; numT.text = number
tone?.startTone(i, 120)
}
fun keypad(): LinearLayout {
val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
val keys = listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "*", "0", "#")
val tones = intArrayOf(1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 0, 11)
for (r in 0 until 4) {
val row = LinearLayout(this).apply { gravity = Gravity.CENTER }
for (c in 0 until 3) {
val i = r * 3 + c
val b = TextView(this).apply {
text = keys[i]; textSize = 28f; gravity = Gravity.CENTER; setTextColor(testo())
background = circle(surface())
layoutParams = LP(dp(72), dp(72)).apply { setMargins(dp(14), dp(6), dp(14), dp(6)) }
setOnClickListener { press(tones[i], keys[i]) }
if (keys[i] == "0") setOnLongClickListener { press(0, "+"); true }
}
row.addView(b)
}
col.addView(row)
}
return col
}
fun newRow(): LinearLayout {
val row = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL; setPadding(dp(16), dp(8), dp(12), dp(8)) }
val av = TextView(this).apply {
textSize = 19f; typeface = Typeface.DEFAULT_BOLD; gravity = Gravity.CENTER; setTextColor(testo())
background = circle(surface())
}
val info = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
info.addView(TextView(this).apply { textSize = 17f; setTextColor(testo()); maxLines = 1 })
info.addView(TextView(this).apply { textSize = 13f; setTextColor(muted()); maxLines = 1 })
val ph = iconView("phone", lime(), 12).apply { isFocusable = false }
row.addView(av, LP(dp(46), dp(46)))
row.addView(info, LP(0, -2, 1f).apply { leftMargin = dp(14) })
row.addView(ph, LP(dp(48), dp(48)))
return row
}
fun filter(q: String) {
val s = q.trim().lowercase()
val d = q.filter { it.isDigit() }
shown.clear()
shown.addAll(all.filter { s.isEmpty() || it.name.lowercase().contains(s) ||
(d.isNotEmpty() && it.number.filter { ch -> ch.isDigit() }.contains(d)) })
adapter.notifyDataSetChanged()
status.visibility = if (shown.isEmpty()) View.VISIBLE else View.GONE
}
fun loadContacts() {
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
contentResolver.query(Phone.CONTENT_URI, arrayOf(Phone.DISPLAY_NAME, Phone.NUMBER, Phone.CONTACT_ID), null, null,
Phone.DISPLAY_NAME + " COLLATE NOCASE ASC")?.use { c ->
while (c.moveToNext()) {
val n = c.getString(0) ?: continue
val num = c.getString(1) ?: continue
if (seen.add(n + "|" + num.filter { it.isDigit() })) list.add(Contact(n, num, c.getLong(2)))
}
}
} catch (e: Exception) { }
runOnUiThread { all.clear(); all.addAll(list); filter(search.text.toString()) }
}.start()
}
fun askPerms() {
val need = listOf(Manifest.permission.CALL_PHONE, Manifest.permission.READ_CONTACTS,
Manifest.permission.READ_PHONE_STATE, Manifest.permission.WRITE_CONTACTS)
.filter { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
if (need.isNotEmpty()) requestPermissions(need.toTypedArray(), 2) else loadContacts()
}
fun call(num: String) {
if (num.isBlank()) return
if (checkSelfPermission(Manifest.permission.CALL_PHONE) != PackageManager.PERMISSION_GRANTED) {
askPerms(); return
}
try {
getSystemService(TelecomManager::class.java).placeCall(Uri.fromParts("tel", num, null), Bundle())
} catch (e: Exception) { toast("Impossibile avviare la chiamata") }
}
fun showTab(dial: Boolean) {
dialerView.visibility = if (dial) View.VISIBLE else View.GONE
contactsView.visibility = if (dial) View.GONE else View.VISIBLE
fab.visibility = contactsView.visibility
headT.text = if (dial) "Telefono" else "Contatti"
searchB.visibility = contactsView.visibility
if (dial) { search.setText(""); search.visibility = View.GONE }
tabDial.setTextColor(if (dial) lime() else muted())
tabCont.setTextColor(if (dial) muted() else lime())
}
fun hideSearch() {
val im = getSystemService(InputMethodManager::class.java)
im.hideSoftInputFromWindow(search.windowToken, 0)
search.clearFocus(); search.visibility = View.GONE
}
override fun onBackPressed() {
if (search.visibility == View.VISIBLE) { search.setText(""); hideSearch() } else super.onBackPressed()
}
override fun onCreate(b: Bundle?) {
super.onCreate(b)
actionBar?.hide()
paintBars()
try { tone = ToneGenerator(AudioManager.STREAM_MUSIC, 70) } catch (e: Exception) { }
val root = LinearLayout(this).apply {
orientation = LinearLayout.VERTICAL; fitsSystemWindows = true; setBackgroundColor(bg())
}
val frame = FrameLayout(this)
numT = TextView(this).apply { textSize = 34f; setTextColor(testo()); gravity = Gravity.CENTER; maxLines = 1 }
val bottom = LinearLayout(this).apply { gravity = Gravity.CENTER }
val add = iconView("addUser", testo(), 22).apply { setOnClickListener { newContact(number) } }
val go = iconView("phone", bg(), 22).apply { background = circle(lime()); setOnClickListener { call(number) } }
val del = iconView("back", testo(), 22).apply {
setOnClickListener { number = number.dropLast(1); numT.text = number }
setOnLongClickListener { number = ""; numT.text = number; true }
}
for (v in listOf(add, go, del))
bottom.addView(v, LP(dp(72), dp(72)).apply { setMargins(dp(14), dp(6), dp(14), dp(6)) })
dialerView = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER }
dialerView.addView(numT, LP(-1, dp(90))); dialerView.addView(keypad()); dialerView.addView(bottom)
search = EditText(this).apply {
hint = "Cerca nome o numero"; setHintTextColor(muted()); setTextColor(testo())
textSize = 16f; isSingleLine = true; background = pill(surface())
imeOptions = EditorInfo.IME_ACTION_SEARCH
setOnEditorActionListener { _, id, e ->
if (id == EditorInfo.IME_ACTION_SEARCH || id == EditorInfo.IME_ACTION_DONE || (e != null && e.keyCode == KeyEvent.KEYCODE_ENTER)) { hideSearch(); true } else false
}
setPadding(dp(20), dp(12), dp(20), dp(12))
addTextChangedListener(object : TextWatcher {
override fun afterTextChanged(s: Editable?) { filter(s.toString()) }
override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) { }
override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) { }
})
}
search.visibility = View.GONE
val header = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL; setPadding(dp(22), dp(24), dp(20), dp(8)) }
headT = TextView(this).apply { textSize = 40f; typeface = Typeface.DEFAULT_BOLD; setTextColor(testo()) }
searchB = View(this).apply {
background = Glyph("search", testo())
setOnClickListener {
if (search.visibility == View.VISIBLE) { search.setText(""); search.visibility = View.GONE }
else { search.visibility = View.VISIBLE; search.requestFocus() }
}
}
header.addView(headT, LP(0, -2, 1f))
header.addView(searchB, LP(dp(30), dp(30)))
status = TextView(this).apply {
textSize = 15f; setTextColor(muted()); gravity = Gravity.CENTER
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
(row.getChildAt(0) as TextView).text = c.name.take(1).uppercase()
val info = row.getChildAt(1) as LinearLayout
(info.getChildAt(0) as TextView).text = c.name
(info.getChildAt(1) as TextView).text = c.number
row.getChildAt(2).setOnClickListener { call(c.number) }
return row
}
}
val list = ListView(this).apply {
divider = null; isFastScrollEnabled = true; this.adapter = this@MainActivity.adapter
setOnItemClickListener { _, _, i, _ -> showCard(shown[i]) }
}
contactsView = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
contactsView.addView(search, LP(-1, -2).apply { setMargins(dp(16), dp(16), dp(16), dp(8)) })
contactsView.addView(status); contactsView.addView(list, LP(-1, 0, 1f))
frame.addView(dialerView); frame.addView(contactsView)
fab = iconView("plus", bg(), 16).apply {
background = circle(lime()); elevation = dp(6).toFloat(); setOnClickListener { newContact() }
}
frame.addView(fab, FP(dp(60), dp(60), Gravity.BOTTOM or Gravity.END)
.apply { setMargins(0, 0, dp(22), dp(22)) })
val tabs = LinearLayout(this)
tabDial = TextView(this).apply { text = "Tastiera"; gravity = Gravity.CENTER; setOnClickListener { showTab(true) } }
tabCont = TextView(this).apply { text = "Contatti"; gravity = Gravity.CENTER; setOnClickListener { showTab(false) } }
for (t in listOf(tabDial, tabCont)) tabs.addView(t, LP(0, dp(56), 1f))
root.addView(header)
root.addView(frame, LP(-1, 0, 1f)); root.addView(tabs)
setContentView(root)
showTab(true)
intent?.data?.schemeSpecificPart?.let { number = it; numT.text = it }
if (Build.VERSION.SDK_INT >= 29) {
val rm = getSystemService(RoleManager::class.java)
if (rm.isRoleAvailable(RoleManager.ROLE_DIALER) && !rm.isRoleHeld(RoleManager.ROLE_DIALER))
startActivityForResult(rm.createRequestRoleIntent(RoleManager.ROLE_DIALER), 1)
else askPerms()
} else askPerms()
}
override fun onDestroy() { tone?.release(); super.onDestroy() }
override fun onActivityResult(rc: Int, res: Int, d: Intent?) {
super.onActivityResult(rc, res, d)
if (rc == 3) { d?.data?.let { setPhoto(it) } } else askPerms()
}
override fun onRequestPermissionsResult(rc: Int, p: Array<out String>, r: IntArray) {
super.onRequestPermissionsResult(rc, p, r)
loadContacts()
}
fun setPhoto(uri: Uri) {
try {
val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, o) }
o.inSampleSize = maxOf(1, minOf(o.outWidth, o.outHeight) / 512)
o.inJustDecodeBounds = false
val src = contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, o) } ?: return
val side = minOf(src.width, src.height)
val sq = Bitmap.createBitmap(src, (src.width - side) / 2, (src.height - side) / 2, side, side)
val small = Bitmap.createScaledBitmap(sq, 512, 512, true)
val out = java.io.ByteArrayOutputStream()
small.compress(Bitmap.CompressFormat.JPEG, 90, out)
photo = out.toByteArray()
photoView?.setImageBitmap(small)
} catch (e: Exception) { toast("Impossibile caricare la foto") }
}
fun places(): List<Triple<String, String?, Int?>> {
val res = ArrayList<Triple<String, String?, Int?>>()
val names = LinkedHashSet<String>()
for (uri in listOf(ContactsContract.Settings.CONTENT_URI, ContactsContract.RawContacts.CONTENT_URI)) {
try {
contentResolver.query(uri, arrayOf("account_name", "account_type"), null, null, null)?.use {
while (it.moveToNext()) if (it.getString(1) == "com.google") it.getString(0)?.let { n -> names.add(n) }
}
} catch (e: Exception) { }
}
for (n in names) res.add(Triple("Google · $n", n, null))
res.add(Triple("Telefono", null, null))
try {
getSystemService(SubscriptionManager::class.java).activeSubscriptionInfoList?.forEach {
res.add(Triple("SIM ${it.simSlotIndex + 1} · ${it.displayName}", null, it.subscriptionId))
}
} catch (e: SecurityException) { }
return res
}
fun save(first: String, last: String, num: String, account: String?, sim: Int?): Boolean = try {
if (sim != null) {
val v = ContentValues()
val full = "$first $last".trim()
val uri = if (Build.VERSION.SDK_INT >= 31) {
v.put("name", full); v.put("phone_number", num)
Uri.parse("content://com.android.simphonebook/subid/$sim/adn")
} else {
v.put("tag", full); v.put("number", num)
Uri.parse("content://icc/adn/subId/$sim")
}
contentResolver.insert(uri, v) != null
} else {
val ops = ArrayList<ContentProviderOperation>()
ops.add(ContentProviderOperation.newInsert(ContactsContract.RawContacts.CONTENT_URI)
.withValue("account_type", if (account == null) null else "com.google")
.withValue("account_name", account).build())
fun data(mime: String) = ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI)
.withValueBackReference("raw_contact_id", 0).withValue("mimetype", mime)
ops.add(data(SN.CONTENT_ITEM_TYPE)
.withValue(SN.GIVEN_NAME, first)
.withValue(SN.FAMILY_NAME, last).build())
ops.add(data(Phone.CONTENT_ITEM_TYPE).withValue(Phone.NUMBER, num)
.withValue(Phone.TYPE, Phone.TYPE_MOBILE).build())
photo?.let {
ops.add(data(PH.CONTENT_ITEM_TYPE)
.withValue(PH.PHOTO, it).build())
}
contentResolver.applyBatch(ContactsContract.AUTHORITY, ops)
true
}
} catch (e: Exception) { false }
fun avatar(bm: Bitmap?) = ImageView(this).apply {
background = Glyph("user", 0); scaleType = ImageView.ScaleType.CENTER_CROP
outlineProvider = object : android.view.ViewOutlineProvider() {
override fun getOutline(v: View, o: Outline) { o.setOval(0, 0, v.width, v.height) }
}
clipToOutline = true
if (bm != null) setImageBitmap(bm)
}
fun contactPhoto(id: Long): Bitmap? = try {
ContactsContract.Contacts.openContactPhotoInputStream(contentResolver,
Uri.withAppendedPath(ContactsContract.Contacts.CONTENT_URI, id.toString()), true)?.use { BitmapFactory.decodeStream(it) }
} catch (e: Exception) { null }
fun showPage(page: View): () -> Unit {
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
fun showCard(c: Contact) {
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
fun names(c: Contact): Pair<String, String> {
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
fun update(c: Contact, first: String, last: String, num: String): Boolean = try {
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
ops.add(ContentProviderOperati
