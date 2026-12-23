package vn.family.assets

import android.content.Context
import android.net.Uri
import android.webkit.MimeTypeMap
import androidx.compose.runtime.*
import kotlinx.serialization.*
import kotlinx.serialization.json.Json
import java.io.File
import java.text.Normalizer
import java.time.LocalDate
import java.util.UUID
import java.util.zip.*

fun newId() = UUID.randomUUID().toString()

@Serializable data class Member(val id: String = newId(), val name: String)
@Serializable data class Item(
    val id: String = newId(), val name: String = "", val category: String = CATEGORIES[0],
    val ownerId: String? = null, // null = đồ chung
    val location: String = "", val condition: String = CONDITIONS[0],
    val bought: String = "", val expires: String = "", val features: String = "",
    val species: String = "", val harvest: String = "", val note: String = "",
    val media: List<String> = emptyList()
) {
    val expired get() = runCatching { LocalDate.parse(expires).isBefore(LocalDate.now()) }.getOrDefault(false)
    val discard get() = condition == "Hỏng - cần vứt" || expired
}
@Serializable data class Db(val members: List<Member> = emptyList(), val items: List<Item> = emptyList())

val CATEGORIES = listOf("Quần áo", "Giày dép", "Chăn màn", "Điện máy", "Phương tiện", "Gia dụng",
    "Đồ làm vườn", "Cây cối", "Ao cá", "Nhà cửa", "Tường rào", "Giấy tờ - Sổ sách", "Khác")
val CONDITIONS = listOf("Tốt", "Cũ", "Cần sửa", "Hỏng - cần vứt")

/** Bỏ dấu tiếng Việt để gõ "tu lanh" vẫn ra "Tủ lạnh". */
fun String.plain() = Normalizer.normalize(lowercase(), Normalizer.Form.NFD)
    .replace(Regex("\\p{Mn}+"), "").replace('đ', 'd')

object Store {
    private val json = Json { ignoreUnknownKeys = true }
    private lateinit var dir: File
    var db by mutableStateOf(Db()); private set
    var loadError by mutableStateOf(false); private set
    val mediaDir get() = File(dir, "media").apply { mkdirs() }

    fun init(c: Context) {
        dir = c.filesDir
        val f = File(dir, "data.json")
        if (f.exists()) runCatching { db = json.decodeFromString<Db>(f.readText()) }.onFailure { loadError = true }
    }

    fun save(new: Db) {
        check(!loadError) { "Dữ liệu cũ bị lỗi, không ghi đè" }
        val tmp = File(dir, "data.tmp")
        tmp.writeText(json.encodeToString(new))
        check(tmp.renameTo(File(dir, "data.json"))) { "Không lưu được" }
        db = new
    }

    /** Xóa ảnh/video không còn món đồ nào dùng. */
    fun cleanMedia() {
        val used = db.items.flatMap { it.media }.toSet()
        mediaDir.listFiles()?.filter { it.name !in used }?.forEach { it.delete() }
    }

    fun addMedia(c: Context, uri: Uri): String {
        val ext = MimeTypeMap.getSingleton().getExtensionFromMimeType(c.contentResolver.getType(uri)) ?: "bin"
        val name = "${newId()}.$ext"
        c.contentResolver.openInputStream(uri)!!.use { i -> File(mediaDir, name).outputStream().use { i.copyTo(it) } }
        return name
    }

    fun export(c: Context, uri: Uri) = ZipOutputStream(c.contentResolver.openOutputStream(uri, "wt")!!).use { z ->
        z.putNextEntry(ZipEntry("data.json")); z.write(json.encodeToString(db).toByteArray())
        db.items.flatMap { it.media }.map { File(mediaDir, it) }.filter { it.exists() }.forEach { f ->
            z.putNextEntry(ZipEntry("media/${f.name}")); f.inputStream().use { it.copyTo(z) }
        }
    }

    /** Giải nén ra thư mục tạm, kiểm tra xong mới thay dữ liệu hiện tại. */
    fun import(c: Context, uri: Uri) {
        val tmp = File(c.cacheDir, "import").apply { deleteRecursively(); File(this, "media").mkdirs() }
        ZipInputStream(c.contentResolver.openInputStream(uri)!!).use { z ->
            val ok = Regex("data\\.json|media/[\\w-]+\\.\\w+") // chặn zip-slip
            generateSequence { z.nextEntry }.filter { ok.matches(it.name) }.forEach { e ->
                File(tmp, e.name).outputStream().use { z.copyTo(it) }
            }
        }
        val new = json.decodeFromString<Db>(File(tmp, "data.json").readText())
        File(tmp, "media").listFiles()?.forEach { it.copyTo(File(mediaDir, it.name), overwrite = true) }
        loadError = false
        save(new); cleanMedia(); tmp.deleteRecursively()
    }
}
