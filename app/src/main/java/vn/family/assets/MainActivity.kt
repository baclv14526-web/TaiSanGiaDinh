package vn.family.assets

import android.app.DatePickerDialog
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.*
import androidx.activity.result.contract.ActivityResultContracts.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import coil.compose.AsyncImage
import kotlinx.coroutines.*
import java.io.File
import java.time.LocalDate
import java.time.format.DateTimeFormatter

class MainActivity : ComponentActivity() {
    override fun onStart() {
        super.onStart()
        runCatching { Store.purge() }
    }

    override fun onCreate(s: Bundle?) {
        super.onCreate(s)
        Store.init(applicationContext)
        if (s == null) showStorage = phoneLow(this) // chỉ tự báo khi mới mở app và sắp đầy
        runCatching { Reminders.sync(applicationContext) }
        setContent { MaterialTheme { Surface(Modifier.fillMaxSize()) { Box(Modifier.safeDrawingPadding().padding(12.dp)) { App() }; StorageDialog() } } }
    }
}

@Composable fun App() {
    var editing by remember { mutableStateOf<Item?>(null) }
    var members by remember { mutableStateOf(false) }
    var trash by remember { mutableStateOf(false) }
    var plans by remember { mutableStateOf(false) }
    BackHandler(editing != null || members || trash || plans) { editing = null; members = false; trash = false; plans = false }
    val draft = editing
    when {
        draft != null -> Editor(draft) { editing = null }
        members -> Members { members = false }
        trash -> Trash { trash = false }
        plans -> Plans { plans = false }
        else -> Home({ editing = it }, { members = true }, { trash = true }, { plans = true })
    }
}

@Composable fun Home(edit: (Item) -> Unit, openMembers: () -> Unit, openTrash: () -> Unit, openPlans: () -> Unit) {
    val c = LocalContext.current
    val scope = rememberCoroutineScope()
    var query by remember { mutableStateOf("") }
    var cat by remember { mutableStateOf("Mọi loại") }
    var owner by remember { mutableStateOf("Mọi người") }
    var discardOnly by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var lentOnly by remember { mutableStateOf(false) }
    var pending by remember { mutableStateOf<android.net.Uri?>(null) }
    fun io(done: String, block: () -> Unit) = scope.launch {
        busy = true
        val r = withContext(Dispatchers.IO) { runCatching(block) }
        busy = false
        Toast.makeText(c, if (r.isSuccess) done else "Lỗi: ${r.exceptionOrNull()?.message}", Toast.LENGTH_LONG).show()
    }
    val exporter = rememberLauncherForActivityResult(CreateDocument("application/zip")) { u -> if (u != null) io("Đã xuất file") { Store.export(c, u) } }
    val importer = rememberLauncherForActivityResult(OpenDocument()) { pending = it }
    pending?.let { u -> Confirm("Nhập file sẽ THAY toàn bộ dữ liệu hiện tại?", { pending = null }) { io("Đã nhập dữ liệu") { Store.import(c, u) } } }

    val db = Store.db
    val names = db.members.filter { it.deletedAt == null }.associate { it.id to it.name }
    val q = query.trim().plain()
    val list = db.items.filter { i ->
        i.deletedAt == null &&
        (cat == "Mọi loại" || i.category == cat) &&
        (owner == "Mọi người" || (names[i.ownerId] ?: "Đồ chung") == owner) &&
        (!discardOnly || i.discard) &&
        (!lentOnly || i.loans.isNotEmpty()) &&
        listOf(i.loans.joinToString(" ") { it.name }, i.fileNames.values.joinToString(" "), i.id, i.color, i.material, i.brand, i.serial, i.name, i.location, i.features, i.species, i.note).joinToString(" ").plain().contains(q)
    }.sortedFor(itemSort)
    // Đổi bộ lọc hoặc cách sắp xếp thì quay về trang đầu
    var limit by remember(query, cat, owner, discardOnly, lentOnly, itemSort) { mutableIntStateOf(PAGE_SIZE) }
    Column {
        if (Store.loadError) Text("Không đọc được dữ liệu. Hãy nhập lại từ file .zip.", color = MaterialTheme.colorScheme.error)
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        Row(Modifier.horizontalScroll(rememberScrollState())) {
            ScanButton(!busy, edit)
            TextButton({ showStorage = true }) { Text("Bộ nhớ") }
            TextButton(openPlans, enabled = !busy) { Text("Kế hoạch") }
            TextButton(openTrash, enabled = !busy) { Text("Thùng rác") }
            TextButton(openMembers, enabled = !busy) { Text("Thành viên") }
            TextButton({ exporter.launch("tai-san-${LocalDate.now()}.zip") }, enabled = !busy) { Text("Xuất zip") }
            TextButton({ importer.launch(arrayOf("application/zip", "application/x-zip-compressed", "application/octet-stream")) }, enabled = !busy) { Text("Nhập zip") }
        }
        Field("Tìm tên, vị trí, ghi chú...", query) { query = it }
        Row(Modifier.horizontalScroll(rememberScrollState())) {
            Picker("⇅ $itemSort", SORTS) { itemSort = it }
            Picker(cat, listOf("Mọi loại") + CATEGORIES) { cat = it }
            Picker(owner, listOf("Mọi người", "Đồ chung") + names.values) { owner = it }
            FilterChip(discardOnly, { discardOnly = !discardOnly }, { Text("Cần vứt") })
            FilterChip(lentOnly, { lentOnly = !lentOnly }, { Text("Đang mượn") }, Modifier.padding(start = 6.dp))
        }
        LazyColumn(Modifier.weight(1f)) {
            itemsIndexed(list.take(limit), key = { _, it -> it.id }) { n, i ->
                ListItem(
                    headlineContent = { Text("${n + 1}. ${i.name}") },
                    supportingContent = { Text("${i.category} • ${names[i.ownerId] ?: "Đồ chung"} • ${i.location}\n${i.condition}${if (i.quantity.isNotBlank() && i.quantity != "1") " • SL: ${i.quantity}" else ""}${i.value?.let { " • ${money(it)}" } ?: ""}${if (i.expired) " • HẾT HẠN" else ""}${if (i.loans.isNotEmpty()) "\nĐang mượn: ${i.loans.joinToString { it.name }}${if (i.loans.any { it.overdue }) " • QUÁ HẠN" else ""}" else ""}") },
                    modifier = Modifier.clickable(enabled = !busy) { edit(i) })
                HorizontalDivider()
            }
            if (list.size > limit) item(key = "more") { LoadMore(list.size - limit) { limit += PAGE_SIZE } }
        }
        Button({ edit(Item()) }, Modifier.fillMaxWidth(), enabled = !busy && !Store.loadError) { Text("+ Thêm đồ / cây / giấy tờ") }
    }
}

