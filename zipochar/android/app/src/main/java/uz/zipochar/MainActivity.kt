package uz.zipochar

import android.app.Activity
import android.app.AlertDialog
import android.content.ActivityNotFoundException
import android.content.ContentValues
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.text.InputType
import android.webkit.MimeTypeMap
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.FileProvider
import net.lingala.zip4j.ZipFile
import java.io.File

class MainActivity : Activity() {
    private lateinit var info: TextView
    private lateinit var list: ListView
    private lateinit var btnExtract: Button
    private lateinit var btnSave: Button
    private lateinit var adapter: ArrayAdapter<String>
    private val names = mutableListOf<String>()
    private var zipCopy: File? = null
    private var zipName = "zip"
    private var extracted = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(32, 64, 32, 32)
        }
        val pick = Button(this).apply {
            text = "Zip fayl tanlash"
            setOnClickListener { pickZip() }
        }
        info = TextView(this).apply {
            text = "Zip fayl tanlanmagan"
            textSize = 16f
            setPadding(0, 24, 0, 24)
        }
        btnExtract = Button(this).apply {
            text = "Ochish (yoyish)"
            isEnabled = false
            setOnClickListener { extract() }
        }
        btnSave = Button(this).apply {
            text = "Yuklamalar (Download) papkasiga saqlash"
            isEnabled = false
            setOnClickListener { saveAll() }
        }
        list = ListView(this)
        adapter = ArrayAdapter(this, android.R.layout.simple_list_item_1, names)
        list.adapter = adapter
        list.setOnItemClickListener { _, _, pos, _ -> openEntry(names[pos]) }

        root.addView(pick)
        root.addView(info)
        root.addView(btnExtract)
        root.addView(btnSave)
        root.addView(list, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
        setContentView(root)

        val i = intent
        if (i != null && i.action == Intent.ACTION_VIEW && i.data != null) {
            loadZip(i.data!!)
        }
    }

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_LONG).show()

    private fun pickZip() {
        val i = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
        }
        startActivityForResult(i, 1)
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == 1 && resultCode == RESULT_OK && data?.data != null) loadZip(data.data!!)
    }

    private fun displayName(uri: Uri): String? {
        return try {
            contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
        } catch (e: Exception) {
            null
        }
    }

    private fun loadZip(uri: Uri) {
        info.text = "O'qilmoqda..."
        Thread {
            try {
                val f = File(cacheDir, "input.zip")
                contentResolver.openInputStream(uri)!!.use { inp -> f.outputStream().use { inp.copyTo(it) } }
                val z = ZipFile(f)
                val entries = z.fileHeaders.filter { !it.isDirectory }.map { it.fileName }
                val nm = displayName(uri) ?: "zip"
                runOnUiThread {
                    zipCopy = f
                    zipName = nm.removeSuffix(".zip").removeSuffix(".ZIP")
                    extracted = false
                    names.clear()
                    names.addAll(entries)
                    adapter.notifyDataSetChanged()
                    info.text = "$nm: ${entries.size} ta fayl"
                    btnExtract.isEnabled = true
                    btnSave.isEnabled = false
                }
            } catch (e: Exception) {
                runOnUiThread { info.text = "Xato: bu zip emas yoki buzilgan" }
            }
        }.start()
    }

    private fun extract() {
        val f = zipCopy ?: return
        val encrypted = try { ZipFile(f).isEncrypted } catch (e: Exception) { false }
        if (encrypted) askPassword { pwd -> doExtract(f, pwd) } else doExtract(f, null)
    }

    private fun askPassword(onOk: (String) -> Unit) {
        val et = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        }
        AlertDialog.Builder(this)
            .setTitle("Zip paroli")
            .setView(et)
            .setPositiveButton("OK") { _, _ -> onOk(et.text.toString()) }
            .setNegativeButton("Bekor", null)
            .show()
    }

    private fun doExtract(f: File, pwd: String?) {
        info.text = "Ochilmoqda..."
        Thread {
            try {
                val out = File(filesDir, "out")
                out.deleteRecursively()
                out.mkdirs()
                val z = ZipFile(f)
                if (pwd != null) z.setPassword(pwd.toCharArray())
                z.extractAll(out.absolutePath)
                runOnUiThread {
                    extracted = true
                    info.text = "Ochildi. Ro'yxatdan faylni bossangiz, ochiladi."
                    btnSave.isEnabled = true
                }
            } catch (e: Exception) {
                runOnUiThread { info.text = "Xato: parol noto'g'ri yoki fayl buzilgan" }
            }
        }.start()
    }

    private fun mimeOf(f: File): String {
        val ext = f.extension.lowercase()
        if (ext == "apk") return "application/vnd.android.package-archive"
        return MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "application/octet-stream"
    }

    private fun openEntry(name: String) {
        if (!extracted) {
            toast("Avval \"Ochish\" tugmasini bosing")
            return
        }
        val base = File(filesDir, "out")
        val f = File(base, name)
        if (!f.exists() || !f.canonicalPath.startsWith(base.canonicalPath)) {
            toast("Fayl topilmadi")
            return
        }
        val uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", f)
        val i = Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, mimeOf(f))
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        try {
            startActivity(i)
        } catch (e: ActivityNotFoundException) {
            toast("Bu faylni ochadigan ilova topilmadi")
        }
    }

    private fun saveAll() {
        Thread {
            var n = 0
            try {
                val base = File(filesDir, "out")
                base.walkTopDown().filter { it.isFile }.forEach { f ->
                    val rel = f.relativeTo(base).path
                    val dir = rel.substringBeforeLast('/', "")
                    val sub = if (dir.isEmpty()) "" else "/$dir"
                    val cv = ContentValues().apply {
                        put(MediaStore.Downloads.DISPLAY_NAME, f.name)
                        put(MediaStore.Downloads.MIME_TYPE, mimeOf(f))
                        put(MediaStore.Downloads.RELATIVE_PATH, "Download/ZipOchar/$zipName$sub")
                    }
                    val u = contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, cv)
                    if (u != null) {
                        contentResolver.openOutputStream(u)!!.use { o -> f.inputStream().use { it.copyTo(o) } }
                        n++
                    }
                }
                runOnUiThread { toast("$n ta fayl saqlandi: Download/ZipOchar/$zipName") }
            } catch (e: Exception) {
                runOnUiThread { toast("Saqlashda xato: ${e.message}") }
            }
        }.start()
    }
}
