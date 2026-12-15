package com.lifetracker.app.ui

import com.lifetracker.app.data.MapProvider
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlin.math.roundToInt
import com.lifetracker.app.data.AreaSource
import com.lifetracker.app.data.AreaState
import com.lifetracker.app.data.MapAreaEntity
import com.lifetracker.app.data.MapLimits
import com.lifetracker.app.data.MapStyleEntity
import com.lifetracker.app.data.OfflineRules
import com.lifetracker.app.data.TileMath
import com.lifetracker.app.data.MapStyles
import com.lifetracker.app.ui.theme.LocalPaper
import com.lifetracker.app.ui.theme.PaperButton
import com.lifetracker.app.ui.theme.PaperButtonStyle
import com.lifetracker.app.ui.theme.PaperCard
import com.lifetracker.app.ui.theme.PaperPill

/** Settings > Places and trips > Maps: the style the maps use, your own styles, and where the map comes from. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MapsScreen(onBack: () -> Unit, vm: MapsViewModel = viewModel()) {
    val paper = LocalPaper.current
    val styles by vm.styles.collectAsState()
    val selected by vm.selected.collectAsState()
    val areas by vm.areas.collectAsState()
    val prefs by vm.prefs.collectAsState()
    val average by vm.average.collectAsState()
    val styleLimit by vm.styleLimit.collectAsState()
    var adding by remember { mutableStateOf(false) }
    var framing by remember { mutableStateOf(false) }
    BackHandler(onBack = onBack)

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item { SettingsTop("Maps", "The look of the map on trips and places", onBack) }
        item { PaperSection("Google satellite map") }
        item { GoogleMapSwitch() }
        item { PaperSection("Place names from Google") }
        item { GooglePlacesSwitch() }
        item { PaperSection("3D replay") }
        item { Replay3dSwitch() }
        item { PaperSection("Map style") }
        items(MapStyles.builtIn, key = { it.id }) { s ->
            StyleRow(s.name, "Built in · OpenFreeMap", selected == s.id, onUse = { vm.select(s.id) }, onHide = null)
        }
        items(styles.filter { !it.hidden }, key = { it.id }) { s ->
            StyleRow(s.name, "Yours", selected == s.id, onUse = { vm.select(s.id) }, onHide = { vm.setHidden(s, true) })
        }
        item { PaperButton("Add your own style", { adding = true }, modifier = Modifier.fillMaxWidth(), style = PaperButtonStyle.Ghost) }
        item {
            Text(
                "A style address looks like https://example.com/style.json. A tile address has {z}, {x} and {y} in it. " +
                    "If the provider wants a key, write {key} in the address and put the key in its own box. " +
                    "A style you add is your own responsibility: check what its provider allows.",
                fontSize = 12.sp,
                color = paper.ink2,
            )
        }
        val hidden = styles.filter { it.hidden }
        if (hidden.isNotEmpty()) {
            item { PaperSection("Hidden styles", "kept, can be shown again") }
            items(hidden, key = { it.id }) { s ->
                PaperCard(modifier = Modifier.fillMaxWidth(), shadow = false) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(s.name, modifier = Modifier.weight(1f), fontSize = 14.sp, color = paper.ink)
                        PaperButton("Show again", { vm.setHidden(s, false) }, style = PaperButtonStyle.Ghost, small = true)
                    }
                }
            }
        }
        item { PaperSection("Where the map comes from") }
        item {
            PaperCard(modifier = Modifier.fillMaxWidth(), shadow = false) {
                Text(
                    "The map is the one place where the app talks to an outside server. Asking for a map tile tells that server " +
                        "roughly which area you are looking at. Nothing else is sent: no account, no readings, no names. " +
                        "The built-in styles come from OpenFreeMap (" + MapStyles.ATTRIBUTION + ").",
                    fontSize = 13.sp,
                    color = paper.ink,
                )
            }
        }
        item { PaperSection("Offline maps", "kept on the phone") }
        item {
            val used = vm.usedBytes(areas)
            val waiting = areas.count { it.state == AreaState.QUEUED }
            val running = areas.count { it.state == AreaState.DOWNLOADING }
            val failedCount = areas.count { it.state == AreaState.FAILED }
            PaperCard(modifier = Modifier.fillMaxWidth(), shadow = false) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(MapLimits.usedText(used, prefs.limitBytes), fontSize = 15.sp, fontWeight = FontWeight.Bold, color = paper.ink)
                    if (prefs.limitBytes > 0L) {
                        val shape = RoundedCornerShape(4.dp)
                        Box(modifier = Modifier.fillMaxWidth().height(8.dp).background(paper.line, shape)) {
                            Box(modifier = Modifier.fillMaxWidth(MapLimits.fill(used, prefs.limitBytes)).height(8.dp).background(paper.ink, shape))
                        }
                    }
                    Text(TileMath.sizeText(vm.freeBytes()) + " free on the phone", fontSize = 12.sp, color = paper.ink2)
                    Text(
                        when {
                            prefs.paused -> "Downloads are paused" + if (waiting + running > 0) " · " + (waiting + running) + " waiting" else ""
                            running + waiting == 0 -> "Nothing is waiting to download"
                            else -> (if (running > 0) "$running downloading" else "") + (if (running > 0 && waiting > 0) " · " else "") +
                                (if (waiting > 0) "$waiting waiting" else "")
                        },
                        fontSize = 13.sp,
                        color = paper.ink,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (prefs.paused) PaperButton("Resume downloads", vm::resume, small = true)
                        else PaperButton("Pause downloads", vm::pause, style = PaperButtonStyle.Ghost, small = true, enabled = running + waiting > 0)
                        if (failedCount > 0) PaperButton("Try $failedCount failed again", vm::retryFailed, style = PaperButtonStyle.Ghost, small = true)
                    }
                }
            }
        }
        item { PaperSection("Space", "the most the maps may take") }
        item {
            PaperCard(modifier = Modifier.fillMaxWidth(), shadow = false) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        MapLimits.CHOICES.forEach { c -> PaperPill(MapLimits.label(c), prefs.limitBytes == c, { vm.setLimit(c) }) }
                    }
                    Text(
                        "Together, downloaded maps stay under this size. Pick No limit to keep every map you download.",
                        fontSize = 12.sp,
                        color = paper.ink2,
                    )
                }
            }
        }
        item {
            SetCard {
                ToggleRow(
                    "Delete the least used maps by itself", prefs.autoDelete, vm::setAutoDelete, first = true,
                    hint = "When the limit would be passed, maps of other styles and of places you no longer have go first, then the ones you have not been in for longest. " +
                        "Areas you download by hand are never deleted by itself. Off: nothing is deleted, and a download that does not fit waits for you.",
                )
                ToggleRow(
                    "No map for a place I never go to", prefs.skipUnusedPlaces, vm::setSkipUnusedPlaces,
                    hint = "A place with no visit for ${MapLimits.UNUSED_DAYS} days is not downloaded (a place you just made always is)",
                )
            }
        }
        item { PaperSection("What gets downloaded") }
        item {
            SetCard {
                ToggleRow(
                    "A map for every place", prefs.autoPlaces, vm::setAutoPlaces, first = true,
                    hint = "Each place gets the map around it as soon as it is made, and again when it changes",
                )
                if (prefs.autoPlaces) ReachSlider("Around a place", prefs.placeReachKm, vm::setPlaceReach)
                ToggleRow(
                    "A map where you go", prefs.autoWanted, vm::setAutoWanted,
                    hint = "A reading outside every downloaded area asks for the map around it; with no connection it waits",
                )
                if (prefs.autoWanted) ReachSlider("Around where you went", prefs.wantedReachKm, vm::setWantedReach)
                ToggleRow(
                    "Use mobile data for map downloads", prefs.mobileData, vm::setMobileData,
                    hint = "Off means Wi-Fi only; downloads then wait for Wi-Fi",
                )
            }
        }
        item {
            val limit = styleLimit
            Text(
                (if (limit != null) limit.termsNote + " (the provider's rule, not the app's). " else "Your own style has no limit from the app. ") +
                    "Downloads go in this order: areas you chose, places, then where you went. One that stalls is tried again by itself a few hours later.",
                fontSize = 12.sp,
                color = paper.ink2,
            )
        }
        item { PaperButton("Download an area", { framing = true }, modifier = Modifier.fillMaxWidth()) }
        if (areas.isEmpty()) {
            item { Text("No areas yet.", fontSize = 13.sp, color = paper.ink2) }
        } else {
            items(areas, key = { it.id }) { a ->
                AreaRow(a, styles, paused = prefs.paused, onAgain = { vm.downloadAgain(a) }, onDelete = { vm.deleteArea(a) })
            }
        }
    }

    if (framing) {
        var start by remember { mutableStateOf<Pair<Double, Double>?>(null) }
        var ready by remember { mutableStateOf(false) }
        var help by remember { mutableStateOf<MapsViewModel.FrameHelp?>(null) }
        LaunchedEffect(Unit) {
            start = vm.startPoint()
            help = vm.frameHelp()
            ready = true
        }
        if (ready) {
            MapFrameDialog(
                start = start,
                average = average,
                freeBytes = vm.freeBytes(),
                limit = styleLimit,
                help = help,
                limitBytes = prefs.limitBytes,
                usedBytes = vm.usedBytes(areas),
                autoDelete = prefs.autoDelete,
                onDownload = { name, bounds, minZ, maxZ, done -> vm.addByHand(name, bounds, minZ, maxZ, done) },
                onDismiss = { framing = false },
            )
        }
    }

    if (adding) {
        AddStyleDialog(
            onAdd = { name, address, key -> vm.add(name, address, key) },
            onDismiss = { adding = false },
        )
    }
}

@Composable
private fun ReachSlider(label: String, km: Int, onChange: (Int) -> Unit) {
    val paper = LocalPaper.current
    Column(modifier = Modifier.fillMaxWidth().dashedTop(paper.line).padding(vertical = 8.dp)) {
        Text("$label: $km km each way", fontSize = 13.sp, color = paper.ink)
        Slider(
            value = km.toFloat(),
            onValueChange = { onChange(it.roundToInt()) },
            valueRange = 1f..25f,
            colors = SliderDefaults.colors(thumbColor = paper.ink, activeTrackColor = paper.ink, inactiveTrackColor = paper.line),
        )
    }
}

@Composable
private fun AreaRow(a: MapAreaEntity, styles: List<MapStyleEntity>, paused: Boolean, onAgain: () -> Unit, onDelete: () -> Unit) {
    val paper = LocalPaper.current
    val styleName = MapStyles.builtInById(a.styleId)?.name ?: styles.firstOrNull { it.id == a.styleId }?.name ?: "a style that was removed"
    PaperCard(modifier = Modifier.fillMaxWidth(), shadow = false) {
        Text(a.name, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = paper.ink)
        Text(styleName + " · " + AreaSource.label(a.source) + " · zoom " + a.minZoom + " to " + a.maxZoom, fontSize = 12.sp, color = paper.ink2)
        val waiting = a.state == AreaState.QUEUED || a.state == AreaState.DOWNLOADING
        Text(
            if (paused && waiting) "Paused" else OfflineRules.stateText(a.state, a.source, a.tiles, a.totalTiles, a.bytes, a.note),
            fontSize = 13.sp,
            color = if (a.state == AreaState.FAILED) paper.bad else paper.ink,
        )
        if (a.state == AreaState.DONE && a.source == AreaSource.HAND) Text("You chose this one: it is never deleted by itself", fontSize = 12.sp, color = paper.ink2)
        if (a.state == AreaState.DONE && a.doneMs > 0L) Text("Downloaded " + formatDateTime(a.doneMs), fontSize = 12.sp, color = paper.ink2)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PaperButton("Download again", onAgain, style = PaperButtonStyle.Ghost, small = true)
            if (a.state != AreaState.REMOVED) PaperButton("Delete area", onDelete, style = PaperButtonStyle.Ghost, small = true)
        }
    }
}

@Composable
private fun StyleRow(name: String, sub: String, inUse: Boolean, onUse: () -> Unit, onHide: (() -> Unit)?) {
    val paper = LocalPaper.current
    PaperCard(modifier = Modifier.fillMaxWidth(), shadow = false, onClick = onUse) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Column(modifier = Modifier.weight(1f)) {
                Text(name, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = paper.ink)
                Text(sub + if (inUse) " · in use" else "", fontSize = 12.sp, color = paper.ink2)
            }
            if (onHide != null) PaperButton("Hide", onHide, style = PaperButtonStyle.Ghost, small = true)
        }
    }
}

@Composable
private fun AddStyleDialog(onAdd: (String, String, String) -> String?, onDismiss: () -> Unit) {
    var name by remember { mutableStateOf("") }
    var address by remember { mutableStateOf("") }
    var key by remember { mutableStateOf("") }
    var problem by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add your own style") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Name") }, singleLine = true)
                OutlinedTextField(value = address, onValueChange = { address = it }, label = { Text("Style or tile address") })
                OutlinedTextField(value = key, onValueChange = { key = it }, label = { Text("Key (if the address has {key})") }, singleLine = true)
                problem?.let { Text(it, fontSize = 12.sp, color = LocalPaper.current.bad) }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                problem = onAdd(name, address, key)
                if (problem == null) onDismiss()
            }) { Text("Add") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}


/** The switch for Google's satellite map: off by default, and only offered when this build has a Google Maps key. */
@Composable
private fun GoogleMapSwitch() {
    val context = androidx.compose.ui.platform.LocalContext.current
    val paper = LocalPaper.current
    val available = remember { MapProvider.googleAvailable(context) }
    var on by remember { mutableStateOf(MapProvider.useGoogle(context)) }
    PaperCard(modifier = Modifier.fillMaxWidth(), shadow = false) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (available) {
                PaperPill(if (on) "Google satellite: on" else "Google satellite: off", on, { on = !on; MapProvider.setGoogle(context, on) })
                Text(
                    "Draws maps with Google's satellite view and place names, like the Google Maps app. It is used for drawing the area of a place, the replay, " +
                        "the live map, the trips and the path maps. Off keeps the built-in map. When on, Google gets the usual map requests " +
                        "(which area you look at) and the key of this app. Takes effect the next time a map opens.",
                    fontSize = 12.sp,
                    color = paper.ink2,
                )
            } else {
                Text(
                    "This build has no Google Maps key, so only the built-in map is available. Add the key as a GitHub secret named MAPS_API_KEY and build again.",
                    fontSize = 12.sp,
                    color = paper.ink2,
                )
            }
        }
    }
}

