package vn.family.assets

import android.content.Intent
import android.os.Bundle
import android.webkit.MimeTypeMap
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.*
import androidx.activity.result.contract.ActivityResultContracts.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import coil.compose.AsyncImage
import kotlinx.coroutines.*
import java.io.File
import java.time.LocalDate

class MainActivity : ComponentActivity() {
    override fun onCreate(s: Bundle?) {
        super.onCreate(s)
        Store.init(applicationContext)
        setContent { MaterialTheme { Surface(Modifier.fillMaxSize()) { Box(Modifier.safeDrawingPadding().padding(12.dp)) { App() } } } }
    }
}

@Composable fun App() {
    var editing by remember { mutableStateOf<Item?>(null) }
    var members by remember { mutableStateOf(false) }
    BackHandler(editing != null || members) { editing = null; members = false }
    val draft = editing
    when {
        draft != null -> Editor(draft) { editing = null }
        members -> Members { members = false }
        else -> Home({ editing = it }, { members = true })
    }
}

@Composable fun Home(edit: (Item) -> Unit, openMembers: () -> Unit) {
    val c = LocalContext.current
    val scope = rememberCoroutineScope()
    var query by remember { mutableStateOf("") }
    var cat by remember { mutableStateOf("Mọi loại") }
    var owner by remember { mutableStateOf("Mọi người") }
    var discardOnly by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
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
    val names = db.members.associate { it.id to it.name }
    val q = query.trim().plain()
    val list = db.items.filter { i ->
        (cat == "Mọi loại" || i.category == cat) &&
        (owner == "Mọi người" || (names[i.ownerId] ?: "Đồ chung") == owner) &&
        (!discardOnly || i.discard) &&
        listOf(i.name, i.location, i.features, i.species, i.note).joinToString(" ").plain().contains(q)
    }
    Column {
        if (Store.loadError) Text("Không đọc được dữ liệu. Hãy nhập lại từ file .zip.", color = MaterialTheme.colorScheme.error)
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        Row {
            TextButton(openMembers, enabled = !busy) { Text("Thành viên") }
            TextButton({ exporter.launch("tai-san-${LocalDate.now()}.zip") }, enabled = !busy) { Text("Xuất zip") }
            TextButton({ importer.launch(arrayOf("application/zip", "application/x-zip-compressed", "application/octet-stream")) }, enabled = !busy) { Text("Nhập zip") }
        }
        Field("Tìm tên, vị trí, ghi chú...", query) { query = it }
        Row(Modifier.horizontalScroll(rememberScrollState())) {
            Picker(cat, listOf("Mọi loại") + CATEGORIES) { cat = it }
            Picker(owner, listOf("Mọi người", "Đồ chung") + names.values) { owner = it }
            FilterChip(discardOnly, { discardOnly = !discardOnly }, { Text("Cần vứt") })
        }
        LazyColumn(Modifier.weight(1f)) {
            items(list, key = { it.id }) { i ->
                ListItem(
                    headlineContent = { Text(i.name) },
                    supportingContent = { Text("${i.category} • ${names[i.ownerId] ?: "Đồ chung"} • ${i.location}\n${i.condition}${if (i.expired) " • HẾT HẠN" else ""}") },
                    modifier = Modifier.clickable(enabled = !busy) { edit(i) })
                HorizontalDivider()
            }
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
    val picker = rememberLauncherForActivityResult(OpenMultipleDocuments()) { uris ->
        scope.launch {
            copying = true
            val added = withContext(Dispatchers.IO) { uris.mapNotNull { runCatching { Store.addMedia(c, it) }.getOrNull() } }
            i = i.copy(media = i.media + added)
            copying = false
        }
    }
    val garden = i.category == "Cây cối" || i.category == "Ao cá"
    val owners = listOf<Member?>(null) + Store.db.members
    fun dateOk(s: String) = s.isBlank() || runCatching { LocalDate.parse(s) }.isSuccess
    if (ask) Confirm("Xóa \"${start.name}\"?", { ask = false }) {
        Store.save(Store.db.copy(items = Store.db.items.filter { it.id != i.id })); Store.cleanMedia(); close()
    }
    Column(Modifier.verticalScroll(rememberScrollState()).imePadding()) {
        Field("Tên", i.name) { i = i.copy(name = it) }
        Picker(i.category, CATEGORIES) { i = i.copy(category = it) }
        IndexPicker(Store.db.members.find { it.id == i.ownerId }?.name ?: "Đồ chung", owners.map { it?.name ?: "Đồ chung" }, { n -> i = i.copy(ownerId = owners[n].let { it?.id }) })
        Picker(i.condition, CONDITIONS) { i = i.copy(condition = it) }
        Field("Vị trí", i.location) { i = i.copy(location = it) }
        Field("Ngày mua / trồng / thả (2026-12-24)", i.bought) { i = i.copy(bought = it) }
        Field("Ngày hết hạn (2027-12-24)", i.expires) { i = i.copy(expires = it) }
        Field("Tính năng", i.features) { i = i.copy(features = it) }
        if (garden) {
            Field("Loại cây / cá", i.species) { i = i.copy(species = it) }
            Field("Mùa vụ thu hoạch", i.harvest) { i = i.copy(harvest = it) }
        }
        Field("Ghi chú", i.note) { i = i.copy(note = it) }
        OutlinedButton({ picker.launch(arrayOf("image/*", "video/*", "application/pdf")) }, enabled = !copying) { Text(if (copying) "Đang chép..." else "Thêm ảnh / video / PDF") }
        i.media.forEach { name ->
            val f = File(Store.mediaDir, name)
            val type = MimeTypeMap.getSingleton().getMimeTypeFromExtension(f.extension) ?: "*/*"
            if (type.startsWith("image/")) AsyncImage(f, name, Modifier.fillMaxWidth().height(180.dp))
            Row {
                TextButton({
                    val u = FileProvider.getUriForFile(c, "${c.packageName}.files", f)
                    runCatching { c.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(u, type).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)) }
                }) { Text("Mở ${type.substringBefore('/')}") }
                TextButton({ i = i.copy(media = i.media - name) }) { Text("Gỡ") }
            }
        }
        Button({
            Store.save(Store.db.copy(items = Store.db.items.filter { it.id != i.id } + i)); Store.cleanMedia(); close()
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
    removing?.let { m -> Confirm("Xóa ${m.name}? Đồ của người này chuyển thành đồ chung.", { removing = null }) {
        val db = Store.db
        Store.save(Db(db.members - m, db.items.map { if (it.ownerId == m.id) it.copy(ownerId = null) else it }))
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
        LazyColumn {
            items(Store.db.members, key = { it.id }) { m ->
                Row {
                    Text(m.name, Modifier.weight(1f).padding(12.dp))
                    TextButton({ current = m; name = m.name }) { Text("Sửa") }
                    TextButton({ removing = m }) { Text("Xóa") }
                }
            }
        }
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
    confirmButton = { TextButton({ ok(); dismiss() }) { Text("Đồng ý") } },
    dismissButton = { TextButton(dismiss) { Text("Hủy") } })
