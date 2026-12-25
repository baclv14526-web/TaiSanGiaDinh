package vn.family.assets

import android.content.Context
import android.content.Intent
import android.graphics.*
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.CreateDocument
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.print.PrintHelper
import java.io.File

private const val WIDTH = 1181 // 10 cm ở 300 dpi

/** Vẽ thẻ: chữ đen nền trắng, chiều cao tự giãn theo nội dung. */
private fun drawLabel(i: Item): Bitmap {
    fun block(text: String, size: Float, bold: Boolean = false, lines: Int = 2): StaticLayout {
        val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = size; color = Color.BLACK
            if (bold) typeface = Typeface.DEFAULT_BOLD
        }
        return StaticLayout.Builder.obtain(text, 0, text.length, paint, WIDTH - 100)
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .setMaxLines(lines).setEllipsize(TextUtils.TruncateAt.END).build()
    }
    val size = listOf("Dài" to i.length, "Rộng" to i.width, "Cao" to i.height)
        .filter { it.second.isNotBlank() }.map { "${it.first} ${it.second} cm" }.toMutableList()
    if (i.weight.isNotBlank()) size += "Nặng ${i.weight} kg"
    val blocks = listOf(
        block(i.name, 76f, bold = true, lines = 3),
        block("Loại: ${i.category}", 46f),
        block("Số lượng: ${i.quantity.ifBlank { "—" }}", 46f),
        block("Kích thước: ${size.joinToString(", ").ifEmpty { "—" }}", 46f, lines = 3),
        block("Ghi chú: ${i.note.ifBlank { "—" }}", 46f, lines = 10),
        block("Mã: ${i.id}", 36f))
    val bitmap = Bitmap.createBitmap(WIDTH, blocks.sumOf { it.height + 20 } + 520, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    canvas.drawColor(Color.WHITE)
    val border = Paint().apply { style = Paint.Style.STROKE; strokeWidth = 6f; color = Color.BLACK }
    canvas.drawRect(10f, 10f, WIDTH - 10f, bitmap.height - 10f, border)
    canvas.translate(50f, 40f)
    blocks.forEach { it.draw(canvas); canvas.translate(0f, it.height + 20f) }
    canvas.drawBitmap(qrBitmap(i.id, 420), (WIDTH - 100 - 420) / 2f, 0f, null)
    return bitmap
}

private fun Bitmap.writeJpg(out: java.io.OutputStream) =
    out.use { check(compress(Bitmap.CompressFormat.JPEG, 95, it)) { "Không tạo được ảnh" } }

/** Đặt thẻ lên góc trang A4 để khi in thẻ rộng khoảng 10 cm, không bị phóng to cả trang. */
private fun print(c: Context, label: Bitmap, name: String) {
    val page = Bitmap.createBitmap(2480, 3508, Bitmap.Config.RGB_565)
    Canvas(page).apply { drawColor(Color.WHITE); drawBitmap(label, 100f, 100f, null) }
    PrintHelper(c).apply { scaleMode = PrintHelper.SCALE_MODE_FIT }.printBitmap(name, page)
}

@Composable fun LabelButton(i: Item) {
    val c = LocalContext.current
    var label by remember { mutableStateOf<Bitmap?>(null) }
    val fileName = "the-${i.id.takeLast(8)}.jpg"
    fun attempt(action: () -> Unit) = runCatching(action).onFailure {
        Toast.makeText(c, "Lỗi: ${it.message}", Toast.LENGTH_LONG).show()
    }
    val saver = rememberLauncherForActivityResult(CreateDocument("image/jpeg")) { uri ->
        if (uri != null) attempt {
            drawLabel(i).writeJpg(c.contentResolver.openOutputStream(uri, "wt")!!)
            Toast.makeText(c, "Đã lưu ảnh", Toast.LENGTH_SHORT).show()
        }
    }
    // Chỉ tạo thẻ cho món đã lưu, để mã trên thẻ luôn tìm lại được
    val saved = Store.db.items.any { it == i }
    OutlinedButton({ label = drawLabel(i) }, enabled = saved) {
        Text(if (saved) "🏷 Tạo thẻ nhãn" else "🏷 Lưu món đồ trước khi tạo thẻ")
    }
    label?.let { bitmap ->
        AlertDialog(
            onDismissRequest = { label = null },
            text = { Image(bitmap.asImageBitmap(), "Xem trước thẻ", Modifier.fillMaxWidth().heightIn(max = 420.dp)) },
            confirmButton = {
                Row {
                    TextButton({ saver.launch(fileName) }) { Text("Lưu JPG") }
                    TextButton({
                        attempt {
                            val file = File(c.cacheDir, "labels/$fileName").apply { parentFile!!.mkdirs() }
                            bitmap.writeJpg(file.outputStream())
                            val uri = FileProvider.getUriForFile(c, "${c.packageName}.files", file)
                            val send = Intent(Intent.ACTION_SEND).setType("image/jpeg")
                                .putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            c.startActivity(Intent.createChooser(send, "Chia sẻ thẻ"))
                        }
                    }) { Text("Chia sẻ") }
                    TextButton({ attempt { print(c, bitmap, fileName) } }) { Text("In") }
                }
            },
            dismissButton = { TextButton({ label = null }) { Text("Đóng") } })
    }
}
