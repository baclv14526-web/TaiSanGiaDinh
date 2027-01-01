package vn.family.assets

import android.Manifest
import android.app.AlarmManager
import android.app.DatePickerDialog
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.TimePickerDialog
import android.content.*
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.CalendarContract
import android.widget.Toast
import androidx.activity.compose.*
import androidx.activity.result.contract.ActivityResultContracts.RequestPermission
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.core.app.NotificationCompat
import java.time.*

val PLAN_TYPES = listOf("Mua sắm", "Thay thế", "Sửa chữa", "Bảo dưỡng")

/** Thời điểm hẹn (mili giây), null nếu ngày giờ không hợp lệ. */
fun Plan.millis() = runCatching {
    LocalDateTime.of(LocalDate.parse(date), LocalTime.parse(time)).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
}.getOrNull()

object Reminders {
    fun sync(c: Context) {
        val alarms = c.getSystemService(AlarmManager::class.java)
        Store.db.plans.forEach { p ->
            val intent = Intent(c, ReminderReceiver::class.java).setData(Uri.parse("plan:${p.id}"))
            val pi = PendingIntent.getBroadcast(c, 0, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            val at = p.millis()
            if (p.remind && !p.done && p.deletedAt == null && at != null && at > System.currentTimeMillis())
                alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
            else alarms.cancel(pi)
        }
    }
}

/** Nhận báo thức để hiện thông báo; đặt lại lịch sau khi khởi động máy hoặc cập nhật app. */
class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, intent: Intent) {
        Store.init(c.applicationContext)
        val id = intent.data?.schemeSpecificPart ?: return Reminders.sync(c)
        val p = Store.db.plans.find { it.id == id && !it.done && it.deletedAt == null && it.remind } ?: return
        if (Build.VERSION.SDK_INT >= 33 && c.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        val manager = c.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel("plans", "Nhắc kế hoạch", NotificationManager.IMPORTANCE_HIGH))
        val open = PendingIntent.getActivity(c, 0, Intent(c, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        manager.notify(id.hashCode(), NotificationCompat.Builder(c, "plans")
            .setSmallIcon(R.drawable.ic_launcher_monochrome)
            .setContentTitle("${p.type}: ${p.title}").setContentText(p.note)
            .setContentIntent(open).setAutoCancel(true).build())
    }
}

fun sendToCalendar(c: Context, p: Plan) {
    val at = p.millis() ?: return
    val intent = Intent(Intent.ACTION_INSERT, CalendarContract.Events.CONTENT_URI)
        .putExtra(CalendarContract.Events.TITLE, "${p.type}: ${p.title}")
        .putExtra(CalendarContract.Events.DESCRIPTION, p.note)
        .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, at)
        .putExtra(CalendarContract.EXTRA_EVENT_END_TIME, at + 3_600_000)
    // Ưu tiên Google Calendar, không có thì dùng ứng dụng lịch khác
    runCatching { c.startActivity(Intent(intent).setPackage("com.google.android.calendar")) }
        .recoverCatching { c.startActivity(intent) }
        .onFailure { Toast.makeText(c, "Máy chưa có ứng dụng lịch", Toast.LENGTH_LONG).show() }
}

private fun put(p: Plan) {
    val old = Store.db.plans
    Store.save(Store.db.copy(plans = if (old.any { it.id == p.id }) old.map { if (it.id == p.id) p else it } else old + p))
}

