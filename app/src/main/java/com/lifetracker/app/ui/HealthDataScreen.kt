package com.lifetracker.app.ui

import android.content.Context
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.PermissionController
import com.lifetracker.app.data.AppDatabase
import com.lifetracker.app.data.HealthArchive
import com.lifetracker.app.ui.theme.LocalPaper
import com.lifetracker.app.ui.theme.PaperButton
import com.lifetracker.app.ui.theme.PaperButtonStyle
import com.lifetracker.app.ui.theme.PaperCard
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.DelicateCoroutinesApi
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.launch

/**
 * Asks Health Connect for one workout's GPS route (the screen where you tap Allow). It is built through reflection so a Health Connect
 * library without it only hides the button instead of stopping the app from building.
 */
private class RouteAsk : ActivityResultContract<String, Any?>() {
    private val inner: Any? = runCatching {
        Class.forName("androidx.health.connect.client.contracts.ExerciseRouteRequestContract").getDeclaredConstructor().newInstance()
    }.getOrNull()

    val available: Boolean get() = inner != null

    override fun createIntent(context: Context, input: String): Intent =
        runCatching {
            inner!!.javaClass.getMethod("createIntent", Context::class.java, String::class.java).invoke(inner, context, input) as Intent
        }.getOrElse { Intent() }

    override fun parseResult(resultCode: Int, intent: Intent?): Any? =
        runCatching {
            inner!!.javaClass.getMethod("parseResult", Int::class.javaPrimitiveType, Intent::class.java).invoke(inner, resultCode, intent)
        }.getOrNull()
}

private val dayFormat: DateTimeFormatter = DateTimeFormatter.ofPattern("d MMM yyyy")

private fun day(ms: Long): String = Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).format(dayFormat)

