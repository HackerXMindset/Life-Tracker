package com.lifetracker.app.ui

import android.content.Context
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.PermissionController
import androidx.health.connect.client.permission.HealthPermission
import com.google.android.gms.maps.GoogleMap
import com.google.android.gms.maps.model.BitmapDescriptorFactory
import com.google.android.gms.maps.model.LatLng
import com.google.android.gms.maps.model.LatLngBounds
import com.google.android.gms.maps.model.MapStyleOptions
import com.google.android.gms.maps.model.MarkerOptions
import com.google.android.gms.maps.model.PolylineOptions
import com.google.android.gms.maps.model.RoundCap
import com.lifetracker.app.data.AppDatabase
import com.lifetracker.app.data.Feature as AppFeature
import com.lifetracker.app.data.Features
import com.lifetracker.app.data.HcDao
import com.lifetracker.app.data.HcJson
import com.lifetracker.app.data.HcInsights
import com.lifetracker.app.data.HcMetrics
import com.lifetracker.app.data.HcMetrics.DayValue
import com.lifetracker.app.data.HcMetrics.Metric
import com.lifetracker.app.data.HealthArchive
import com.lifetracker.app.data.MapProvider
import com.lifetracker.app.ui.theme.LocalPaper
import com.lifetracker.app.ui.theme.PaperButton
import com.lifetracker.app.ui.theme.PaperButtonStyle
import com.lifetracker.app.ui.theme.PaperCard
import com.lifetracker.app.ui.theme.PaperPill
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.DelicateCoroutinesApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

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

private val METRIC_COLORS: Map<Metric, Long> = mapOf(
    Metric.STEPS to 0xFF4CAF50, Metric.DISTANCE to 0xFF26A69A, Metric.ACTIVE to 0xFFFF7043, Metric.TOTAL to 0xFFEF5350,
    Metric.HEART to 0xFFE57373, Metric.RESTING to 0xFFEC407A, Metric.HRV to 0xFFAB47BC, Metric.OXYGEN to 0xFF42A5F5,
    Metric.BREATHING to 0xFF26C6DA, Metric.SLEEP to 0xFF9575CD, Metric.EXERCISE to 0xFF7E57C2, Metric.FLOORS to 0xFF8D6E63,
    Metric.WEIGHT to 0xFF5C9DFF, Metric.BODY_FAT to 0xFFFFB74D, Metric.PRESSURE to 0xFFFF8A65, Metric.VO2 to 0xFF66BB6A,
)

private fun colorOf(m: Metric): Color = Color(METRIC_COLORS[m] ?: 0xFF888888)

private val dayFmt: DateTimeFormatter = DateTimeFormatter.ofPattern("EEE d MMM")
private val shortFmt: DateTimeFormatter = DateTimeFormatter.ofPattern("d MMM")
private val timeFmt: DateTimeFormatter = DateTimeFormatter.ofPattern("h:mm a")
private val stampFmt: DateTimeFormatter = DateTimeFormatter.ofPattern("d MMM yyyy")

private fun hcDayLabel(d: LocalDate, today: LocalDate): String = when (d) {
    today -> "Today"
    today.minusDays(1) -> "Yesterday"
    else -> d.format(shortFmt)
}

private fun atZone(ms: Long, zone: ZoneId) = Instant.ofEpochMilli(ms).atZone(zone)

/** One day's value as text: "7,412", "7h 09m", "128/83". */
private fun valueText(metric: Metric, d: DayValue): String {
    val v = d.value ?: return "-"
    return when (metric) {
        Metric.SLEEP -> HcMetrics.duration(v * 60.0)
        Metric.PRESSURE -> HcMetrics.format(v, 0) + (d.low?.let { "/" + HcMetrics.format(it, 0) } ?: "")
        else -> HcMetrics.format(v, metric.decimals)
    }
}

private suspend fun loadDays(dao: HcDao, metric: Metric, days: Int, zone: ZoneId): List<DayValue> = withContext(Dispatchers.Default) {
    val today = LocalDate.now(zone)
    val first = today.minusDays(days - 1L)
    val from = first.atStartOfDay(zone).toInstant().toEpochMilli()
    val to = today.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
    // A night starts the evening before the day it counts for, so sleep (and a workout across midnight) is found by overlap.
    val rows = (if (metric == Metric.SLEEP) dao.overlapping(metric.type, from, to) else dao.range(metric.type, from, to)).map { HcMetrics.row(it) }
    HcMetrics.daily(metric, rows, zone, first, today)
}

private suspend fun loadNights(dao: HcDao, days: Int, zone: ZoneId): Map<LocalDate, HcMetrics.Sleep> = withContext(Dispatchers.Default) {
    val today = LocalDate.now(zone)
    val from = today.minusDays(days - 1L).atStartOfDay(zone).toInstant().toEpochMilli()
    val to = today.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
    val out = HashMap<LocalDate, HcMetrics.Sleep>()
    dao.overlapping(Metric.SLEEP.type, from, to).map { HcMetrics.row(it) }.forEach { r ->
        val s = HcMetrics.sleep(r)
        val day = atZone(r.endMs, zone).toLocalDate()
        val old = out[day]
        out[day] = if (old == null) s else HcMetrics.Sleep(
            old.asleepMin + s.asleepMin, old.deepMin + s.deepMin, old.remMin + s.remMin, old.lightMin + s.lightMin, old.awakeMin + s.awakeMin, old.hasStages || s.hasStages,
        )
    }
    out
}

