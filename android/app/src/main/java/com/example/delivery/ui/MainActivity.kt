package com.example.delivery.ui

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.example.delivery.BuildConfig
import com.example.delivery.data.AppDb
import com.example.delivery.data.HttpApi
import com.example.delivery.data.JobEntity
import com.example.delivery.data.Login
import com.example.delivery.data.MetaEntity
import com.example.delivery.data.OutboxEntity
import com.example.delivery.location.LocationService
import com.example.delivery.sync.SyncWorker
import com.google.android.gms.maps.model.CameraPosition
import com.google.android.gms.maps.model.LatLng
import com.google.maps.android.compose.GoogleMap
import com.google.maps.android.compose.Marker
import com.google.maps.android.compose.MarkerState
import com.google.maps.android.compose.rememberCameraPositionState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.Instant
import java.util.UUID

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        SyncWorker.periodic(this)
        setContent { MaterialTheme { App() } }
    }
}

@Composable
fun App() {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val dao = remember { AppDb.get(ctx).dao() }
    var signedIn by remember { mutableStateOf<Boolean?>(null) }
    var open by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    androidx.compose.runtime.LaunchedEffect(Unit) { signedIn = dao.meta("token") != null }
    when {
        signedIn == null -> Unit
        signedIn == false -> LoginScreen { id, pin, onError ->
            scope.launch {
                runCatching { withContext(Dispatchers.IO) { HttpApi(BuildConfig.API_URL) { null }.login(Login(id, pin)) } }
                    .onSuccess { dao.setMeta(MetaEntity("token", it.token)); dao.setMeta(MetaEntity("driver", it.name)); signedIn = true; SyncWorker.now(ctx) }
                    .onFailure { onError(it.message ?: "sign-in failed") }
            }
        }
        open != null -> JobScreen(open!!) { open = null }
        else -> JobsScreen { open = it }
    }
}

@Composable
fun LoginScreen(onLogin: (String, String, (String) -> Unit) -> Unit) {
    var id by remember { mutableStateOf("drv-amir") }
    var pin by remember { mutableStateOf("") }
    var err by remember { mutableStateOf<String?>(null) }
    Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.Center) {
        Text("Driver sign-in", style = MaterialTheme.typography.headlineSmall)
        OutlinedTextField(id, { id = it }, label = { Text("Driver ID") }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(pin, { pin = it }, label = { Text("PIN") }, modifier = Modifier.fillMaxWidth())
        err?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        Button({ onLogin(id, pin) { err = it } }, Modifier.fillMaxWidth().padding(top = 12.dp)) { Text("Start shift") }
    }
}

@Composable
fun JobsScreen(onOpen: (String) -> Unit) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val dao = remember { AppDb.get(ctx).dao() }
    val jobs by dao.jobs().collectAsState(emptyList())
    val unsent by dao.unsent().collectAsState(emptyList())
    val pings by dao.pingCount().collectAsState(0)
    val perms = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { granted ->
        if (granted[Manifest.permission.ACCESS_FINE_LOCATION] == true) ctx.startForegroundService(Intent(ctx, LocationService::class.java))
    }
    JobsContent(
        jobs = jobs,
        toSend = unsent.count { it.state == "pending" },
        pings = pings,
        rejected = unsent.filter { it.state == "failed" }.map { "${it.type} ${it.jobId}: ${it.error}" },
        onShift = { perms.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.POST_NOTIFICATIONS)) },
        onOpen = onOpen,
    )
}

/** The jobs list from plain values, so it renders the same in the app, in previews and in screenshot tests. */
@Composable
fun JobsContent(
    jobs: List<JobEntity>,
    toSend: Int,
    pings: Int,
    rejected: List<String>,
    onShift: () -> Unit,
    onOpen: (String) -> Unit,
    map: @Composable () -> Unit = { JobsMap(jobs) },
) {
    Scaffold { pad ->
        Column(Modifier.padding(pad).padding(12.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AssistChip({}, { Text("$toSend to send") })
                AssistChip({}, { Text("$pings locations queued") })
                OutlinedButton(onShift) { Text("On shift") }
            }
            map()
            rejected.forEach { Text("Not accepted: $it", color = MaterialTheme.colorScheme.error) }
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
                items(jobs, key = { it.id }) { j -> JobCard(j) { onOpen(j.id) } }
            }
        }
    }
}

