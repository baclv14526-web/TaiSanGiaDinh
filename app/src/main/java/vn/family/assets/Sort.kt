package vn.family.assets

import androidx.compose.runtime.*
import java.text.Collator
import java.util.Locale
import java.util.UUID

val PLAN_SORTS = listOf("Mới tạo", "Cũ nhất", "Hẹn gần nhất", "Hẹn xa nhất", "Chưa xong trước", "Tên A → Z", "Tên Z → A")
val MEMBER_SORTS = listOf("Mới tạo", "Cũ nhất", "Tên A → Z", "Tên Z → A", "Nhiều đồ nhất")
var planSort by mutableStateOf(PLAN_SORTS[0])
var memberSort by mutableStateOf(MEMBER_SORTS[0])

/** Thời điểm tạo từ UUID v7; mã kiểu cũ trả về 0. */
fun createdAt(id: String) = runCatching {
    UUID.fromString(id).let { if (it.version() == 7) it.mostSignificantBits ushr 16 else 0L }
}.getOrDefault(0L)

/** Đảo danh sách trước để các mục cùng thời điểm vẫn xếp mục thêm sau lên đầu. */
fun <T> List<T>.newestFirst(id: (T) -> String) = asReversed().sortedByDescending { createdAt(id(it)) }

private fun <T> byName(name: (T) -> String): Comparator<T> {
    val collator = Collator.getInstance(Locale("vi", "VN"))
    return Comparator { a, b -> collator.compare(name(a), name(b)) }
}

fun List<Plan>.sortedPlans(sort: String): List<Plan> {
    val newest = newestFirst { it.id }
    return when (sort) {
        "Cũ nhất" -> newest.asReversed()
        "Hẹn gần nhất" -> newest.sortedBy { it.date + it.time }
        "Hẹn xa nhất" -> newest.sortedByDescending { it.date + it.time }
        "Chưa xong trước" -> newest.sortedBy { it.done }
        "Tên A → Z" -> newest.sortedWith(byName { it.title })
        "Tên Z → A" -> newest.sortedWith(byName<Plan> { it.title }.reversed())
        else -> newest
    }
}

fun List<Member>.sortedMembers(sort: String, items: List<Item>): List<Member> {
    val newest = newestFirst { it.id }
    val count = items.filter { it.deletedAt == null }.groupingBy { it.ownerId }.eachCount()
    return when (sort) {
        "Cũ nhất" -> newest.asReversed()
        "Tên A → Z" -> newest.sortedWith(byName { it.name })
        "Tên Z → A" -> newest.sortedWith(byName<Member> { it.name }.reversed())
        "Nhiều đồ nhất" -> newest.sortedByDescending { count[it.id] ?: 0 }
        else -> newest
    }
}