private suspend fun readGranted(context: Context): Set<String> = withContext(Dispatchers.IO) {
    runCatching { HealthConnectClient.getOrCreate(context).permissionController.getGrantedPermissions() }.getOrDefault(emptySet())
}

/** Stats → Health data: everything Health Connect holds (from the Huawei band through Health Sync), saved here and shown as cards, charts and workouts. */
@Composable
fun HealthDataScreen(onBack: () -> Unit) {
    var sub by rememberSaveable { mutableStateOf(HealthNav.take()) }
    fun parent(s: String): String = when {
        s.startsWith("hr:") -> "m:HEART"
        s.startsWith("wo:") -> "w"
        else -> ""
    }
    val back: () -> Unit = { if (sub.isEmpty()) onBack() else sub = parent(sub) }
    BackHandler(onBack = back)
    val go: (String) -> Unit = { sub = it }
    val metric = if (sub.startsWith("m:")) runCatching { Metric.valueOf(sub.removePrefix("m:")) }.getOrNull() else null
    when {
        metric == Metric.SLEEP -> SleepPage(back)
        metric != null -> MetricPage(metric, go, back)
        sub.startsWith("hr:") -> HeartDayPage(sub.removePrefix("hr:").toLongOrNull() ?: LocalDate.now().toEpochDay(), back)
        sub == "w" -> WorkoutsPage(go, back)
        sub.startsWith("wo:") -> WorkoutPage(sub.removePrefix("wo:"), back)
        sub == "files" -> FilesPage(back)
        else -> HubPage(go, back)
    }
}

// ---------------------------------------------------------------------------------------------------------------------
// The first page: copy status and one card per thing

@OptIn(DelicateCoroutinesApi::class)
@Composable
private fun HubPage(go: (String) -> Unit, back: () -> Unit) {
    val context = LocalContext.current
    val p = LocalPaper.current
    val zone = remember { ZoneId.systemDefault() }
    val dao = remember { AppDatabase.get(context).hcDao() }
    val summary by dao.summary().collectAsState(initial = emptyList())
    val progress by HealthArchive.progress.collectAsState()
    var granted by remember { mutableStateOf<Set<String>?>(null) }
    var lastRun by remember { mutableStateOf(HealthArchive.lastRun(context)) }
    var cards by remember { mutableStateOf<Map<Metric, List<DayValue>>>(emptyMap()) }
    var loaded by remember { mutableStateOf(false) }

    val askAll = rememberLauncherForActivityResult(PermissionController.createRequestPermissionResultContract()) {
        GlobalScope.launch { granted = readGranted(context) }
        GlobalScope.launch { HealthArchive.sync(context); lastRun = HealthArchive.lastRun(context) }
    }
    LaunchedEffect(Unit) { granted = readGranted(context) }
    // Looks again at the saved records when a copy finishes (not on every page it saves).
    LaunchedEffect(lastRun, progress.isEmpty()) {
        if (progress.isNotEmpty()) return@LaunchedEffect
        lastRun = HealthArchive.lastRun(context)
        cards = Metric.entries.associateWith { loadDays(dao, it, it.window, zone) }
        loaded = true
    }

    val wanted = remember { HealthArchive.requestSet() }
    val missing = granted?.let { g -> wanted.count { it !in g } } ?: 0
    val total = summary.sumOf { it.n }
    val workoutCount = summary.firstOrNull { it.type == "ExerciseSessionRecord" }?.n ?: 0
    val shown = Metric.entries.filter { m -> cards[m]?.let { HcMetrics.latest(it) } != null }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item { SettingsTop("Health data", "Everything from Health Connect, kept here", back) }
        item {
            PaperCard(modifier = Modifier.fillMaxWidth(), padding = 14.dp, shadow = false) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        when {
                            progress.isNotEmpty() -> "Copying now: $progress"
                            lastRun == 0L -> "Nothing copied yet."
                            else -> "Last copied " + atZone(lastRun, zone).format(DateTimeFormatter.ofPattern("d MMM, HH:mm")) + ". $total records saved."
                        },
                        fontSize = 13.sp, color = p.ink,
                    )
                    val note = HealthArchive.note(context)
                    if (note.isNotEmpty() && progress.isEmpty()) Text(note, fontSize = 12.sp, color = p.bad)
                    if (granted != null && missing > 0) {
                        Text(
                            if (missing == wanted.size) "Health Connect has not been told yet that this app may read your data."
                            else "$missing of ${wanted.size} kinds of data are not allowed yet, so they are not copied. Tap Allow, then switch on \"Allow all\".",
                            fontSize = 12.5.sp, color = p.bad,
                        )
                        PaperButton("Allow Health Connect data", { askAll.launch(wanted) }, small = true)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PaperButton(
                            "Copy now",
                            { GlobalScope.launch { HealthArchive.sync(context); lastRun = HealthArchive.lastRun(context) } },
                            small = true, enabled = progress.isEmpty(),
                        )
                        PaperButton("What is saved", { go("files") }, style = PaperButtonStyle.Ghost, small = true)
                    }
                    Text(
                        "It copies by itself when the app reads your steps (at most every 20 minutes) and only while the app is open. A long history can take a few minutes the first time.",
                        fontSize = 12.sp, color = p.ink2,
                    )
                }
            }
        }
        if (loaded && shown.isEmpty()) {
            item {
                Text(
                    "No readings saved yet. Allow the data above and tap Copy now. If it stays empty, open Health Sync and check that it is sending to Health Connect.",
                    fontSize = 13.sp, color = p.ink2,
                )
            }
        }
        val usuals = HcInsights.SHOWN.mapNotNull { m -> HcInsights.usual(m, cards[m].orEmpty()) }
        if (usuals.isNotEmpty()) {
            item {
                PaperCard(modifier = Modifier.fillMaxWidth(), padding = 14.dp, shadow = false) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        MonoLabel("Against your usual")
                        usuals.forEach { u ->
                            Column {
                                Text(u.metric.title + " \u00b7 " + u.day.format(DateTimeFormatter.ofPattern("d MMM")), fontSize = 12.sp, color = p.ink2)
                                Text(HcInsights.phrase(u), fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = p.ink)
                            }
                        }
                        Text("Your latest day against the average of the 28 days before it. No score: what is good depends on you.", fontSize = 11.sp, color = p.ink2)
                    }
                }
            }
        }
        items(shown.chunked(2)) { pair ->
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
                pair.forEach { m -> MetricCard(m, cards[m].orEmpty(), Modifier.weight(1f)) { go("m:" + m.name) } }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }
        if (workoutCount > 0) {
            item {
                PaperCard(modifier = Modifier.fillMaxWidth(), padding = 14.dp, shadow = false, onClick = { go("w") }) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        MonoLabel("Workouts")
                        Text("$workoutCount workouts saved", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = p.ink)
                        Text("Each one with its distance, heart rate and route.", fontSize = 12.sp, color = p.ink2)
                    }
                }
            }
        }
    }
}