@Composable fun Editor(start: Item, close: () -> Unit) {
    val c = LocalContext.current
    val scope = rememberCoroutineScope()
    var i by remember { mutableStateOf(start) }
    var ask by remember { mutableStateOf(false) }
    var copying by remember { mutableStateOf(false) }
    var duplicates by remember { mutableStateOf(emptyList<String>()) }
    if (duplicates.isNotEmpty()) AlertDialog(
        onDismissRequest = { duplicates = emptyList() },
        title = { Text("Trùng ${duplicates.size} tệp, không thêm nữa") },
        text = { Text(duplicates.take(10).joinToString("\n") + if (duplicates.size > 10) "\n…" else "") },
        confirmButton = { TextButton({ duplicates = emptyList() }) { Text("Đã hiểu") } })
    val picker = rememberLauncherForActivityResult(OpenMultipleDocuments()) { uris ->
        scope.launch {
            copying = true
            var images = i.media.count { mimeOf(it).startsWith("image/") }
            var videos = i.media.count { mimeOf(it).startsWith("video/") }
            var skipped = 0
            val allowed = uris.filter { u ->
                val type = c.contentResolver.getType(u).orEmpty()
                val ok = when {
                    type.startsWith("image/") -> images++ < MAX_IMAGES
                    type.startsWith("video/") -> videos++ < MAX_VIDEOS
                    else -> true
                }
                if (!ok) skipped++
                ok
            }
            val draft = i
            val added = mutableListOf<Pair<String, String>>() // tên trong app to tên gốc
            val same = mutableListOf<String>()
            var failed = 0
            withContext(Dispatchers.IO) {
                // Tệp đã có: cùng tên gốc và cùng kích thước, xét mọi món (kể cả trong thùng rác)
                val known = (Store.db.items.filter { it.id != draft.id } + draft).flatMap { item ->
                    item.media.mapNotNull { m -> item.fileNames[m]?.let { it to File(Store.mediaDir, m).length() } }
                }.toMutableSet()
                allowed.forEach { uri ->
                    runCatching {
                        val stored = Store.addMedia(c, uri)
                        val original = Store.fileName(c, uri)
                        val file = File(Store.mediaDir, stored)
                        if (known.add(original to file.length())) added.add(stored to original)
                        else { file.delete(); same.add(original) }
                    }.onFailure { failed++ }
                }
            }
            i = i.copy(media = i.media + added.map { it.first }, fileNames = i.fileNames + added)
            duplicates = same
            if (failed > 0) Toast.makeText(c, "Không chép được $failed tệp", Toast.LENGTH_LONG).show()
            if (skipped > 0) Toast.makeText(c, "Bỏ qua $skipped tệp: tối đa $MAX_IMAGES ảnh, $MAX_VIDEOS video", Toast.LENGTH_LONG).show()
            copying = false
        }
    }
    val garden = i.category == "Cây cối" || i.category == "Ao cá"
    val owners = listOf<Member?>(null) + Store.db.members.filter { it.deletedAt == null }
    fun dateOk(s: String) = s.isBlank() || runCatching { LocalDate.parse(s) }.isSuccess
    if (ask) Confirm("Chuyển \"${start.name}\" vào thùng rác? (giữ $TRASH_DAYS ngày)", { ask = false }) {
        Store.save(Store.db.copy(items = Store.db.items.map { if (it.id == i.id) it.copy(deletedAt = System.currentTimeMillis()) else it })); close()
    }
    Column(Modifier.verticalScroll(rememberScrollState()).imePadding()) {
        val clipboard = LocalClipboardManager.current
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Mã: ${i.id}", Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
            TextButton({
                clipboard.setText(AnnotatedString(i.id))
                Toast.makeText(c, "Đã sao chép mã", Toast.LENGTH_SHORT).show()
            }) { Text("Sao chép") }
        }
        LabelButton(i)
        Field("Tên", i.name) { i = i.copy(name = it) }
        Picker(i.category, CATEGORIES) { i = i.copy(category = it) }
        IndexPicker(owners.find { it?.id == i.ownerId }?.name ?: "Đồ chung", owners.map { it?.name ?: "Đồ chung" }, { n -> i = i.copy(ownerId = owners[n].let { it?.id }) })
        Picker(i.condition, CONDITIONS) { i = i.copy(condition = it) }
        Field("Vị trí", i.location) { i = i.copy(location = it) }
        GpsField(i.lat, i.lon) { a, b -> i = i.copy(lat = a, lon = b) }
        DateField("Ngày mua / trồng / thả", i.bought) { i = i.copy(bought = it) }
        DateField("Ngày hết hạn", i.expires) { i = i.copy(expires = it) }
        ExpiryBanner(i.expires)
        OutlinedTextField(i.value?.toString() ?: "", { text -> i = i.copy(value = text.filter { it in '0'..'9' }.take(15).toLongOrNull()) },
            Modifier.fillMaxWidth(), label = { Text("Giá trị (đồng)") }, singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            supportingText = { i.value?.let { Text(money(it)) } })
        Field("Tính năng", i.features) { i = i.copy(features = it) }
        Details(i) { i = it }
        if (garden) {
            Field("Loại cây / cá", i.species) { i = i.copy(species = it) }
            Field("Mùa vụ thu hoạch", i.harvest) { i = i.copy(harvest = it) }
        }
        Field("Ghi chú", i.note) { i = i.copy(note = it) }
        LoanList(i.loans) { i = i.copy(loans = it) }
        Maintenance(i.id)
        CaptureButtons(i.media) { i = i.copy(media = i.media + it) }
        if (copying) LinearProgressIndicator(Modifier.fillMaxWidth())
        Button({ picker.launch(arrayOf("*/*")) }, enabled = !copying) { Text(if (copying) "Đang chép..." else "📎 Upload file (mọi loại)") }
        OutlinedButton({ picker.launch(arrayOf("image/*", "video/*")) }, enabled = !copying) { Text("Thêm ảnh / video") }
        var exporting by rememberSaveable { mutableStateOf("") }
        val saver = rememberLauncherForActivityResult(CreateDocument("application/octet-stream")) { uri ->
            val source = File(Store.mediaDir, exporting)
            if (uri != null) scope.launch {
                val result = withContext(Dispatchers.IO) { runCatching {
                    c.contentResolver.openOutputStream(uri, "wt")!!.use { out -> source.inputStream().use { it.copyTo(out) } }
                } }
                Toast.makeText(c, if (result.isSuccess) "Đã lưu tệp" else "Không lưu được tệp", Toast.LENGTH_LONG).show()
            }
        }
        // Chỉ tính lại khi danh sách tệp đổi, tránh giật khi gõ chữ
        val shown = remember(i.media) { i.media.filter { mimeOf(it).startsWith("image/") || mimeOf(it).startsWith("video/") } }
        val imageCount = remember(shown) { shown.count { mimeOf(it).startsWith("image/") } }
        var viewing by remember { mutableStateOf<Int?>(null) }
        viewing?.let { MediaViewer(shown, it) { viewing = null } }
        Text("Ảnh $imageCount/$MAX_IMAGES • Video ${shown.size - imageCount}/$MAX_VIDEOS")
        LazyRow {
            items(i.media, key = { it }) { name ->
                val f = File(Store.mediaDir, name)
                val type = mimeOf(name)
                Column(Modifier.padding(end = 8.dp)) {
                    OutlinedCard({
                        if (name in shown) viewing = shown.indexOf(name)
                        else runCatching {
                            val u = FileProvider.getUriForFile(c, "${c.packageName}.files", f)
                            c.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(u, type).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
                        }.onFailure { Toast.makeText(c, "Máy không có app mở loại tệp này. Dùng nút Lưu ra.", Toast.LENGTH_LONG).show() }
                        Unit
                    }, Modifier.size(110.dp)) {
                        if (type.startsWith("image/")) AsyncImage(f, null, Modifier.fillMaxSize())
                        else Text((if (type.startsWith("video/")) "▶ " else "📄 ") + (i.fileNames[name] ?: name.substringAfterLast('.').uppercase()), Modifier.padding(8.dp), maxLines = 4)
                    }
                    TextButton({ exporting = name; saver.launch(i.fileNames[name] ?: name) }) { Text("Lưu ra") }
                    TextButton({ i = i.copy(media = i.media - name, fileNames = i.fileNames - name) }) { Text("Gỡ") }
                }
            }
        }
        Button({
            Store.save(Store.db.copy(items = Store.db.items.filter { it.id != i.id } + if (i == start) i else i.copy(updated = System.currentTimeMillis()))); Store.cleanMedia(); close()
        }, enabled = !copying && i.name.isNotBlank() && dateOk(i.bought) && dateOk(i.expires)) { Text("Lưu") }
        Row {
            TextButton(close) { Text("Hủy") }
            if (Store.db.items.any { it.id == i.id }) TextButton({ ask = true }) { Text("Xóa") }
        }
    }
}

