package vn.family.assets

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import androidx.compose.runtime.*
import kotlinx.serialization.*
import kotlinx.serialization.json.Json
import java.io.File
import java.text.Normalizer
import java.time.LocalDate
import java.util.UUID
import java.util.zip.*

private val random = java.security.SecureRandom()

/** UUID v7: 48 bit đầu là thời điểm tạo (mili giây), phần còn lại ngẫu nhiên. */
fun newId(): String {
    val high = (System.currentTimeMillis() shl 16) or 0x7000L or random.nextInt(4096).toLong()
    val low = (random.nextLong() and 0x3FFFFFFFFFFFFFFFL) or Long.MIN_VALUE
    return UUID(high, low).toString()
}

/** Đổi mã kiểu cũ của đồ đạc sang v7 và sửa liên kết trong ghi chú. */
fun Db.upgraded(): Db {
    val map = items.filter { runCatching { UUID.fromString(it.id).version() }.getOrNull() != 7 }.associate { it.id to newId() }
    if (map.isEmpty()) return this
    return copy(items = items.map { it.copy(id = map[it.id] ?: it.id) },
        plans = plans.map { it.copy(itemId = map[it.itemId] ?: it.itemId) })
}

@Serializable data class Member(val id: String = newId(), val name: String, val deletedAt: Long? = null)
@Serializable data class Loan(val name: String, val borrowed: String = "", val due: String = "")
@Serializable data class Item(
    val id: String = newId(), val name: String = "", val category: String = CATEGORIES[0],
    val ownerId: String? = null, // null = đồ chung
    val location: String = "", val condition: String = CONDITIONS[0],
    val bought: String = "", val expires: String = "", val features: String = "",
    val lat: Double? = null, val lon: Double? = null,
    val quantity: String = "1", val weight: String = "",
    val length: String = "", val width: String = "", val height: String = "",
    val color: String = "", val material: String = "", val brand: String = "", val serial: String = "",
    val loans: List<Loan> = emptyList(),
    val updated: Long = 0, // lần sửa cuối
    val value: Long? = null, // giá trị (đồng)
    val species: String = "", val harvest: String = "", val note: String = "",
    val media: List<String> = emptyList(),
    val fileNames: Map<String, String> = emptyMap(), // tên trong app -> tên gốc
    val deletedAt: Long? = null // khác null = đang trong thùng rác
) {
    val expired get() = runCatching { LocalDate.parse(expires).isBefore(LocalDate.now()) }.getOrDefault(false)
    val discard get() = condition == "Hỏng - cần vứt" || expired
}
@Serializable data class Plan(
    val id: String = newId(), val title: String = "", val type: String = "Mua sắm", val itemId: String? = null,
    val date: String = "", val time: String = "08:00", val note: String = "",
    val repeatMonths: Int = 0,
    val remind: Boolean = true, val done: Boolean = false, val deletedAt: Long? = null
)
@Serializable data class Service(
    val id: String = newId(), val itemId: String, val date: String, val title: String, val cost: Long? = null
)
@Serializable data class Db(val services: List<Service> = emptyList(), val plans: List<Plan> = emptyList(), val members: List<Member> = emptyList(), val items: List<Item> = emptyList())

const val TRASH_DAYS = 30
private const val DAY = 86_400_000L
fun daysLeft(deletedAt: Long) = (TRASH_DAYS - (System.currentTimeMillis() - deletedAt) / DAY).coerceAtLeast(0)
private fun tooOld(t: Long?) = t != null && System.currentTimeMillis() - t >= TRASH_DAYS * DAY

fun money(v: Long): String = java.text.NumberFormat.getIntegerInstance(java.util.Locale("vi", "VN")).format(v) + " đ"

val SORTS = listOf("Mới thêm", "Cũ nhất", "Mới sửa", "Tên A → Z", "Tên Z → A",
    "Giá trị cao → thấp", "Giá trị thấp → cao", "Sắp hết hạn", "Mới mua")
var itemSort by mutableStateOf(SORTS[0]) // giữ lựa chọn khi mở món đồ rồi quay lại

/** Thời điểm tạo lấy từ 48 bit đầu của UUID v7. */
private fun Item.created() = runCatching { UUID.fromString(id).mostSignificantBits ushr 16 }.getOrDefault(0L)

fun List<Item>.sortedFor(sort: String): List<Item> {
    val collator = java.text.Collator.getInstance(java.util.Locale("vi", "VN"))
    val byName = Comparator<Item> { a, b -> collator.compare(a.name, b.name) }
    val newest = asReversed().sortedByDescending { it.created() }
    return when (sort) {
        "Cũ nhất" -> sortedBy { it.created() }
        "Mới sửa" -> sortedByDescending { maxOf(it.updated, it.created()) }
        "Tên A → Z" -> sortedWith(byName)
        "Tên Z → A" -> sortedWith(byName.reversed())
        // món chưa nhập giá trị hoặc ngày luôn nằm cuối
        "Giá trị cao → thấp" -> sortedByDescending { it.value ?: -1L }
        "Giá trị thấp → cao" -> sortedBy { it.value ?: Long.MAX_VALUE }
        "Sắp hết hạn" -> sortedBy { it.expires.ifBlank { "9999" } }
        "Mới mua" -> sortedByDescending { it.bought }
        else -> newest
    }
}