@Composable
private fun GooglePlacesSwitch() {
    val context = androidx.compose.ui.platform.LocalContext.current
    val paper = LocalPaper.current
    val available = remember { MapProvider.googleAvailable(context) }
    var on by remember { mutableStateOf(MapProvider.googlePlaces(context)) }
    var note by remember { mutableStateOf(MapProvider.placesNote(context)) }
    PaperCard(modifier = Modifier.fillMaxWidth(), shadow = false) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (available) {
                PaperPill(
                    if (on) "Google place names: on" else "Google place names: off", on,
                    {
                        on = !on
                        MapProvider.setGooglePlaces(context, on)
                        // Names found before came from the other source; look the spots up again.
                        com.lifetracker.app.data.PlacesSettings(context).clearSuggestions()
                        note = ""
                    },
                )
                Text(
                    "When you have not named a stop, the app suggests names. With this on, the businesses and landmarks Google knows within 100 m come first " +
                        "(shops, cafes, clinics, stations), then the OpenStreetMap ones, then the street address. Google gets the coordinates of that stop and this " +
                        "app's key, once per stop, and nothing else. It needs \"Places API (New)\" enabled on the Google Cloud project, and added to the key's " +
                        "API restrictions if the key is limited. Google gives a free amount each month and bills a lookup after that. Off by default.",
                    fontSize = 12.sp,
                    color = paper.ink2,
                )
                if (on && note.isNotEmpty()) Text(note, fontSize = 12.sp, color = paper.ink)
            } else {
                Text(
                    "This build has no Google key, so names come from OpenStreetMap only.",
                    fontSize = 12.sp,
                    color = paper.ink2,
                )
            }
        }
    }
}

