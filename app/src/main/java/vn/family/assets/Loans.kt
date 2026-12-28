package vn.family.assets

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import java.time.LocalDate
import java.time.format.DateTimeFormatter

private fun day(s: String) =
    runCatching { LocalDate.parse(s).format(DateTimeFormatter.ofPattern("dd/MM/yyyy")) }.getOrDefault("—")

val Loan.overdue get() = runCatching { LocalDate.parse(due).isBefore(LocalDate.now()) }.getOrDefault(false)

@Composable fun LoanList(loans: List<Loan>, change: (List<Loan>) -> Unit) {
    var name by remember { mutableStateOf("") }
    var borrowed by remember { mutableStateOf(LocalDate.now().toString()) }
    var due by remember { mutableStateOf("") }
    var returning by remember { mutableStateOf<Int?>(null) }
    returning?.let { n ->
        loans.getOrNull(n)?.let { loan ->
            Confirm("${loan.name} đã trả đồ? Xóa khỏi danh sách mượn.", { returning = null }) {
                change(loans.filterIndexed { index, _ -> index != n })
            }
        }
    }
    Text("Người đang mượn (${loans.size})", style = MaterialTheme.typography.titleMedium)
    loans.forEachIndexed { n, loan ->
        ListItem(
            headlineContent = { Text(loan.name) },
            supportingContent = { Text("Mượn ${day(loan.borrowed)} • Hẹn trả ${day(loan.due)}${if (loan.overdue) " • QUÁ HẠN" else ""}") },
            trailingContent = { TextButton({ returning = n }) { Text("Đã trả") } })
    }
    Field("Tên người mượn (kèm SĐT nếu cần)", name) { name = it }
    DateField("Ngày mượn", borrowed) { borrowed = it }
    DateField("Hẹn trả", due) { due = it }
    OutlinedButton({
        change(loans + Loan(name.trim(), borrowed, due))
        name = ""; due = ""
    }, Modifier.fillMaxWidth(), enabled = name.isNotBlank()) { Text("+ Thêm người mượn") }
}