@Composable
private fun MetricCard(metric: Metric, days: List<DayValue>, modifier: Modifier, onClick: () -> Unit) {
    val p = LocalPaper.current
    val zone = remember { ZoneId.systemDefault() }
    val today = remember { LocalDate.now(zone) }
    val latest = HcMetrics.latest(days)
    val color = colorOf(metric)
    PaperCard(modifier = modifier, padding = 12.dp, shadow = false, onClick = onClick) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(metric.title, fontSize = 12.5.sp, color = p.ink2, maxLines = 1)
            if (latest == null) {
                Text("No data", fontSize = 15.sp, color = p.ink2)
            } else {
                Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(valueText(metric, latest), fontSize = 22.sp, fontWeight = FontWeight.Bold, color = p.ink, maxLines = 1)
                    if (metric != Metric.SLEEP) Text(metric.unit, fontSize = 11.5.sp, color = p.ink2, maxLines = 1)
                }
                Text(hcDayLabel(latest.day, today), fontSize = 11.sp, color = p.ink2)
                val last7 = days.takeLast(7)
                if (metric.bars) {
                    HcBars(last7.map { it.value }, color, Modifier.fillMaxWidth().height(34.dp))
                } else {
                    val pts = days.mapIndexedNotNull { i, d -> d.value?.let { i.toDouble() to it } }
                    HcLine(pts, color, Modifier.fillMaxWidth().height(34.dp), fill = true)
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------------------------------
// One thing over time

@Composable
private fun MetricPage(metric: Metric, go: (String) -> Unit, back: () -> Unit) {
    val context = LocalContext.current
    val p = LocalPaper.current
    val zone = remember { ZoneId.systemDefault() }
    val dao = remember { AppDatabase.get(context).hcDao() }
    var range by rememberSaveable { mutableStateOf(30) }
    var days by remember { mutableStateOf<List<DayValue>?>(null) }
    var nights by remember { mutableStateOf<Map<LocalDate, HcMetrics.Sleep>>(emptyMap()) }
    LaunchedEffect(metric, range) {
        days = loadDays(dao, metric, range, zone)
        nights = if (metric == Metric.SLEEP) loadNights(dao, range, zone) else emptyMap()
    }
    val color = colorOf(metric)
    val list = days.orEmpty()
    val latest = HcMetrics.latest(list)
    val stats = HcMetrics.stats(list)
    val today = remember { LocalDate.now(zone) }
    val sums = metric.agg == HcMetrics.Agg.SUM

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item { SettingsTop(metric.title, "From Health Connect, saved on this phone", back) }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(7 to "7 days", 30 to "30 days", 90 to "90 days", 365 to "1 year").forEach { (d, label) ->
                    PaperPill(label, range == d, { range = d })
                }
            }
        }
        item {
            PaperCard(modifier = Modifier.fillMaxWidth(), padding = 14.dp, shadow = false) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (days == null) {
                        Text("Loading...", fontSize = 13.sp, color = p.ink2)
                    } else if (latest == null || stats == null) {
                        Text("Nothing saved for this in the last $range days.", fontSize = 13.sp, color = p.ink2)
                    } else {
                        Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(valueText(metric, latest), fontSize = 30.sp, fontWeight = FontWeight.Bold, color = p.ink)
                            if (metric != Metric.SLEEP) Text(metric.unit, fontSize = 13.sp, color = p.ink2)
                            Text(hcDayLabel(latest.day, today), fontSize = 12.sp, color = p.ink2)
                        }
                        if (metric.bars) {
                            HcBars(list.map { it.value }, color, Modifier.fillMaxWidth().height(150.dp))
                        } else {
                            val pts = list.mapIndexedNotNull { i, d -> d.value?.let { i.toDouble() to it } }
                            HcLine(pts, color, Modifier.fillMaxWidth().height(150.dp), fill = true, dots = pts.size <= 45)
                        }
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(list.first().day.format(shortFmt), fontSize = 11.sp, color = p.ink2)
                            Text(list.last().day.format(shortFmt), fontSize = 11.sp, color = p.ink2)
                        }
                        val low = if (metric == Metric.HEART) list.mapNotNull { it.low }.minOrNull() ?: stats.min else stats.min
                        val high = if (metric == Metric.HEART) list.mapNotNull { it.high }.maxOrNull() ?: stats.max else stats.max
                        fun t(v: Double) = if (metric == Metric.SLEEP) HcMetrics.duration(v * 60.0) else HcMetrics.format(v, metric.decimals)
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            StatCell(if (sums) "Average per day" else "Average", t(stats.average), Modifier.weight(1f))
                            StatCell(if (sums) "Best day" else "Highest", t(high), Modifier.weight(1f))
                            StatCell(if (sums) "Lowest day" else "Lowest", t(low), Modifier.weight(1f))
                        }
                        Text("${stats.daysWithData} of ${list.size} days have data.", fontSize = 11.5.sp, color = p.ink2)
                    }
                }
            }
        }
        items(list.filter { it.value != null }.asReversed().take(150)) { d ->
            val extra = when (metric) {
                Metric.HEART -> if (d.low != null && d.high != null) "lowest ${HcMetrics.format(d.low, 0)}, highest ${HcMetrics.format(d.high, 0)}. Tap for the day." else ""
                Metric.SLEEP -> nights[d.day]?.takeIf { it.hasStages }?.let {
                    "deep ${HcMetrics.duration(it.deepMin)}, REM ${HcMetrics.duration(it.remMin)}, light ${HcMetrics.duration(it.lightMin)}, awake ${HcMetrics.duration(it.awakeMin)}"
                } ?: ""
                else -> ""
            }
            PaperCard(
                modifier = Modifier.fillMaxWidth(), padding = 12.dp, shadow = false,
                onClick = if (metric == Metric.HEART) ({ go("hr:" + d.day.toEpochDay()) }) else null,
            ) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.Top) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(d.day.format(dayFmt), fontSize = 14.sp, color = p.ink)
                        if (extra.isNotEmpty()) Text(extra, fontSize = 11.5.sp, color = p.ink2)
                    }
                    Text(
                        valueText(metric, d) + if (metric == Metric.SLEEP) "" else " " + metric.unit,
                        fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = p.ink,
                    )
                }
            }
        }
    }
}