val CATEGORIES = listOf("Quần áo", "Giày dép", "Chăn màn", "Điện máy", "Phương tiện", "Gia dụng",
    "Đồ làm vườn", "Cây cối", "Ao cá", "Nhà cửa", "Tường rào", "Giấy tờ - Sổ sách", "Tài sản số", "Khác")
val CONDITIONS = listOf("Tốt", "Cũ", "Cần sửa", "Hỏng - cần vứt")

/** Bỏ dấu tiếng Việt để gõ "tu lanh" vẫn ra "Tủ lạnh". */
fun String.plain() = Normalizer.normalize(lowercase(), Normalizer.Form.NFD)
    .replace(Regex("\\p{Mn}+"), "").replace('đ', 'd')

object Store {
    private val json = Json { ignoreUnknownKeys = true }
    private lateinit var dir: File
    private lateinit var app: Context
    var db by mutableStateOf(Db()); private set
    var loadError by mutableStateOf(false); private set
    val mediaDir get() = File(dir, "media").apply { mkdirs() }

    fun init(c: Context) {
        dir = c.filesDir
        app = c.applicationContext
        val f = File(dir, "data.json")
        if (f.exists()) runCatching { db = json.decodeFromString<Db>(f.readText()) }.onFailure { loadError = true }
        if (!loadError) runCatching { db.upgraded().let { if (it != db) save(it) } }
    }

    fun save(new: Db) {
        check(!loadError) { "Dữ liệu cũ bị lỗi, không ghi đè" }
        val tmp = File(dir, "data.tmp")
        tmp.writeText(json.encodeToString(new))
        check(tmp.renameTo(File(dir, "data.json"))) { "Không lưu được" }
        db = new
        runCatching { Reminders.sync(app) }
    }

    /** Xóa ảnh/video không còn món đồ nào dùng. */
    fun cleanMedia() {
        val used = db.items.flatMap { it.media }.toSet()
        mediaDir.listFiles()?.filter { it.name !in used }?.forEach { it.delete() }
    }

    /** Xóa vĩnh viễn; đồ của thành viên bị xóa hẳn sẽ thành đồ chung. */
    fun destroy(itemIds: Set<String> = emptySet(), memberIds: Set<String> = emptySet(), planIds: Set<String> = emptySet()) {
        if (loadError || (itemIds.isEmpty() && memberIds.isEmpty() && planIds.isEmpty())) return
        val gone = db.items.filter { it.id in itemIds }
        save(db.copy(
            services = db.services.filter { it.itemId !in itemIds },
            plans = db.plans.filter { it.id !in planIds },
            members = db.members.filter { it.id !in memberIds },
            items = db.items.filter { it.id !in itemIds }.map { if (it.ownerId in memberIds) it.copy(ownerId = null) else it }))
        // Chỉ xóa file của món bị hủy, không đụng ảnh đang chọn dở
        val used = db.items.flatMap { it.media }.toSet()
        gone.flatMap { it.media }.filter { it !in used }.forEach { File(mediaDir, it).delete() }
    }

    fun purge() = destroy(
        db.items.filter { tooOld(it.deletedAt) }.map { it.id }.toSet(),
        db.members.filter { tooOld(it.deletedAt) }.map { it.id }.toSet(),
        db.plans.filter { tooOld(it.deletedAt) }.map { it.id }.toSet())

    fun fileName(c: Context, uri: Uri): String = runCatching {
        c.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { if (it.moveToFirst()) it.getString(0) else null }
    }.getOrNull() ?: uri.lastPathSegment ?: "tep"

    fun addMedia(c: Context, uri: Uri): String {
        // Ưu tiên đuôi của tên gốc để không mất định dạng lạ
        val ext = fileName(c, uri).substringAfterLast('.', "").lowercase()
            .filter { it in 'a'..'z' || it in '0'..'9' }.take(10)
            .ifEmpty { MimeTypeMap.getSingleton().getExtensionFromMimeType(c.contentResolver.getType(uri)) ?: "bin" }
        val name = "${newId()}.$ext"
        c.contentResolver.openInputStream(uri)!!.use { i -> File(mediaDir, name).outputStream().use { i.copyTo(it) } }
        return name
    }

    fun export(c: Context, uri: Uri) = ZipOutputStream(c.contentResolver.openOutputStream(uri, "wt")!!).use { z ->
        z.setLevel(java.util.zip.Deflater.BEST_SPEED)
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
        save(new.upgraded()); cleanMedia(); tmp.deleteRecursively()
    }
}
