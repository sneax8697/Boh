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
import android.widget.*
class Contact(val name: String, val number: String)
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
@Deprecated("Deprecated in Java")
override fun getOpacity() = PixelFormat.TRANSLUCENT
}
class MainActivity : Activity() {
private lateinit var headT: TextView
private lateinit var searchB: View
private var photo: ByteArray? = null
private var photoView: ImageView? = null
private val all = ArrayList<Contact>()
private val shown = ArrayList<Contact>()
private var number = ""
private var tone: ToneGenerator? = null
private lateinit var numT: TextView
private lateinit var dialerView: LinearLayout
private lateinit var contactsView: LinearLayout
private lateinit var tabDial: TextView
private lateinit var tabCont: TextView
private lateinit var search: EditText
private lateinit var status: TextView
private lateinit var adapter: BaseAdapter
private lateinit var fab: ImageView
fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
fun toast(t: String) { Toast.makeText(this, t, Toast.LENGTH_SHORT).show() }
private fun testo() = if (dark()) Color.WHITE else Color.BLACK
private fun press(i: Int, key: String) {
number += key; numT.text = number
tone?.startTone(i, 120)
}
private fun keypad(): LinearLayout {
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
layoutParams = LinearLayout.LayoutParams(dp(72), dp(72)).apply { setMargins(dp(14), dp(6), dp(14), dp(6)) }
setOnClickListener { press(tones[i], keys[i]) }
if (keys[i] == "0") setOnLongClickListener { press(0, "+"); true }
}
row.addView(b)
}
col.addView(row)
}
return col
}
private fun newRow(): LinearLayout {
val row = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL; setPadding(dp(16), dp(8), dp(12), dp(8)) }
val av = TextView(this).apply {
textSize = 19f; typeface = Typeface.DEFAULT_BOLD; gravity = Gravity.CENTER; setTextColor(testo())
background = circle(surface())
}
val info = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
info.addView(TextView(this).apply { textSize = 17f; setTextColor(testo()); maxLines = 1 })
info.addView(TextView(this).apply { textSize = 13f; setTextColor(muted()); maxLines = 1 })
val ph = iconView("phone", lime(), 12).apply { isFocusable = false }
row.addView(av, LinearLayout.LayoutParams(dp(46), dp(46)))
row.addView(info, LinearLayout.LayoutParams(0, -2, 1f).apply { leftMargin = dp(14) })
row.addView(ph, LinearLayout.LayoutParams(dp(48), dp(48)))
return row
}
private fun filter(q: String) {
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
contentResolver.query(Phone.CONTENT_URI, arrayOf(Phone.DISPLAY_NAME, Phone.NUMBER), null, null,
Phone.DISPLAY_NAME + " COLLATE NOCASE ASC")?.use { c ->
while (c.moveToNext()) {
val n = c.getString(0) ?: continue
val num = c.getString(1) ?: continue
if (seen.add(n + "|" + num.filter { it.isDigit() })) list.add(Contact(n, num))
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
private fun showTab(dial: Boolean) {
dialerView.visibility = if (dial) View.VISIBLE else View.GONE
contactsView.visibility = if (dial) View.GONE else View.VISIBLE
fab.visibility = contactsView.visibility
headT.text = if (dial) "Telefono" else "Contatti"
searchB.visibility = contactsView.visibility
if (dial) { search.setText(""); search.visibility = View.GONE }
val v = if (dial) dialerView else contactsView
v.alpha = 0f
v.translationX = if (dial) -dp(48).toFloat() else dp(48).toFloat()
v.animate().alpha(1f).translationX(0f).setDuration(240).start()
tabDial.setTextColor(if (dial) lime() else muted())
tabCont.setTextColor(if (dial) muted() else lime())
}
private var dx0 = 0f
private var dy0 = 0f
private fun hideSearch() {
val im = getSystemService(InputMethodManager::class.java)
im.hideSoftInputFromWindow(search.windowToken, 0)
search.clearFocus(); search.visibility = View.GONE
}
override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
if (ev.action == MotionEvent.ACTION_DOWN) { dx0 = ev.x; dy0 = ev.y }
if (ev.action == MotionEvent.ACTION_UP) {
val dx = ev.x - dx0; val dy = ev.y - dy0
if (Math.abs(dx) > dp(90) && Math.abs(dx) > Math.abs(dy) * 2) {
val toDial = dx > 0
if (toDial != (dialerView.visibility == View.VISIBLE)) showTab(toDial)
}
}
return super.dispatchTouchEvent(ev)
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
bottom.addView(v, LinearLayout.LayoutParams(dp(72), dp(72)).apply { setMargins(dp(14), dp(6), dp(14), dp(6)) })
dialerView = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER }
dialerView.addView(numT, LinearLayout.LayoutParams(-1, dp(90))); dialerView.addView(keypad()); dialerView.addView(bottom)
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
header.addView(headT, LinearLayout.LayoutParams(0, -2, 1f))
header.addView(searchB, LinearLayout.LayoutParams(dp(30), dp(30)))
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
contactsView.addView(search, LinearLayout.LayoutParams(-1, -2).apply { setMargins(dp(16), dp(16), dp(16), dp(8)) })
contactsView.addView(status); contactsView.addView(list, LinearLayout.LayoutParams(-1, 0, 1f))
frame.addView(dialerView); frame.addView(contactsView)
fab = iconView("plus", bg(), 16).apply {
background = circle(lime()); elevation = dp(6).toFloat(); setOnClickListener { newContact() }
}
frame.addView(fab, FrameLayout.LayoutParams(dp(60), dp(60), Gravity.BOTTOM or Gravity.END)
.apply { setMargins(0, 0, dp(22), dp(22)) })
val tabs = LinearLayout(this)
tabDial = TextView(this).apply { text = "Tastiera"; gravity = Gravity.CENTER; setOnClickListener { showTab(true) } }
tabCont = TextView(this).apply { text = "Contatti"; gravity = Gravity.CENTER; setOnClickListener { showTab(false) } }
for (t in listOf(tabDial, tabCont)) tabs.addView(t, LinearLayout.LayoutParams(0, dp(56), 1f))
root.addView(header)
root.addView(frame, LinearLayout.LayoutParams(-1, 0, 1f)); root.addView(tabs)
setContentView(root)
showTab(true)
intent?.data?.schemeSpecificPart?.let { number = it; numT.text = it }
if (android.os.Build.VERSION.SDK_INT >= 29) {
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
private fun setPhoto(uri: Uri) {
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
private fun places(): List<Triple<String, String?, Int?>> {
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
private fun save(first: String, last: String, num: String, account: String?, sim: Int?): Boolean = try {
if (sim != null) {
val v = ContentValues()
val full = "$first $last".trim()
val uri = if (android.os.Build.VERSION.SDK_INT >= 31) {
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
ops.add(data(ContactsContract.CommonDataKinds.StructuredName.CONTENT_ITEM_TYPE)
.withValue(ContactsContract.CommonDataKinds.StructuredName.GIVEN_NAME, first)
.withValue(ContactsContract.CommonDataKinds.StructuredName.FAMILY_NAME, last).build())
ops.add(data(Phone.CONTENT_ITEM_TYPE).withValue(Phone.NUMBER, num)
.withValue(Phone.TYPE, Phone.TYPE_MOBILE).build())
photo?.let {
ops.add(data(ContactsContract.CommonDataKinds.Photo.CONTENT_ITEM_TYPE)
.withValue(ContactsContract.CommonDataKinds.Photo.PHOTO, it).build())
}
contentResolver.applyBatch(ContactsContract.AUTHORITY, ops)
true
}
} catch (e: Exception) { false }
private fun newContact(prefill: String = "") {
if (checkSelfPermission(Manifest.permission.WRITE_CONTACTS) != PackageManager.PERMISSION_GRANTED) {
toast("Consenti l'accesso ai contatti e riprova"); askPerms(); return
}
photo = null
var closeIt: () -> Unit = { }
val dlg = object : Dialog(this, if (dark()) android.R.style.Theme_DeviceDefault_NoActionBar
else android.R.style.Theme_DeviceDefault_Light_NoActionBar) {
override fun onBackPressed() { closeIt() }
}
val page = LinearLayout(this).apply {
orientation = LinearLayout.VERTICAL; fitsSystemWindows = true
setBackgroundColor(bg()); setPadding(dp(28), dp(36), dp(28), dp(24))
}
page.addView(TextView(this).apply {
text = "Nuovo Contatto"; textSize = 32f; typeface = Typeface.DEFAULT_BOLD; setTextColor(testo())
})
val pick = FrameLayout(this).apply {
setOnClickListener {
startActivityForResult(Intent(Intent.ACTION_GET_CONTENT).setType("image/*"), 3)
}
}
val pic = ImageView(this).apply {
background = Glyph("user", 0); clipToOutline = false; scaleType = ImageView.ScaleType.CENTER_CROP
outlineProvider = object : android.view.ViewOutlineProvider() {
override fun getOutline(v: View, o: Outline) { o.setOval(0, 0, v.width, v.height) }
}
clipToOutline = true
}
photoView = pic
pick.addView(pic, FrameLayout.LayoutParams(dp(140), dp(140)))
pick.addView(iconView("plus", Color.BLACK, 8).apply { background = circle(lime()) },
FrameLayout.LayoutParams(dp(42), dp(42), Gravity.BOTTOM or Gravity.END))
page.addView(pick, LinearLayout.LayoutParams(dp(146), dp(146)).apply {
gravity = Gravity.CENTER_HORIZONTAL; setMargins(0, dp(28), 0, dp(24)) })
fun row(name: String, v: View) {
val line = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
line.addView(TextView(this).apply { text = name; textSize = 18f; setTextColor(testo()) },
LinearLayout.LayoutParams(dp(96), -2))
line.addView(v, LinearLayout.LayoutParams(0, -2, 1f))
page.addView(line, LinearLayout.LayoutParams(-1, dp(56)))
}
fun field(type: Int) = EditText(this).apply {
inputType = type; setTextColor(testo())
backgroundTintList = android.content.res.ColorStateList.valueOf(testo())
}
val words = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_FLAG_CAP_WORDS
val first = field(words)
val last = field(words)
val num = field(android.text.InputType.TYPE_CLASS_PHONE).apply { setText(prefill) }
row("Nome", first); row("Cognome", last); row("Numero", num)
val list = places()
var chosen = list[0]
val dest = TextView(this).apply {
text = chosen.first + "  ▾"; textSize = 15f; setTextColor(testo())
background = pill(surface()); setPadding(dp(14), dp(10), dp(14), dp(10))
}
dest.setOnClickListener {
AlertDialog.Builder(dlg.context).setTitle("Salva in")
.setItems(list.map { it.first }.toTypedArray()) { _, i ->
chosen = list[i]; dest.text = chosen.first + "  ▾"
}.show()
}
row("Salva in", dest)
page.addView(View(this), LinearLayout.LayoutParams(1, 0, 1f))
val ok = TextView(this).apply {
text = "Salva"; textSize = 20f; setTextColor(Color.BLACK); gravity = Gravity.CENTER
background = pill(lime())
setOnClickListener {
val f = first.text.toString().trim()
val l = last.text.toString().trim()
val n = num.text.toString().trim()
if ((f + l).isEmpty() || n.isEmpty()) toast("Inserisci nome e numero")
else if (save(f, l, n, chosen.second, chosen.third)) {
toast(if (chosen.third != null && photo != null) "Salvato sulla SIM (senza foto)" else "Contatto salvato")
closeIt(); loadContacts()
} else toast("Impossibile salvare qui")
}
}
page.addView(ok, LinearLayout.LayoutParams(dp(160), dp(52)).apply { gravity = Gravity.END })
dlg.setContentV