@Composable
private fun StatCell(label: String, value: String, modifier: Modifier = Modifier) {
    val p = LocalPaper.current
    Column(modifier = modifier) {
        Text(label, fontSize = 11.sp, color = p.ink2)
        Text(value, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = p.ink)
    }
}

// ---------------------------------------------------------------------------------------------------------------------
// Sleep: one night as bands, and the nights before it

private fun stageName(stage: Int): String = when (stage) {
    5 -> "Deep sleep"
    6 -> "REM sleep"
    1 -> "Awake"
    else -> "Light sleep"
}

@Composable
private fun SleepPage(back: () -> Unit) {
    val context = LocalContext.current
    val p = LocalPaper.current
    val zone = remember { ZoneId.systemDefault() }
    val dao = remember { AppDatabase.get(context).hcDao() }
    var nights by remember { mutableStateOf<List<HcMetrics.Night>?>(null) }
    var epoch by rememberSaveable { mutableStateOf(Long.MIN_VALUE) }
    LaunchedEffect(Unit) {
        nights = withContext(Dispatchers.Default) {
            val today = LocalDate.now(zone)
            val from = today.minusDays(120).atStartOfDay(zone).toInstant().toEpochMilli()
            val to = today.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
            HcMetrics.nights(dao.overlapping(Metric.SLEEP.type, from, to).map { HcMetrics.row(it) })
        }
    }
    val list = nights.orEmpty()
    fun wakeDay(n: HcMetrics.Night): LocalDate = atZone(n.endMs, zone).toLocalDate()
    val newest = list.maxByOrNull { it.endMs }?.let { wakeDay(it) }
    val oldest = list.minByOrNull { it.endMs }?.let { wakeDay(it) }
    val day: LocalDate = if (epoch == Long.MIN_VALUE) (newest ?: LocalDate.now(zone)) else LocalDate.ofEpochDay(epoch)
    val ofDay = list.filter { wakeDay(it) == day }
    val main = ofDay.maxByOrNull { it.endMs - it.startMs }
    val naps = ofDay.filter { it !== main }
    val today = remember { LocalDate.now(zone) }
    val perDay = list.groupBy { wakeDay(it) }.mapValues { e -> e.value.sumOf { it.asleepMin } }
    val last30 = (29 downTo 0).map { today.minusDays(it.toLong()) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item { SettingsTop("Sleep", "Stages from your band, saved on this phone", back) }
        item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                PaperButton("Earlier", { epoch = day.minusDays(1).toEpochDay() }, style = PaperButtonStyle.Ghost, small = true, enabled = oldest != null && day > oldest)
                Text(day.format(DateTimeFormatter.ofPattern("EEE d MMM")), fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = p.ink)
                PaperButton("Later", { epoch = day.plusDays(1).toEpochDay() }, style = PaperButtonStyle.Ghost, small = true, enabled = newest != null && day < newest)
            }
        }
        item {
            PaperCard(modifier = Modifier.fillMaxWidth(), padding = 14.dp, shadow = false) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (nights == null) {
                        Text("Loading...", fontSize = 13.sp, color = p.ink2)
                    } else if (main == null) {
                        Text("No sleep saved for the night ending on this day.", fontSize = 13.sp, color = p.ink2)
                    } else {
                        Text("Night sleep", fontSize = 12.sp, color = p.ink2)
                        Text(HcMetrics.duration(main.asleepMin), fontSize = 30.sp, fontWeight = FontWeight.Bold, color = p.ink)
                        if (main.hasStages) {
                            HcHypnogram(main.segments, main.startMs, main.endMs, Modifier.fillMaxWidth().height(170.dp))
                        } else {
                            Text("This night has no stage detail, only the total time.", fontSize = 12.sp, color = p.ink2)
                        }
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("Bed time " + atZone(main.startMs, zone).format(DateTimeFormatter.ofPattern("HH:mm")), fontSize = 12.sp, color = p.ink2)
                            Text("Woke up " + atZone(main.endMs, zone).format(DateTimeFormatter.ofPattern("HH:mm")), fontSize = 12.sp, color = p.ink2)
                        }
                        if (main.hasStages) {
                            val all = (main.asleepMin + main.awakeMin).coerceAtLeast(1.0)
                            listOf(5 to main.deepMin, 4 to main.lightMin, 6 to main.remMin, 1 to main.awakeMin).forEach { (stage, min) ->
                                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Box(Modifier.height(10.dp).width(10.dp).clip(RoundedCornerShape(5.dp)).background(hcStageColor(stage)))
                                    Text(stageName(stage), fontSize = 13.sp, color = p.ink, modifier = Modifier.weight(1f))
                                    Text(HcMetrics.format(min / all * 100.0, 0) + "%", fontSize = 12.sp, color = p.ink2)
                                    Text(HcMetrics.duration(min), fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = p.ink)
                                }
                            }
                            Text("Woke up ${main.wakeCount} times in the night.", fontSize = 12.sp, color = p.ink2)
                        }
                        naps.forEach { n ->
                            Text(
                                "Nap " + atZone(n.startMs, zone).format(timeFmt) + ", " + HcMetrics.duration(n.asleepMin),
                                fontSize = 12.sp, color = p.ink2,
                            )
                        }
                    }
                }
            }
        }
        item {
            PaperCard(modifier = Modifier.fillMaxWidth(), padding = 14.dp, shadow = false) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Last 30 days", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = p.ink)
                    val have = last30.mapNotNull { perDay[it] }
                    if (have.isEmpty()) {
                        Text("No nights saved in the last 30 days.", fontSize = 12.5.sp, color = p.ink2)
                    } else {
                        HcBars(last30.map { perDay[it] }, colorOf(Metric.SLEEP), Modifier.fillMaxWidth().height(110.dp))
                        Text("Average " + HcMetrics.duration(have.average()) + " over ${have.size} nights.", fontSize = 12.sp, color = p.ink2)
                    }
                }
            }
        }
        items(list.sortedByDescending { it.endMs }.take(60)) { n ->
            val d = wakeDay(n)
            PaperCard(modifier = Modifier.fillMaxWidth(), padding = 12.dp, shadow = false, onClick = { epoch = d.toEpochDay() }) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.Top) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(d.format(dayFmt), fontSize = 14.sp, color = p.ink)
                        if (n.hasStages) {
                            Text(
                                "deep ${HcMetrics.duration(n.deepMin)}, REM ${HcMetrics.duration(n.remMin)}, light ${HcMetrics.duration(n.lightMin)}, awake ${HcMetrics.duration(n.awakeMin)}",
                                fontSize = 11.5.sp, color = p.ink2,
                            )
                        }
                    }
                    Text(HcMetrics.duration(n.asleepMin), fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = p.ink)
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------------------------------
// One day of heart rate