@Composable fun Members(close: () -> Unit) {
    var name by remember { mutableStateOf("") }
    var current by remember { mutableStateOf<Member?>(null) }
    var removing by remember { mutableStateOf<Member?>(null) }
    removing?.let { m -> Confirm("Chuyển ${m.name} vào thùng rác? (giữ $TRASH_DAYS ngày) Đồ của người này tạm tính là đồ chung.", { removing = null }) {
        val db = Store.db
        Store.save(db.copy(members = db.members.map { if (it.id == m.id) it.copy(deletedAt = System.currentTimeMillis()) else it }))
        current = null; name = ""
    } }
    Column {
        TextButton(close) { Text("← Quay lại") }
        Field("Tên thành viên", name) { name = it }
        Button({
            val m = current?.copy(name = name.trim()) ?: Member(name = name.trim())
            val old = Store.db.members
            Store.save(Store.db.copy(members = if (current == null) old + m else old.map { if (it.id == m.id) m else it }))
            current = null; name = ""
        }, enabled = name.isNotBlank() && !Store.loadError) { Text(if (current == null) "Thêm" else "Lưu tên") }
        Picker("⇅ $memberSort", MEMBER_SORTS) { memberSort = it }
        val sorted = Store.db.members.filter { it.deletedAt == null }.sortedMembers(memberSort, Store.db.items)
        LazyColumn {
            itemsIndexed(sorted, key = { _, it -> it.id }) { n, m ->
                Row {
                    Text("${n + 1}. ${m.name}", Modifier.weight(1f).padding(12.dp))
                    TextButton({ current = m; name = m.name }) { Text("Sửa") }
                    TextButton({ removing = m }) { Text("Xóa") }
                }
            }
        }
    }
}

