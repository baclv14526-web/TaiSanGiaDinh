package vn.family.assets

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp

@Composable fun Details(i: Item, change: (Item) -> Unit) {
    // Tự mở sẵn nếu món đồ đã có thông tin
    var open by remember {
        mutableStateOf(listOf(i.weight, i.height, i.length, i.width, i.color, i.material, i.brand, i.serial).any { it.isNotBlank() })
    }
    TextButton({ open = !open }) { Text((if (open) "▼" else "▶") + " Kích thước, số lượng, đặc điểm") }
    if (!open) return
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        NumberField("Số lượng", i.quantity, Modifier.weight(1f), decimal = false) { change(i.copy(quantity = it)) }
        NumberField("Cân nặng (kg)", i.weight, Modifier.weight(1f)) { change(i.copy(weight = it)) }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        NumberField("Dài (cm)", i.length, Modifier.weight(1f)) { change(i.copy(length = it)) }
        NumberField("Rộng (cm)", i.width, Modifier.weight(1f)) { change(i.copy(width = it)) }
        NumberField("Cao (cm)", i.height, Modifier.weight(1f)) { change(i.copy(height = it)) }
    }
    Field("Màu sắc", i.color) { change(i.copy(color = it)) }
    Field("Chất liệu", i.material) { change(i.copy(material = it)) }
    Field("Hãng / mẫu mã", i.brand) { change(i.copy(brand = it)) }
    Field("Số serial / biển số", i.serial) { change(i.copy(serial = it)) }
}

@Composable private fun NumberField(label: String, value: String, modifier: Modifier, decimal: Boolean = true, change: (String) -> Unit) =
    OutlinedTextField(value, { text ->
        val clean = text.replace('.', ',').filter { it in '0'..'9' || (decimal && it == ',') }
        if (clean.count { it == ',' } <= 1) change(clean.take(10))
    }, modifier, label = { Text(label) }, singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = if (decimal) KeyboardType.Decimal else KeyboardType.Number))