@Composable
private fun HeartDayPage(startDay: Long, back: () -> Unit) {
    val context = LocalContext.current
    val p = LocalPaper.current
    val zone = remember { ZoneId.systemDefault() }
    val dao = remember { AppDatabase.get(context).hcDao() }
    var epoch by rememberSaveable { mutableStateOf(startDay) }
    var readings by remember { mutableStateOf<List<HcMetrics.Reading>?>(null) }
    val day = LocalDate.ofEpochDay(epoch)
    LaunchedEffect(epoch) {
        readings = null
        readings = withContext(Dispatchers.Default) {
            val from = day.atStartOfDay(zone).toInstant().toEpochMilli()
            val to = day.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
            dao.overlapping(Metric.HEART.type, from, to).map { HcMetrics.row(it) }
                .flatMap { HcMetrics.readings(Metric.HEART, it) }.filter { it.ms in from until to }.sortedBy { it.ms }
        }
    }
    val list = readings.orEmpty()
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item { SettingsTop("Heart rate", day.format(DateTimeFormatter.ofPattern("EEEE d MMMM")), back) }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PaperButton("Previous day", { epoch -= 1 }, style = PaperButtonStyle.Ghost, small = true)
                PaperButton("Next day", { epoch += 1 }, style = PaperButtonStyle.Ghost, small = true, enabled = day < LocalDate.now(zone))
            }
        }
        item {
            PaperCard(modifier = Modifier.fillMaxWidth(), padding = 14.dp, shadow = false) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (readings == null) {
                        Text("Loading...", fontSize = 13.sp, color = p.ink2)
                    } else if (list.isEmpty()) {
                        Text("No heart rate saved for this day.", fontSize = 13.sp, color = p.ink2)
                    } else {
                        HcLine(list.map { it.ms.toDouble() to it.v }, colorOf(Metric.HEART), Modifier.fillMaxWidth().height(180.dp), fill = true, stroke = 1.5.dp)
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(atZone(list.first().ms, zone).format(timeFmt), fontSize = 11.sp, color = p.ink2)
                            Text(atZone(list.last().ms, zone).format(timeFmt), fontSize = 11.sp, color = p.ink2)
                        }
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            StatCell("Average", HcMetrics.format(list.map { it.v }.average(), 0) + " bpm", Modifier.weight(1f))
                            StatCell("Lowest", HcMetrics.format(list.minOf { it.v }, 0) + " bpm", Modifier.weight(1f))
                            StatCell("Highest", HcMetrics.format(list.maxOf { it.v }, 0) + " bpm", Modifier.weight(1f))
                        }
                        Text("${list.size} readings.", fontSize = 11.5.sp, color = p.ink2)
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------------------------------
// Workouts

