package vn.family.assets

import android.Manifest
import android.content.Context
import android.content.Intent
import android.location.Location
import android.location.LocationManager
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import java.util.Locale

private fun coords(lat: Double, lon: Double) = String.format(Locale.US, "%.6f, %.6f", lat, lon)

private fun currentLocation(c: Context, done: (Location?) -> Unit) {
    runCatching {
        val lm = c.getSystemService(LocationManager::class.java)
        val provider = listOf("fused", LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)
            .first { it in lm.allProviders && lm.isProviderEnabled(it) }
        LocationManagerCompat.getCurrentLocation(lm, provider, null as android.os.CancellationSignal?,
            ContextCompat.getMainExecutor(c)) { location: Location? -> done(location) }
    }.onFailure { done(null) }
}

@Composable fun GpsField(lat: Double?, lon: Double?, change: (Double?, Double?) -> Unit) {
    val c = LocalContext.current
    val currentLat by rememberUpdatedState(lat)
    var loading by remember { mutableStateOf(false) }
    var typing by remember { mutableStateOf(false) }
    var pending by remember { mutableStateOf<Pair<Double?, Double?>?>(null) }
    fun toast(text: String) = Toast.makeText(c, text, Toast.LENGTH_LONG).show()
    // Đã có tọa độ thì phải xác nhận trước khi thay đổi
    fun propose(a: Double?, b: Double?) { if (currentLat == null) change(a, b) else pending = a to b }
    fun locate() {
        loading = true
        currentLocation(c) { l ->
            loading = false
            if (l != null) propose(l.latitude, l.longitude)
            else toast("Không lấy được vị trí. Hãy bật định vị, ra chỗ thoáng hoặc nhập tay.")
        }
    }
    val permission = rememberLauncherForActivityResult(RequestMultiplePermissions()) { granted ->
        if (granted.values.any { it }) locate() else toast("Bạn chưa cho phép truy cập vị trí")
    }

    Text("GPS (lat, lon): " + if (lat != null && lon != null) coords(lat, lon) else "chưa có")
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        if (loading) CircularProgressIndicator()
        else OutlinedButton({ permission.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)) }) { Text("📍 Lấy vị trí") }
        OutlinedButton({ typing = true }) { Text("Nhập tay") }
        if (lat != null && lon != null) {
            TextButton({
                runCatching { c.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("geo:$lat,$lon?q=$lat,$lon"))) }
                    .onFailure { toast("Máy chưa có ứng dụng bản đồ") }
            }) { Text("Bản đồ") }
            TextButton({ propose(null, null) }) { Text("Xóa") }
        }
    }

    if (typing) {
        var a by remember { mutableStateOf(lat?.toString() ?: "") }
        var b by remember { mutableStateOf(lon?.toString() ?: "") }
        val x = a.trim().replace(',', '.').toDoubleOrNull()?.takeIf { it in -90.0..90.0 }
        val y = b.trim().replace(',', '.').toDoubleOrNull()?.takeIf { it in -180.0..180.0 }
        AlertDialog(
            onDismissRequest = { typing = false },
            text = { Column {
                Field("Vĩ độ lat (-90 đến 90)", a) { a = it }
                Field("Kinh độ lon (-180 đến 180)", b) { b = it }
            } },
            confirmButton = { TextButton({ typing = false; if (x != lat || y != lon) propose(x, y) }, enabled = x != null && y != null) { Text("OK") } },
            dismissButton = { TextButton({ typing = false }) { Text("Hủy") } })
    }
    pending?.let { (a, b) ->
        val text = if (a != null && b != null) "Thay tọa độ hiện có bằng ${coords(a, b)}?" else "Xóa tọa độ hiện có?"
        Confirm(text, { pending = null }) { change(a, b) }
    }
}
