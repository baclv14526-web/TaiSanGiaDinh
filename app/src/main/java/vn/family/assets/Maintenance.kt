package vn.family.assets

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import java.time.LocalDate

val REPEATS = listOf(0, 1, 3, 6, 12, 24)
fun repeatLabel(months: Int) = if (months == 0) "Không lặp lại" else "Mỗi $months tháng"
private val PRESETS = listOf("Thay lõi lọc nước" to 6, "Thay dầu xe" to 3, "Vệ sinh điều hòa" to 6)

@Composable private fun CostField(value: String, change: (String) -> Unit) =
    OutlinedTextField(value, { text -> change(text.filter { it in '0'..'9' }.take(15)) }, Modifier.fillMaxWidth(),
        label = { Text("Chi phí (đồng)") }, singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        supportingText = { value.toLongOrNull()?.let { Text(money(it)) } })

/** Hỏi chi phí, ghi vào lịch sử rồi dời lịch sang kỳ kế tiếp. */
@Composable fun DoneDialog(p: Plan, close: () -> Unit) {
    var cost by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = close,
        title = { Text("Đã làm: ${p.title}?") },
        text = { CostField(cost) { cost = it } },
        confirmButton = { TextButton({
            val today = LocalDate.now()
            val db = Store.db
            val record = p.itemId?.let { Service(itemId = it, date = today.toString(), title = p.title, cost = cost.toLongOrNull()) }
            val next = p.copy(date = today.plusMonths(p.repeatMonths.toLong()).toString(), done = false)
            Store.save(db.copy(services = db.services + listOfNotNull(record), plans = db.plans.map { if (it.id == p.id) next else it }))
            close()
        }) { Text("Có (Y)") } },
        dismissButton = { TextButton(close) { Text("Không (N)") } })
}

@Composable fun Maintenance(itemId: String) {
    Text("🔧 Bảo dưỡng, sửa chữa", style = MaterialTheme.typography.titleMedium)
    if (Store.db.items.none { it.id == itemId }) {
        Text("Lưu món đồ trước, rồi mở lại để ghi lịch sử và đặt nhắc.")
        return
    }
    var title by remember { mutableStateOf("") }
    var date by remember { mutableStateOf(LocalDate.now().toString()) }
    var cost by remember { mutableStateOf("") }
    var months by remember { mutableIntStateOf(0) }
    var done by remember { mutableStateOf<Plan?>(null) }
    var ask by remember { mutableStateOf<Pair<String, () -> Unit>?>(null) }
    done?.let { DoneDialog(it) { done = null } }
    ask?.let { (text, action) -> Confirm(text, { ask = null }, action) }

    Store.db.plans.filter { it.itemId == itemId && it.repeatMonths > 0 && it.deletedAt == null }.forEach { p ->
        ListItem(
            headlineContent = { Text("🔔 ${p.title}") },
            supportingContent = { Text("${repeatLabel(p.repeatMonths)} • Lần tới ${p.date}") },
            trailingContent = { Row {
                TextButton({ done = p }) { Text("Đã làm") }
                TextButton({ ask = "Chuyển lịch \"${p.title}\" vào thùng rác?" to {
                    Store.save(Store.db.copy(plans = Store.db.plans.map { if (it.id == p.id) it.copy(deletedAt = System.currentTimeMillis()) else it }))
                } }) { Text("Xóa") }
            } })
    }
    val history = Store.db.services.filter { it.itemId == itemId }.sortedByDescending { it.date }
    Text("Lịch sử (${history.size}) • Tổng chi phí ${money(history.sumOf { it.cost ?: 0L })}")
    history.forEach { s ->
        ListItem(
            headlineContent = { Text(s.title) },
            supportingContent = { Text(s.date + (s.cost?.let { " • ${money(it)}" } ?: "")) },
            trailingContent = { TextButton({
                ask = "Xóa mục \"${s.title}\" khỏi lịch sử?" to { Store.save(Store.db.copy(services = Store.db.services.filter { it.id != s.id })) }
            }) { Text("Xóa") } })
    }

    Row { PRESETS.take(2).forEach { (name, m) -> TextButton({ title = name; months = m }) { Text(name) } } }
    PRESETS.drop(2).forEach { (name, m) -> TextButton({ title = name; months = m }) { Text(name) } }
    Field("Nội dung (đã làm)", title) { title = it }
    DateField("Ngày làm", date) { date = it }
    CostField(cost) { cost = it }
    Picker(repeatLabel(months), REPEATS.map(::repeatLabel)) { label -> months = REPEATS.first { repeatLabel(it) == label } }
    OutlinedButton({
        val db = Store.db
        val name = title.trim()
        val record = Service(itemId = itemId, date = date, title = name, cost = cost.toLongOrNull())
        val plan = if (months > 0) Plan(title = name, type = "Bảo dưỡng", itemId = itemId, repeatMonths = months,
            date = LocalDate.parse(date).plusMonths(months.toLong()).toString()) else null
        Store.save(db.copy(services = db.services + record, plans = db.plans + listOfNotNull(plan)))
        title = ""; cost = ""; months = 0
    }, Modifier.fillMaxWidth(), enabled = title.isNotBlank() && date.isNotBlank()) { Text("+ Ghi lịch sử") }
}