@Composable
private fun WorkoutsPage(go: (String) -> Unit, back: () -> Unit) {
    val context = LocalContext.current
    val p = LocalPaper.current
    val zone = remember { ZoneId.systemDefault() }
    val dao = remember { AppDatabase.get(context).hcDao() }
    var workouts by remember { mutableStateOf<List<HcMetrics.Workout>?>(null) }
    val states by dao.routeStates().collectAsState(initial = emptyList())
    LaunchedEffect(Unit) {
        workouts = withContext(Dispatchers.Default) { dao.workouts(400).map { HcMetrics.workout(it.id, HcMetrics.row(it)) } }
    }
    val routeOf = states.associate { it.sessionId to it.points }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item { SettingsTop("Workouts", "Newest first", back) }
        if (workouts == null) item { Text("Loading...", fontSize = 13.sp, color = p.ink2) }
        if (workouts?.isEmpty() == true) item { Text("No workouts saved yet.", fontSize = 13.sp, color = p.ink2) }
        workouts?.let { list ->
            com.lifetracker.app.data.WorkoutWeeks.text(com.lifetracker.app.data.WorkoutWeeks.summary(list, LocalDate.now(zone), zone))?.let { line ->
                item { Text(line, fontSize = 13.sp, color = p.ink) }
            }
        }
        items(workouts.orEmpty()) { w ->
            val start = atZone(w.startMs, zone)
            val route = routeOf[w.id]
            PaperCard(modifier = Modifier.fillMaxWidth(), padding = 12.dp, shadow = false, onClick = { go("wo:" + w.id) }) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(w.title, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = p.ink)
                    Text(
                        start.format(dayFmt) + ", " + start.format(timeFmt) + " - " + HcMetrics.duration((w.endMs - w.startMs) / 60_000.0),
                        fontSize = 12.sp, color = p.ink2,
                    )
                    if (route != null && route > 0) Text("Route saved", fontSize = 11.5.sp, color = p.ink2)
                    if (route == -1) Text("Route waiting for your OK", fontSize = 11.5.sp, color = p.bad)
                }
            }
        }
    }
}

private class WorkoutData(
    val w: HcMetrics.Workout,
    val distanceKm: Double?,
    val activeKcal: Double?,
    val steps: Double?,
    val hr: List<HcMetrics.Reading>,
    val routeState: Int?,
    val points: List<HcMetrics.RoutePoint>,
)

private suspend fun loadWorkout(dao: HcDao, id: String): WorkoutData? = withContext(Dispatchers.Default) {
    val entity = dao.record(id) ?: return@withContext null
    val w = HcMetrics.workout(id, HcMetrics.row(entity))
    val from = w.startMs - 60_000L
    val to = w.endMs + 60_000L
    fun sum(metric: Metric, rows: List<HcMetrics.Row>): Double? {
        val v = rows.flatMap { HcMetrics.readings(metric, it) }.filter { it.ms in from..to }
        return if (v.isEmpty()) null else v.sumOf { it.v }
    }
    val dist = sum(Metric.DISTANCE, dao.overlapping(Metric.DISTANCE.type, w.startMs, w.endMs).map { HcMetrics.row(it) })
    val kcal = sum(Metric.ACTIVE, dao.overlapping(Metric.ACTIVE.type, w.startMs, w.endMs).map { HcMetrics.row(it) })
    val steps = sum(Metric.STEPS, dao.overlapping(Metric.STEPS.type, w.startMs, w.endMs).map { HcMetrics.row(it) })
    val hr = dao.overlapping(Metric.HEART.type, w.startMs, w.endMs).map { HcMetrics.row(it) }
        .flatMap { HcMetrics.readings(Metric.HEART, it) }.filter { it.ms in w.startMs..w.endMs }.sortedBy { it.ms }
    val route = dao.route(id)
    val points = if (route != null && route.points > 0) HcMetrics.route(HcJson.gunzip(route.data)) else emptyList()
    WorkoutData(w, dist, kcal, steps, hr, route?.points, points)
}