@Composable
private fun Replay3dSwitch() {
    val context = androidx.compose.ui.platform.LocalContext.current
    val paper = LocalPaper.current
    val available = remember { MapProvider.googleAvailable(context) }
    var engine by remember { mutableStateOf(MapProvider.replay3dEngine(context)) }
    fun choose(e: String) { engine = e; MapProvider.setReplay3dEngine(context, e) }
    PaperCard(modifier = Modifier.fillMaxWidth(), shadow = false) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                "The \"3D\" button on the replay tilts the map and turns it the way you were going, with the path drawn as you go, the distance " +
                    "counted big and a speed graph along the bottom.",
                fontSize = 12.sp,
                color = paper.ink2,
            )
            if (available) {
                PaperPill("Flyover on Google's map (dark or satellite)", engine == MapProvider.ENGINE_FLYOVER, { choose(MapProvider.ENGINE_FLYOVER) })
            }
            PaperPill("Free terrain map (web, no account)", engine == MapProvider.ENGINE_WEB || (!available && engine != MapProvider.ENGINE_WEB), { choose(MapProvider.ENGINE_WEB) })
            if (available) {
                PaperPill("Google 3D terrain (needs billing)", engine == MapProvider.ENGINE_GOOGLE_3D, { choose(MapProvider.ENGINE_GOOGLE_3D) })
                Text(
                    "The flyover uses the same Google map as the rest of the app, so it needs \"Google satellite map\" switched on above and nothing else. " +
                        "Google 3D terrain needs \"Maps 3D SDK for Android\" enabled on a Google Cloud project with a billing account. The free terrain map " +
                        "uses AWS terrain and Esri pictures; those servers learn which area you look at, nothing else. Takes effect the next time the replay opens.",
                    fontSize = 12.sp,
                    color = paper.ink2,
                )
            }
        }
    }
}
