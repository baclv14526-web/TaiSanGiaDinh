package vn.family.assets

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import java.time.temporal.ChronoUnit

const val EXPIRY_WARNING_DAYS = 30

/** Chỉ hiện khi món đồ có ngày hết hạn. Đỏ: quá hạn, cam: sắp hết, xanh: còn lâu. */
@Composable fun ExpiryBanner(expires: String) {
    val end = runCatching { LocalDate.parse(expires) }.getOrNull() ?: return
    val days = ChronoUnit.DAYS.between(LocalDate.now(), end)
    val (text, color, background) = when {
        days < 0 -> Triple("⛔ Đã quá hạn ${-days} ngày", Color(0xFFB71C1C), Color(0xFFFFEBEE))
        days == 0L -> Triple("⚠️ Hết hạn hôm nay", Color(0xFFB71C1C), Color(0xFFFFEBEE))
        days <= EXPIRY_WARNING_DAYS -> Triple("⏳ Sắp hết hạn: còn $days ngày", Color(0xFFBF360C), Color(0xFFFFF3E0))
        else -> Triple("✅ Còn hạn sử dụng $days ngày", Color(0xFF1B5E20), Color(0xFFE8F5E9))
    }
    Surface(Modifier.fillMaxWidth().padding(vertical = 4.dp), shape = RoundedCornerShape(12.dp),
        color = background, contentColor = color, border = BorderStroke(2.dp, color)) {
        Text(text, Modifier.padding(14.dp), fontWeight = FontWeight.Bold,
            style = MaterialTheme.typography.titleMedium)
    }
}