@OptIn(DelicateCoroutinesApi::class)
@Composable
private fun WorkoutPage(id: String, back: () -> Unit) {
    val context = LocalContext.current
    val p = LocalPaper.current
    val zone = remember { ZoneId.systemDefault() }
    val dao = remember { AppDatabase.get(context).hcDao() }
    var data by remember { mutableStateOf<WorkoutData?>(null) }
    var missing by remember { mutableStateOf(false) }
    var reload by remember { mutableIntStateOf(0) }
    val routeAsk = remember { RouteAsk() }
    val askRoute = rememberLauncherForActivityResult(routeAsk) { route ->
        if (route != null) GlobalScope.launch { HealthArchive.saveRoute(context, id, route); reload++ }
    }
    LaunchedEffect(id, reload) {
        val d = loadWorkout(dao, id)
        data = d
        missing = d == null
    }
    val d = data
    var replay by rememberSaveable { mutableStateOf(false) }
    if (replay && d != null && d.points.size >= 2) {
        WorkoutReplay(d.w.title, d.w.type, d.points) { replay = false }
        return
    }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (d == null) {
            item { SettingsTop("Workout", "", back) }
            item { Text(if (missing) "This workout is not saved." else "Loading...", fontSize = 13.sp, color = p.ink2) }
            return@LazyColumn
        }
        val start = atZone(d.w.startMs, zone)
        item { SettingsTop(d.w.title, start.format(DateTimeFormatter.ofPattern("EEEE d MMMM, h:mm a")), back) }
        item {
            when {
                d.points.size >= 2 -> HcRouteMap(d.points, Modifier.fillMaxWidth().height(280.dp))
                d.routeState == -1 -> PaperCard(modifier = Modifier.fillMaxWidth(), padding = 14.dp, shadow = false) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Health Connect keeps the route of this workout behind one more OK.", fontSize = 13.sp, color = p.ink)
                        if (routeAsk.available) PaperButton("Allow this route", { askRoute.launch(id) }, small = true)
                        else Text("This version of Health Connect cannot ask from here.", fontSize = 12.sp, color = p.ink2)
                    }
                }
                d.routeState == 0 -> Text("This workout has no route.", fontSize = 13.sp, color = p.ink2)
                else -> Text("Route not read yet. Go back and tap Copy now.", fontSize = 13.sp, color = p.ink2)
            }
        }
        if (d.points.size >= 2) item { PaperButton("Replay the route", { replay = true }) }
        item {
            val minutes = (d.w.endMs - d.w.startMs) / 60_000.0
            val routeKm = if (d.points.size >= 2) HcMetrics.routeMeters(d.points) / 1000.0 else null
            val km = d.distanceKm ?: routeKm
            val cells = ArrayList<Pair<String, String>>()
            cells += "Time" to HcMetrics.duration(minutes)
            if (km != null) cells += "Distance" to HcMetrics.format(km, 2) + " km"
            if (km != null && km > 0.05 && minutes > 0) {
                val pace = minutes / km
                cells += "Pace" to "${pace.toInt()}:${"%02d".format(((pace - pace.toInt()) * 60).toInt())} /km"
            }
            if (d.activeKcal != null) cells += "Active energy" to HcMetrics.format(d.activeKcal, 0) + " kcal"
            if (d.steps != null) cells += "Steps" to HcMetrics.format(d.steps, 0)
            if (d.hr.isNotEmpty()) {
                cells += "Average heart rate" to HcMetrics.format(d.hr.map { it.v }.average(), 0) + " bpm"
                cells += "Highest heart rate" to HcMetrics.format(d.hr.maxOf { it.v }, 0) + " bpm"
            }
            if (d.points.size >= 2 && d.points.any { it.altitude != null }) cells += "Climb" to HcMetrics.format(HcMetrics.routeClimb(d.points), 0) + " m"
            PaperCard(modifier = Modifier.fillMaxWidth(), padding = 14.dp, shadow = false) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    cells.chunked(2).forEach { pair ->
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            pair.forEach { (label, value) -> StatCell(label, value, Modifier.weight(1f)) }
                            if (pair.size == 1) Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }
        }
        if (d.hr.size >= 2) {
            item {
                PaperCard(modifier = Modifier.fillMaxWidth(), padding = 14.dp, shadow = false) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Heart rate", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = p.ink)
                        HcLine(d.hr.map { it.ms.toDouble() to it.v }, colorOf(Metric.HEART), Modifier.fillMaxWidth().height(120.dp), fill = true, stroke = 1.5.dp)
                    }
                }
            }
        }
    }
}