@Composable
fun JobsMap(jobs: List<JobEntity>) {
    val cam = rememberCameraPositionState { position = CameraPosition.fromLatLngZoom(LatLng(53.48, -2.24), 12f) }
    GoogleMap(Modifier.fillMaxWidth().height(220.dp), cameraPositionState = cam) {
        jobs.forEach { Marker(state = MarkerState(LatLng(it.lat, it.lon)), title = it.customer, snippet = it.status) }
    }
}

@Composable
fun JobCard(j: JobEntity, onClick: () -> Unit) = Card(onClick = onClick, modifier = Modifier.fillMaxWidth()) {
    Column(Modifier.padding(12.dp)) {
        Text(j.customer, style = MaterialTheme.typography.titleMedium)
        Text(j.address, style = MaterialTheme.typography.bodySmall)
        Text(j.localStatus?.let { "${statusLabel(it)} (sending)" } ?: statusLabel(j.status), style = MaterialTheme.typography.labelMedium)
    }
}

/** What a driver reads for a job status code. */
fun statusLabel(status: String) = when (status) {
    "assigned" -> "Assigned"
    "picked_up" -> "Picked up"
    "delivered" -> "Delivered"
    "failed" -> "Not delivered"
    else -> status
}

@Composable
fun JobScreen(id: String, onBack: () -> Unit) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val dao = remember { AppDb.get(ctx).dao() }
    val scope = rememberCoroutineScope()
    var job by remember { mutableStateOf<JobEntity?>(null) }
    var photo by remember { mutableStateOf<File?>(null) }
    androidx.compose.runtime.LaunchedEffect(id) { job = dao.job(id) }
    val pending = remember { File(ctx.filesDir, "pod").apply { mkdirs() } }
    var target by remember { mutableStateOf<File?>(null) }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok -> if (ok) photo = target }
    fun record(type: String, note: String? = null) = scope.launch {
        val photoId = if (type == "delivered") UUID.randomUUID().toString() else null
        val path = photo?.let { f -> File(pending, "$photoId.jpg").also { f.renameTo(it) }.absolutePath }
        dao.enqueue(OutboxEntity(UUID.randomUUID().toString(), id, type, Instant.now().toString(), null, null, note, photoId, path, null))
        dao.setLocal(id, type)
        SyncWorker.now(ctx)
        onBack()
    }
    val j = job ?: return
    JobContent(
        job = j, hasPhoto = photo != null,
        onNavigate = { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("google.navigation:q=${j.lat},${j.lon}"))) },
        onPickedUp = { record("picked_up") },
        onPhoto = {
            target = File(pending, "capture.jpg")
            camera.launch(FileProvider.getUriForFile(ctx, "${ctx.packageName}.files", target!!))
        },
        onDelivered = { record("delivered") },
        onFailed = { record("failed", "customer not available") },
        onBack = onBack,
    )
}

/** One job and the next allowed step: picked up, then delivered (photo required) or could not deliver. */
@Composable
fun JobContent(
    job: JobEntity,
    hasPhoto: Boolean,
    onNavigate: () -> Unit,
    onPickedUp: () -> Unit,
    onPhoto: () -> Unit,
    onDelivered: () -> Unit,
    onFailed: () -> Unit,
    onBack: () -> Unit,
) {
    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(job.customer, style = MaterialTheme.typography.headlineSmall)
        Text(job.address)
        OutlinedButton(onNavigate) { Text("Navigate") }
        Spacer(Modifier.height(8.dp))
        when (job.localStatus ?: job.status) {
            "assigned" -> Button(onPickedUp, Modifier.fillMaxWidth()) { Text("Picked up") }
            "picked_up" -> {
                OutlinedButton(onPhoto, Modifier.fillMaxWidth()) { Text(if (hasPhoto) "Retake photo" else "Take proof-of-delivery photo") }
                Button(onDelivered, Modifier.fillMaxWidth(), enabled = hasPhoto) { Text("Delivered") }
                OutlinedButton(onFailed, Modifier.fillMaxWidth()) { Text("Could not deliver") }
            }
            else -> Text("Done: ${statusLabel(job.status)}")
        }
        OutlinedButton(onBack) { Text("Back") }
    }
}
