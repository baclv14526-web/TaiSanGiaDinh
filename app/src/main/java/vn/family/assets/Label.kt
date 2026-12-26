package vn.family.assets

import android.content.Context
import android.content.Intent
import android.graphics.*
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

/** Thẻ đen trắng: viền cắt nét đứt, khung bo góc, dải tiêu đề đen, chiều cao tự giãn. */
private fun drawLabel(i: Item): Bitmap {
    val left = 70f
    val full = WIDTH - 140
    val qrSize = 340
    fun block(text: String, size: Float, width: Int = full, lines: Int = 2, ink: Int = Color.BLACK,
              face: Typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)): StaticLayout {
        val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textSize = size; color = ink; typeface = face }
        return StaticLayout.Builder.obtain(text, 0, text.length, paint, width)
            .setMaxLines(lines).setEllipsize(TextUtils.TruncateAt.END).build()
    }
    val heading = Typeface.create("sans-serif-condensed", Typeface.BOLD)
    fun caption(text: String) = block(text, 30f, face = heading, lines = 1)

    val dimensions = listOf("D" to i.length, "R" to i.width, "C" to i.height)
        .filter { it.second.isNotBlank() }.joinToString(" × ") { "${it.first} ${it.second}" }
    val info = listOf(
        "LOẠI" to i.category,
        "SỐ LƯỢNG" to i.quantity.ifBlank { "—" },
        "KÍCH THƯỚC (cm)" to dimensions.ifEmpty { "—" },
        "CÂN NẶNG" to if (i.weight.isBlank()) "—" else "${i.weight} kg"
    ).map { caption(it.first) to block(it.second, 50f, width = full - qrSize - 40) }

    val name = block(i.name, 82f, ink = Color.WHITE, face = heading)
    val code = block(i.id, 40f, face = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD), lines = 1)
    val noteCaption = caption("GHI CHÚ")
    val note = block(i.note.ifBlank { "—" }, 46f, lines = 5)

    val header = name.height + 100f
    val infoHeight = maxOf(info.sumOf { it.first.height + it.second.height + 22 }, qrSize)
    val height = (header + 40 + code.height + 40 + infoHeight + 40 + noteCaption.height + note.height + 80).toInt()

    val bitmap = Bitmap.createBitmap(WIDTH, height, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    canvas.drawColor(Color.WHITE)
    val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; color = Color.BLACK }
    val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK }
    fun text(layout: StaticLayout, x: Float, y: Float) {
        canvas.save(); canvas.translate(x, y); layout.draw(canvas); canvas.restore()
    }
    fun divider(y: Float) { line.strokeWidth = 3f; canvas.drawLine(left, y, WIDTH - left, y, line) }

    // Dải tiêu đề: bo hai góc trên
    val band = Path().apply {
        addRoundRect(30f, 30f, WIDTH - 30f, header,
            floatArrayOf(48f, 48f, 48f, 48f, 0f, 0f, 0f, 0f), Path.Direction.CW)
    }
    canvas.drawPath(band, fill)
    text(name, left, 30f + (header - 30 - name.height) / 2)

    var y = header + 40
    text(code, left, y)
    y += code.height + 20
    divider(y)
    y += 20

    var row = y
    info.forEach { (label, value) ->
        text(label, left, row); row += label.height
        text(value, left, row); row += value.height + 22
    }
    canvas.drawBitmap(qrBitmap(i.id, qrSize), WIDTH - left - qrSize, y, null)

    y += infoHeight + 20
    divider(y)
    y += 20
    text(noteCaption, left, y)
    text(note, left, y + noteCaption.height + 4)

    line.strokeWidth = 9f
    canvas.drawRoundRect(30f, 30f, WIDTH - 30f, height - 30f, 48f, 48f, line)
    // Đường cắt
    line.strokeWidth = 3f
    line.pathEffect = DashPathEffect(floatArrayOf(18f, 14f), 0f)
    canvas.drawRect(4f, 4f, WIDTH - 4f, height - 4f, line)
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