@Composable fun Plans(close: () -> Unit) {
    val c = LocalContext.current
    var editing by remember { mutableStateOf<Plan?>(null) }
    val ask = rememberLauncherForActivityResult(RequestPermission()) { }
    LaunchedEffect(Unit) { if (Build.VERSION.SDK_INT >= 33) ask.launch(Manifest.permission.POST_NOTIFICATIONS) }
    var limit by remember(planSort) { mutableIntStateOf(PAGE_SIZE) }
    var finishing by remember { mutableStateOf<Plan?>(null) }
    finishing?.let { DoneDialog(it) { finishing = null } }
    val current = editing
    if (current != null) {
        PlanEditor(current) { editing = null }
        return
    }
    Column {
        TextButton(close) { Text("← Quay lại") }
        val plans = Store.db.plans.filter { it.deletedAt == null }.sortedPlans(planSort)
        Picker("⇅ $planSort", PLAN_SORTS) { planSort = it }
        LazyColumn(Modifier.weight(1f)) {
            itemsIndexed(plans.take(limit), key = { _, it -> it.id }) { n, p ->
                val late = !p.done && (p.millis() ?: Long.MAX_VALUE) < System.currentTimeMillis()
                val item = Store.db.items.find { it.id == p.itemId && it.deletedAt == null }?.name
                ListItem(
                    headlineContent = { Text("${n + 1}. ${p.title}") },
                    supportingContent = { Text("${p.type} • ${p.date} ${p.time}${item?.let { " • $it" } ?: ""}${if (late) " • QUÁ HẠN" else ""}${if (p.remind) " • 🔔" else ""}${if (p.repeatMonths > 0) " • ${repeatLabel(p.repeatMonths)}" else ""}") },
                    leadingContent = { Checkbox(p.done, { if (it && p.repeatMonths > 0) finishing = p else put(p.copy(done = it)); Unit }) },
                    trailingContent = { TextButton({ sendToCalendar(c, p) }) { Text("Gửi lịch") } },
                    modifier = Modifier.clickable { editing = p })
                HorizontalDivider()
            }
            if (plans.size > limit) item(key = "more") { LoadMore(plans.size - limit) { limit += PAGE_SIZE } }
        }
        Button({ editing = Plan(date = LocalDate.now().plusDays(1).toString()) }, Modifier.fillMaxWidth(), enabled = !Store.loadError) { Text("+ Thêm ghi chú") }
    }
}

@Composable private fun PlanEditor(start: Plan, close: () -> Unit) {
    val c = LocalContext.current
    var p by remember { mutableStateOf(start) }
    var deleting by remember { mutableStateOf(false) }
    BackHandler { close() }
    if (deleting) Confirm("Chuyển \"${start.title}\" vào thùng rác? (giữ $TRASH_DAYS ngày)", { deleting = false }) {
        put(start.copy(deletedAt = System.currentTimeMillis())); close()
    }
    val items = Store.db.items.filter { it.deletedAt == null }
    Column(Modifier.verticalScroll(rememberScrollState()).imePadding()) {
        Field("Dự định (vd: thay lọc nước)", p.title) { p = p.copy(title = it) }
        Picker(p.type, PLAN_TYPES) { p = p.copy(type = it) }
        IndexPicker(items.find { it.id == p.itemId }?.name ?: "Không gắn món đồ", listOf("Không gắn món đồ") + items.map { it.name }) { n ->
            p = p.copy(itemId = items.getOrNull(n - 1)?.id)
        }
        Row {
            OutlinedButton({
                val d = runCatching { LocalDate.parse(p.date) }.getOrDefault(LocalDate.now())
                DatePickerDialog(c, { _, y, m, day -> p = p.copy(date = LocalDate.of(y, m + 1, day).toString()) }, d.year, d.monthValue - 1, d.dayOfMonth).show()
            }) { Text("Ngày ${p.date}") }
            OutlinedButton({
                val t = runCatching { LocalTime.parse(p.time) }.getOrDefault(LocalTime.of(8, 0))
                TimePickerDialog(c, { _, h, m -> p = p.copy(time = LocalTime.of(h, m).toString()) }, t.hour, t.minute, true).show()
            }) { Text("Giờ ${p.time}") }
        }
        Picker(repeatLabel(p.repeatMonths), REPEATS.map(::repeatLabel)) { label -> p = p.copy(repeatMonths = REPEATS.first { repeatLabel(it) == label }) }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Switch(p.remind, { p = p.copy(remind = it) }); Text("  Nhắc tôi")
        }
        if (p.remind && (p.millis() ?: 0) <= System.currentTimeMillis()) Text("Thời gian đã qua, sẽ không có thông báo")
        Field("Ghi chú", p.note) { p = p.copy(note = it) }
        Button({ put(p); close() }, enabled = p.title.isNotBlank()) { Text("Lưu") }
        OutlinedButton({ sendToCalendar(c, p) }, enabled = p.title.isNotBlank()) { Text("Gửi sang Google Calendar") }
        Row {
            TextButton(close) { Text("Hủy") }
            if (Store.db.plans.any { it.id == p.id }) TextButton({ deleting = true }) { Text("Xóa") }
        }
    }
}