@Composable fun Trash(close: () -> Unit) {
    var ask by remember { mutableStateOf<Pair<String, () -> Unit>?>(null) }
    ask?.let { (text, action) -> Confirm(text, { ask = null }, action) }
    val db = Store.db
    val members = db.members.filter { it.deletedAt != null }
    val trashed = db.items.filter { it.deletedAt != null }
    val plans = db.plans.filter { it.deletedAt != null }
    Column {
        TextButton(close) { Text("← Quay lại") }
        if (members.isEmpty() && trashed.isEmpty() && plans.isEmpty()) Text("Thùng rác trống")
        LazyColumn {
            itemsIndexed(members, key = { _, it -> "m" + it.id }) { n, m ->
                TrashRow("${n + 1}. Thành viên: ${m.name}", m.deletedAt!!, {
                    Store.save(Store.db.copy(members = Store.db.members.map { if (it.id == m.id) it.copy(deletedAt = null) else it }))
                }) { ask = "Xóa VĨNH VIỄN ${m.name}?" to { Store.destroy(memberIds = setOf(m.id)) } }
            }
            itemsIndexed(plans, key = { _, it -> "p" + it.id }) { n, p ->
                TrashRow("${members.size + n + 1}. Ghi chú: ${p.title}", p.deletedAt!!, {
                    Store.save(Store.db.copy(plans = Store.db.plans.map { if (it.id == p.id) it.copy(deletedAt = null) else it }))
                }) { ask = "Xóa VĨNH VIỄN \"${p.title}\"?" to { Store.destroy(planIds = setOf(p.id)) } }
            }
            itemsIndexed(trashed, key = { _, it -> "i" + it.id }) { n, i ->
                TrashRow("${members.size + plans.size + n + 1}. ${i.name}", i.deletedAt!!, {
                    Store.save(Store.db.copy(items = Store.db.items.map { if (it.id == i.id) it.copy(deletedAt = null) else it }))
                }) { ask = "Xóa VĨNH VIỄN \"${i.name}\"?" to { Store.destroy(itemIds = setOf(i.id)) } }
            }
        }
    }
}