/** The route on the dark map (when maps are on) or drawn as a plain shape (when they are off). Orange line, green start, red end. */
@Composable
private fun HcRouteMap(points: List<HcMetrics.RoutePoint>, modifier: Modifier) {
    val context = LocalContext.current
    val density = LocalDensity.current.density
    val p = LocalPaper.current
    val orange = Color(0xFFFF7A1A)
    val green = Color(0xFF3DDC84)
    val red = Color(0xFFEF5350)
    val google = remember { MapProvider.useGoogle(context) && Features.isOn(context, AppFeature.MAPS) }
    if (!google) {
        Box(modifier.clip(RoundedCornerShape(14.dp)).background(p.surface2)) {
            HcRouteShape(points.map { it.lat to it.lng }, orange, green, red, Modifier.fillMaxSize())
        }
        return
    }
    var ready by remember { mutableStateOf<GoogleMap?>(null) }
    Box(modifier.clip(RoundedCornerShape(14.dp)).background(p.surface2)) {
        GoogleMapView(modifier = Modifier.fillMaxSize()) { map ->
            map.uiSettings.isMapToolbarEnabled = false
            map.uiSettings.isCompassEnabled = false
            map.mapType = GoogleMap.MAP_TYPE_NORMAL
            map.setMapStyle(MapStyleOptions(FLYOVER_STYLE))
            ready = map
        }
    }
    LaunchedEffect(ready, points) {
        val map = ready ?: return@LaunchedEffect
        map.clear()
        val latLngs = points.map { LatLng(it.lat, it.lng) }
        map.addPolyline(
            PolylineOptions().addAll(latLngs).color(0xFFFF7A1A.toInt()).width(5f * density).startCap(RoundCap()).endCap(RoundCap()).zIndex(2f),
        )
        fun pin(at: LatLng, color: Color) = map.addMarker(
            MarkerOptions().position(at).anchor(0.5f, 0.5f).zIndex(3f)
                .icon(BitmapDescriptorFactory.fromBitmap(dotBitmap(color.toArgb(), android.graphics.Color.WHITE, 6f, density))),
        )
        pin(latLngs.first(), green)
        pin(latLngs.last(), red)
        val bounds = LatLngBounds.builder().apply { latLngs.forEach { include(it) } }.build()
        map.fitBounds(bounds, (48 * density).toInt())
    }
}

// ---------------------------------------------------------------------------------------------------------------------
// What is allowed and what is saved, kind by kind

@OptIn(DelicateCoroutinesApi::class)
@Composable
private fun FilesPage(back: () -> Unit) {
    val context = LocalContext.current
    val p = LocalPaper.current
    val zone = remember { ZoneId.systemDefault() }
    val dao = remember { AppDatabase.get(context).hcDao() }
    val summary by dao.summary().collectAsState(initial = emptyList())
    val routesSaved by dao.routesSaved().collectAsState(initial = 0)
    val routesWaiting by dao.routesWaiting().collectAsState(initial = 0)
    var granted by remember { mutableStateOf<Set<String>?>(null) }
    var queue by remember { mutableStateOf<List<String>>(emptyList()) }
    val wanted = remember { HealthArchive.requestSet() }
    val askAll = rememberLauncherForActivityResult(PermissionController.createRequestPermissionResultContract()) {
        GlobalScope.launch { granted = readGranted(context) }
        GlobalScope.launch { HealthArchive.sync(context) }
    }
    val routeAsk = remember { RouteAsk() }
    val askRoute = rememberLauncherForActivityResult(routeAsk) { route ->
        val id = queue.firstOrNull()
        if (id != null && route != null) GlobalScope.launch { HealthArchive.saveRoute(context, id, route) }
        queue = queue.drop(1)
    }
    LaunchedEffect(queue) {
        val id = queue.firstOrNull() ?: return@LaunchedEffect
        askRoute.launch(id)
    }
    LaunchedEffect(Unit) { granted = readGranted(context) }
    val counts = summary.associateBy { it.type }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item { SettingsTop("What is saved", "Every kind of record, and why one may be empty", back) }
        item {
            PaperCard(modifier = Modifier.fillMaxWidth(), padding = 14.dp, shadow = false) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Workout routes", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = p.ink)
                    Text("$routesSaved routes saved. $routesWaiting waiting for your OK.", fontSize = 13.sp, color = p.ink)
                    if (routesWaiting > 0 && routeAsk.available) {
                        PaperButton("Allow all waiting routes", { GlobalScope.launch { queue = dao.routesNeedingOk() } }, small = true, enabled = queue.isEmpty())
                        Text(
                            "Health Connect asks once for each workout, so this walks through them one screen at a time. Allow each, or press back to skip. You can also open a workout and allow only its route.",
                            fontSize = 12.sp, color = p.ink2,
                        )
                    }
                    if (queue.isNotEmpty()) PaperButton("Stop", { queue = emptyList() }, style = PaperButtonStyle.Ghost, small = true)
                }
            }
        }
        item {
            val missing = granted?.let { g -> wanted.count { it !in g } } ?: 0
            if (granted != null && missing > 0) {
                PaperCard(modifier = Modifier.fillMaxWidth(), padding = 14.dp, shadow = false) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("$missing of ${wanted.size} kinds of data are not allowed yet.", fontSize = 13.sp, color = p.bad)
                        PaperButton("Allow Health Connect data", { askAll.launch(wanted) }, small = true)
                    }
                }
            }
        }
        items(HealthArchive.TYPES.mapNotNull { n -> HealthArchive.recordClass(n)?.let { n to it } }) { (name, kclass) ->
            val allowed = granted?.contains(HealthPermission.getReadPermission(kclass))
            val s = counts[name]
            val err = HealthArchive.error(context, name)
            val (text, bad) = when {
                allowed == false -> "Not allowed in Health Connect, so not copied." to true
                err.isNotEmpty() -> "Could not be read: $err" to true
                s != null -> "${s.n} saved, ${atZone(s.firstMs, zone).format(stampFmt)} to ${atZone(s.lastMs, zone).format(stampFmt)}" to false
                allowed == null -> "Checking..." to false
                else -> "Allowed, but Health Connect holds none (or not copied yet)." to false
            }
            Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                Text(HealthArchive.label(name), fontSize = 14.sp, color = p.ink)
                Text(text, fontSize = 11.5.sp, color = if (bad) p.bad else p.ink2)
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