/** Stats → Health data: every record Health Connect holds (from the Huawei band through Health Sync), copied here and kept for good. */
@OptIn(DelicateCoroutinesApi::class)
@Composable
fun HealthDataScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val p = LocalPaper.current
    val dao = remember { AppDatabase.get(context).hcDao() }
    val summary by dao.summary().collectAsState(initial = emptyList())
    val routesSaved by dao.routesSaved().collectAsState(initial = 0)
    val routesWaiting by dao.routesWaiting().collectAsState(initial = 0)
    val progress by HealthArchive.progress.collectAsState()
    var granted by remember { mutableStateOf<Set<String>?>(null) }
    var lastRun by remember { mutableStateOf(HealthArchive.lastRun(context)) }
    var queue by remember { mutableStateOf<List<String>>(emptyList()) }
    val routeAsk = remember { RouteAsk() }

    BackHandler(onBack = onBack)

    suspend fun refreshGranted() {
        granted = runCatching { HealthConnectClient.getOrCreate(context).permissionController.getGrantedPermissions() }.getOrNull() ?: emptySet()
    }

    val askAll = rememberLauncherForActivityResult(PermissionController.createRequestPermissionResultContract()) {
        GlobalScope.launch { refreshGranted() }
        GlobalScope.launch { HealthArchive.sync(context); lastRun = HealthArchive.lastRun(context) }
    }
    val askRoute = rememberLauncherForActivityResult(routeAsk) { route ->
        val id = queue.firstOrNull()
        if (id != null && route != null) GlobalScope.launch { HealthArchive.saveRoute(context, id, route) }
        queue = queue.drop(1)
    }
    // Walks through the workouts that want your OK, one screen each.
    LaunchedEffect(queue) {
        val id = queue.firstOrNull() ?: return@LaunchedEffect
        askRoute.launch(id)
    }
    LaunchedEffect(progress) {
        if (progress.isEmpty()) lastRun = HealthArchive.lastRun(context)
    }
    LaunchedEffect(Unit) { refreshGranted() }

    val wanted = remember { HealthArchive.requestSet() }
    val missing = granted?.let { g -> wanted.count { it !in g } } ?: wanted.size
    val total = summary.sumOf { it.n }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item { SettingsTop("Health data", "Everything from Health Connect, kept here", onBack) }
        item {
            Text(
                "Your band writes to the Huawei Health app, Health Sync passes it to Health Connect, and this page copies every record from there " +
                    "onto this phone and never deletes it. Nothing is thrown away, so the years build up. What to do with it comes later.",
                fontSize = 13.sp, color = p.ink2,
            )
        }
        item {
            PaperCard(modifier = Modifier.fillMaxWidth(), padding = 14.dp, shadow = false) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Copying", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = p.ink)
                    Text(
                        when {
                            progress.isNotEmpty() -> "Copying now: $progress"
                            lastRun == 0L -> "Nothing copied yet."
                            else -> "Last copied " + Instant.ofEpochMilli(lastRun).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("d MMM, HH:mm")) + ". $total records saved."
                        },
                        fontSize = 13.sp, color = p.ink,
                    )
                    val note = HealthArchive.note(context)
                    if (note.isNotEmpty() && progress.isEmpty()) Text(note, fontSize = 12.sp, color = p.bad)
                    if (granted != null && missing > 0) {
                        Text(
                            if (missing == wanted.size) "Health Connect has not been told yet that this app may read your data."
                            else "$missing of ${wanted.size} kinds of data are still not allowed.",
                            fontSize = 12.5.sp, color = p.ink2,
                        )
                        PaperButton("Allow Health Connect data", { askAll.launch(wanted) }, small = true)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PaperButton(
                            "Copy now",
                            { GlobalScope.launch { HealthArchive.sync(context); lastRun = HealthArchive.lastRun(context) } },
                            small = true, enabled = progress.isEmpty(),
                        )
                    }
                    Text(
                        "It also copies on its own whenever the app reads your steps, at most every 20 minutes, and only while the app is open. " +
                            "The first copy of a long history can take several minutes: keep the app open.",
                        fontSize = 12.sp, color = p.ink2,
                    )
                }
            }
        }
        item {
            PaperCard(modifier = Modifier.fillMaxWidth(), padding = 14.dp, shadow = false) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Workout routes", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = p.ink)
                    Text("$routesSaved routes saved. $routesWaiting waiting for your OK.", fontSize = 13.sp, color = p.ink)
                    if (routesWaiting > 0 && routeAsk.available) {
                        PaperButton(
                            "Allow the waiting routes",
                            { GlobalScope.launch { queue = dao.routesNeedingOk() } },
                            small = true, enabled = queue.isEmpty(),
                        )
                        Text(
                            "Health Connect asks once for each workout, so this walks through them one screen at a time. Allow each, or press back to skip.",
                            fontSize = 12.sp, color = p.ink2,
                        )
                    }
                    if (queue.isNotEmpty()) {
                        PaperButton("Stop", { queue = emptyList() }, style = PaperButtonStyle.Ghost, small = true)
                    }
                }
            }
        }
        item {
            PaperCard(modifier = Modifier.fillMaxWidth(), padding = 14.dp, shadow = false) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("What is saved", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = p.ink)
                    if (summary.isEmpty()) {
                        Text(
                            "Nothing yet. If this stays empty after allowing, open Health Sync and check that it is sending data to Health Connect.",
                            fontSize = 12.5.sp, color = p.ink2,
                        )
                    }
                    summary.forEach { s ->
                        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.SpaceBetween) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(HealthArchive.label(s.type), fontSize = 14.sp, color = p.ink)
                                Text(day(s.firstMs) + " to " + day(s.lastMs), fontSize = 11.5.sp, color = p.ink2)
                            }
                            Text("${s.n}", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = p.ink)
                        }
                    }
                }
            }
        }
        item {
            Text(
                "Not included: stress, which Health Connect has no place for. Later this page can also read the file you get from Huawei's \"Request your data\" to fill gaps. " +
                    "These records are not in the backup file yet.",
                fontSize = 12.sp, color = p.ink2,
            )
        }
    }
}