@Composable fun TrashRow(title: String, deletedAt: Long, restore: () -> Unit, destroy: () -> Unit) =
    ListItem(
        headlineContent = { Text(title) },
        supportingContent = { Text("Còn ${daysLeft(deletedAt)} ngày") },
        trailingContent = { Row {
            TextButton(restore) { Text("Khôi phục") }
            TextButton(destroy) { Text("Xóa") }
        } })

@Composable fun DateField(label: String, value: String, change: (String) -> Unit) {
    val c = LocalContext.current
    Row(verticalAlignment = Alignment.CenterVertically) {
        OutlinedButton({
            val d = runCatching { LocalDate.parse(value) }.getOrDefault(LocalDate.now())
            DatePickerDialog(c, { _, y, m, day -> change(LocalDate.of(y, m + 1, day).toString()) },
                d.year, d.monthValue - 1, d.dayOfMonth).show()
        }, Modifier.weight(1f)) {
            val shown = runCatching { LocalDate.parse(value).format(DateTimeFormatter.ofPattern("dd/MM/yyyy")) }.getOrDefault("Chọn ngày")
            Text("📅 $label: $shown")
        }
        if (value.isNotBlank()) TextButton({ change("") }) { Text("Bỏ") }
    }
}

const val PAGE_SIZE = 20

@Composable fun LoadMore(remaining: Int, load: () -> Unit) {
    val scope = rememberCoroutineScope()
    var loading by remember { mutableStateOf(false) }
    Box(Modifier.fillMaxWidth().padding(8.dp), contentAlignment = Alignment.Center) {
        if (loading) CircularProgressIndicator()
        else OutlinedButton({
            loading = true
            scope.launch {
                delay(400) // đủ để thấy vòng xoay
                load()
                withFrameNanos { } // chờ vẽ xong trang mới
                loading = false
            }
        }) { Text("Tải thêm (còn $remaining)") }
    }
}

@Composable fun Field(label: String, value: String, change: (String) -> Unit) =
    OutlinedTextField(value, change, Modifier.fillMaxWidth(), label = { Text(label) })

@Composable fun IndexPicker(value: String, options: List<String>, pickIndex: (Int) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box(Modifier.padding(end = 6.dp)) {
        OutlinedButton({ open = true }) { Text("$value ▾") }
        DropdownMenu(open, { open = false }) {
            options.forEachIndexed { n, o -> DropdownMenuItem({ Text(o) }, { open = false; pickIndex(n) }) }
        }
    }
}

@Composable fun Picker(value: String, options: List<String>, pick: (String) -> Unit) =
    IndexPicker(value, options, { n: Int -> pick(options[n]) })

@Composable fun Confirm(text: String, dismiss: () -> Unit, ok: () -> Unit) = AlertDialog(
    onDismissRequest = dismiss, text = { Text(text) },
    confirmButton = { TextButton({ ok(); dismiss() }) { Text("Có (Y)") } },
    dismissButton = { TextButton(dismiss) { Text("Không (N)") } })
