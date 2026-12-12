package com.mantra.kmap

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.horizontalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val Ink = Color(0xFFF2F2F2)
private val Dim = Color(0xFFA0A4AE)
private val Panel = Color(0xEE111317)
private val Line = Color(0xFF2A2E36)
private val Amber = Color(0xFFFFC94D)
private val Rec = Color(0xFFFF3B30)

private enum class Sheet { NONE, MAPS, WALKS, SETTINGS }

@Composable
fun Screen(a: MainActivity) {
    MaterialTheme(colorScheme = darkColorScheme()) {
        var sheet by remember { mutableStateOf(Sheet.NONE) }
        val fix by Trail.fix.collectAsState()
        val recordingSince by Trail.recordingSince.collectAsState()
        val paused by Trail.paused.collectAsState()
        val stats by Trail.stats.collectAsState()
        val land = a.land.value

        var topEdge by remember { androidx.compose.runtime.mutableFloatStateOf(0f) }
        var bottomEdge by remember { androidx.compose.runtime.mutableFloatStateOf(0f) }
        var rootH by remember { androidx.compose.runtime.mutableFloatStateOf(0f) }
        var rootW by remember { androidx.compose.runtime.mutableFloatStateOf(0f) }
        var leftEdge by remember { androidx.compose.runtime.mutableFloatStateOf(0f) }
        var rightEdge by remember { androidx.compose.runtime.mutableFloatStateOf(0f) }
        androidx.compose.runtime.LaunchedEffect(topEdge, bottomEdge, rootH, leftEdge, rightEdge, rootW) {
            if (rootH > 0f && rootW > 0f && bottomEdge > topEdge && rightEdge > leftEdge)
                a.setFocus(((leftEdge + rightEdge) / 2f - rootW / 2f) / (rootW / 2f), ((topEdge + bottomEdge) / 2f - rootH / 2f) / (rootH / 2f))
        }
        Box(Modifier.fillMaxSize().background(Color.Black).onGloballyPositioned { rootH = it.size.height.toFloat(); rootW = it.size.width.toFloat() }) {
            a.canvas?.let { c -> AndroidView(factory = { c.view }, modifier = Modifier.fillMaxSize()) }

            Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).padding(12.dp)) {
                val standing = LandMath.standing(land, fix)
                Row(Modifier.onGloballyPositioned { val b = it.boundsInRoot(); topEdge = b.bottom; leftEdge = b.left; rightEdge = b.right }, verticalAlignment = Alignment.CenterVertically) {
                    Banner(land, standing, Modifier.weight(1f))
                    Spacer(Modifier.width(6.dp))
                    VersionChip(a)
                    Spacer(Modifier.width(6.dp))
                    TopKey("⚙") { sheet = if (sheet == Sheet.SETTINGS) Sheet.NONE else Sheet.SETTINGS }
                }
                a.tapped.value?.let { p ->
                    val has = a.owners.intValue > 0 && Owners.of(p.number) != null
                    ParcelCard(land, p, if (has) ({ a.ownerOf.value = p.number }) else null,
                        if (has) ({ k: Docs.Kind -> a.docRef.value = null; a.docOpen.value = k to p.number }) else null) { a.tapped.value = null }
                }
                if (a.tappedNone.value) {
                    Card { Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("No parcel of the map here", color = Ink, modifier = Modifier.weight(1f))
                        Small("Close") { a.tappedNone.value = false }
                    } }
                }
                a.note.value?.let { Card { Text(it, color = Ink, fontSize = 14.sp) } }
                a.download.value?.let { Card { Text(it, color = Amber, fontSize = 13.sp) } }
                a.mapNote.value?.let { Card { Text(it, color = Amber, fontSize = 13.sp) } }

                Spacer(Modifier.weight(1f))
                if (recordingSince != null) Spacer(Modifier.height(8.dp))

                Column(Modifier.onGloballyPositioned { bottomEdge = it.boundsInRoot().top }) {
                if (recordingSince != null) {
                    Card(top = 0.dp) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(10.dp).clip(CircleShape).background(if (paused) Amber else Rec))
                            Spacer(Modifier.width(8.dp))
                            Text(
                                (if (paused) "Paused · " else "Recording · ") +
                                    "${Geo.formatDistance(stats.distanceM)} · ${Geo.formatDuration(stats.durationMs)}" +
                                    motion(fix, a.feet.value),
                                color = Ink, fontSize = 15.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f),
                            )
                            Small(if (paused) "Go on" else "Pause") { a.pauseOrResume() }
                            Small("Stop") { a.stopRecording() }
                        }
                    }
                }
                if (a.statusOn.value) StatusLine(a, fix)
                Attribution(a)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Key("Maps", Modifier.weight(1f)) { sheet = if (sheet == Sheet.MAPS) Sheet.NONE else Sheet.MAPS }
                    MyLocation(a.onMe.value, a.locked.value, onLong = { a.setLocked(!a.locked.value) }) { a.centreOnMe() }
                    Key("Land", Modifier.weight(1f)) { a.goToLand() }
                    if (recordingSince == null) Key("● Record", Modifier.weight(1.3f), colour = Rec) { a.startRecording() }
                    Key("Walks", Modifier.weight(1f)) { sheet = if (sheet == Sheet.WALKS) Sheet.NONE else Sheet.WALKS }
                }
                }
            }
            Column(Modifier.align(Alignment.CenterEnd).windowInsetsPadding(WindowInsets.safeDrawing).padding(end = 12.dp)) {
                Round("+") { a.canvas?.zoomIn() }
                Spacer(Modifier.height(8.dp))
                Round("−") { a.canvas?.zoomOut() }
                Spacer(Modifier.height(8.dp))
                Round("N") { a.canvas?.northUp() }
            }

            BackHandler(enabled = sheet != Sheet.NONE && !a.photoOpen.value) { sheet = Sheet.NONE }
            when (sheet) {
                Sheet.MAPS -> SheetFrame("Maps", a, onClose = { sheet = Sheet.NONE }, onSettings = { sheet = Sheet.SETTINGS }) { MapsSheet(a) { sheet = Sheet.SETTINGS } }
                Sheet.WALKS -> SheetFrame("Walks", a, onClose = { sheet = Sheet.NONE }, onSettings = { sheet = Sheet.SETTINGS }) { WalksSheet(a) { sheet = Sheet.NONE } }
                Sheet.SETTINGS -> SheetFrame("Settings", a, onClose = { sheet = Sheet.NONE }, onSettings = null) { SettingsSheet(a) }
                Sheet.NONE -> Unit
            }
            a.ownerOf.value?.let { n -> Owners.of(n)?.let { s ->
                BackHandler { a.ownerOf.value = null }
                SheetFrame("Owners · $n", a, onClose = { a.ownerOf.value = null }, onSettings = null) { OwnerSheetView(s) }
            } }
            a.docOpen.value?.let { (kind, n) -> Owners.of(n)?.let { s -> DocOverlay(a, kind, s) } }
            a.finishedWalk.value?.let { f -> NameWalk(a, f) }
            if (a.photoOpen.value) PhotoView(a)
        }
    }
}

@Composable
private fun Banner(land: Land, s: Standing, modifier: Modifier = Modifier) {
    val cls = s.parcel?.cls.orEmpty()
    val bg = when {
        s.kind == Standing.Kind.ON_PARTNER && cls == "B" -> Color(0xEE4A1670)
        s.kind == Standing.Kind.ON_PARTNER -> Color(0xEE10501A)
        else -> Panel
    }
    val edge = when {
        s.kind == Standing.Kind.ON_PARTNER && cls == "B" -> Color(0xFFC04DFF)
        s.kind == Standing.Kind.ON_PARTNER -> Color(0xFF39FF14)
        else -> Line
    }
    Box(
        modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(bg)
            .border(1.5.dp, edge, RoundedCornerShape(14.dp)).padding(horizontal = 14.dp, vertical = 10.dp),
    ) {
        Text(LandMath.sentence(land, s), color = Ink, fontSize = 16.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun VersionChip(a: MainActivity) {
    val now = BuildConfig.VERSION_NAME
    val newer = AppUpdater.newer.longValue
    val busy = AppUpdater.progress.value
    val known = newer > (now.toLongOrNull() ?: 0L)
    Row(
        Modifier.height(42.dp).clip(RoundedCornerShape(12.dp)).background(Panel)
            .border(1.dp, if (known) Amber else Line, RoundedCornerShape(12.dp))
            .clickable { AppUpdater.checkNow(a) }.padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(busy ?: "V$now", color = if (busy != null || known) Amber else Ink, fontSize = 13.sp, fontWeight = FontWeight.Bold)
        if (known && busy == null) {
            Spacer(Modifier.width(5.dp))
            Box(Modifier.size(8.dp).clip(CircleShape).background(Amber))
        }
    }
}

@Composable
private fun TopKey(text: String, onClick: () -> Unit) {
    Box(
        Modifier.size(42.dp).clip(RoundedCornerShape(12.dp)).background(Panel).border(1.dp, Line, RoundedCornerShape(12.dp))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Text(text, color = Ink, fontSize = 20.sp) }
}

@Composable
private fun ParcelCard(land: Land, p: Parcel, onOwners: (() -> Unit)?, onDoc: ((Docs.Kind) -> Unit)?, onClose: () -> Unit) {
    Card { Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Parcel ${p.number}", color = Ink, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                val what = when {
                    !p.partner -> "Not partner land"
                    p.claim -> "${land.label(p.cls)} · family claim, to be settled"
                    p.whole -> land.label(p.cls)
                    else -> "${land.label(p.cls)} · a share"
                }
                Text("$what · ${p.areaM2} m²" + if (land.camp?.parcel == p.number) " · camping week" else "", color = Dim, fontSize = 13.sp)
            }
            onOwners?.let { Small("Owners", it) }
            Small("Close", onClose)
        }
        onDoc?.let { open ->
            Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Small("PL · Posjedovni list") { open(Docs.Kind.PL) }
                Small("ZK · Vlasnički list") { open(Docs.Kind.ZK) }
            }
        }
    } }
}

@Composable
private fun Attribution(a: MainActivity) {
    val base = Sources.byId(a.baseId.value)
    val parts = listOfNotNull(base?.attribution?.takeIf { it.isNotEmpty() }) +
        listOf("photo", "cadastre", "lines", "seamarks").filter { a.overlayOn(it) && a.available(it) }
            .mapNotNull { id -> (if (id == "photo") a.land.value.photoCredit else Sources.byId(id)?.attribution)?.takeIf { s -> s.isNotEmpty() } }
    if (parts.isNotEmpty()) {
        Text(
            parts.distinct().joinToString(" · "), color = Color(0xCCFFFFFF), fontSize = 10.sp, maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(bottom = 6.dp).clip(RoundedCornerShape(6.dp)).background(Color(0x88000000))
                .padding(horizontal = 6.dp, vertical = 2.dp),
        )
    }
}

@Composable
private fun SheetFrame(title: String, a: MainActivity, onClose: () -> Unit, onSettings: (() -> Unit)?, body: @Composable () -> Unit) {
    Box(Modifier.fillMaxSize().background(Color(0x66000000)).clickable(onClick = onClose)) {
        Column(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().heightIn(max = 620.dp)
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .clip(RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp)).background(Color(0xFF0E1014))
                .pointerInput(Unit) { detectTapGestures { } }.padding(16.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(title, color = Ink, fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                Text("V${BuildConfig.VERSION_NAME}", color = Dim, fontSize = 13.sp, modifier = Modifier.clickable { AppUpdater.checkNow(a) }.padding(8.dp))
                onSettings?.let { Small("Settings", it) }
                Small("Close", onClose)
            }
            Column(Modifier.verticalScroll(rememberScrollState())) { body() }
        }
    }
}

@Composable
private fun MapsSheet(a: MainActivity, openSettings: () -> Unit) {
    val land = a.land.value
    @Suppress("UNUSED_VARIABLE") val t = a.tick.intValue
    Head("On the map")
    Toggle("Partner land (laser)", "${land.label("A")} green · ${land.label("B")} purple · dashed = a share", a.overlayOn("laser")) { a.setOverlay("laser", it) }
    Toggle("Parcel lines and numbers", "Cadastral parcels round the land (DGU)", a.overlayOn("lines")) { a.setOverlay("lines", it) }
    Toggle("Camping, August 2027", land.camp?.let { "${it.parcel}: ${it.note}" } ?: "", a.overlayOn("camp")) { a.setOverlay("camp", it) }
    Toggle("Village plan v2 (a vision)", "Rings, pyramid, temples, houses, bunje, Long Table, Sound Temple, granary. Nothing is built.", a.overlayOn("plan")) { a.setOverlay("plan", it) }
    if (a.available("photo")) Toggle(land.photoTitle, land.photoNote, a.overlayOn("photo")) { a.setOverlay("photo", it) }
    if (land.photoFile.isNotEmpty()) Action(land.photoTitle, land.photoNote) { a.photoOpen.value = true }
    Toggle("State cadastre (online)", "The state's parcel layer anywhere in Croatia", a.overlayOn("cadastre")) { a.setOverlay("cadastre", it) }
    Toggle("Sea marks (OpenSeaMap)", "Buoys, lights, harbours. Online only.", a.overlayOn("seamarks")) { a.setOverlay("seamarks", it) }

    Head("Base map")
    val now = Sources.byId(a.baseId.value)?.name.orEmpty()
    Action("$now · ${if (a.baseManual.value) "chosen by hand" else "Automatic"}", "Change it in Settings") { openSettings() }

    Head("Offline")
    val base = Sources.byId(a.baseId.value)
    if (base != null && base.keep) {
        Action("Download this area · ${base.name}", "What is on the screen, this zoom and two closer. Kept: ${mb(Tiles.keptBytes(a, base.id))}") { a.downloadArea(base) }
    } else {
        Text("The land and the village are packed in the app (DGU aerial, HOK, TK25, parcels, laser, plan). " +
            "The chosen map ${base?.let { "(" + it.name + ") " } ?: ""}cannot be kept on the phone by its terms.", color = Dim, fontSize = 13.sp,
            modifier = Modifier.padding(vertical = 6.dp))
    }
    Action(
        if (MapDownload.isPresent(a)) "Offline map of Croatia: on the phone (${mb(MapDownload.sizeOnDisk(a))})" else "Download the offline map of Croatia (${OfflineMap.LABEL})",
        "OpenStreetMap data for every road and path, no signal needed afterwards",
    ) { if (!MapDownload.isPresent(a)) a.downloadCroatia() }
    Action("Kept map data", "What is on the phone, and clearing it: in Settings") { openSettings() }

    Head("Google Earth")
    Action("Open in Google Earth", "The partner land, the plan, the camp and the shown walks as a KML file") { a.openInEarth() }
    Action("Save or send the KML file", "") { a.shareKml() }
}

@Composable
private fun SettingsSheet(a: MainActivity) {
    @Suppress("UNUSED_VARIABLE") val t = a.tick.intValue
    Head("Base map")
    val now = Sources.byId(a.baseId.value)?.name.orEmpty()
    Pick("Automatic", "the packed aerial on the land, the state aerial online elsewhere, OpenStreetMap outside Croatia",
        if (!a.baseManual.value) "Now: $now" else "", !a.baseManual.value) { a.chooseAutomatic() }
    Sources.BASES.forEach { s ->
        val chosen = a.baseManual.value && a.baseId.value == s.id
        val extra = when {
            s.needsKey && !a.hasKey.value -> " · needs your Google key"
            s.kind == Source.Kind.VECTOR_FILE && !MapDownload.isPresent(a) -> " · not downloaded yet"
            else -> ""
        }
        Pick(s.name, s.offlineWord + extra, s.note, chosen) { a.chooseBase(s) }
    }

    Head("Position line")
    Toggle("Position line", "Over the keys: where you are, how high above the sea, how sure. Tap it for another way of " +
        "writing the place, hold it to copy.", a.statusOn.value) { a.setStatusOn(it) }
    Pick("Metres", "heights and accuracy in m", "", !a.feet.value) { a.setFeet(false) }
    Pick("Feet", "heights and accuracy in ft", "", a.feet.value) { a.setFeet(true) }
    Pick("Coordinates: decimal degrees", "WGS84, as GPS and Google write them", "", a.coordFormat.value == Coords.Format.DECIMAL) { a.setFormat(Coords.Format.DECIMAL) }
    Pick("Coordinates: degrees, minutes, seconds", "WGS84", "", a.coordFormat.value == Coords.Format.DMS) { a.setFormat(Coords.Format.DMS) }
    Pick("Coordinates: HTRS96/TM", "the Croatian grid, east and north in metres (as the cadastre)", "", a.coordFormat.value == Coords.Format.HTRS) { a.setFormat(Coords.Format.HTRS) }

    Head("Walk recording")
    Text("The location button (the crosshair beside Maps): a tap puts you in the middle of the map once. A long press locks the map on you: you stay in the middle and " +
        "the map moves under you; a drag with a finger, a tap or another long press on the button releases it.",
        color = Dim, fontSize = 13.sp, modifier = Modifier.padding(vertical = 4.dp))
    Toggle("Start locked when recording", "A walk starts with the map locked on you", a.lockOnRecord.value) { a.setLockOnRecord(it) }
    Pick("Locked map: north up", "north is always at the top", "", !a.headingUp.value) { a.setHeadingUp(false) }
    Pick("Locked map: heading up", "the map turns with your direction of travel while you move", "", a.headingUp.value) { a.setHeadingUp(true) }
    Toggle("Keep the screen on while locked", "Off by default. The screen is the largest drain on the battery: often 10 to 20 % " +
        "an hour at middle brightness, more in sun.", a.screenOnLocked.value) { a.setScreenOnLocked(it) }
    listOf(20.0 to "strict: fewer points under trees", 50.0 to "the usual", 100.0 to "loose: more points, more wobble").forEach { (m, w) ->
        Pick("Leave out points worse than ${m.toInt()} m", w, "", a.maxAcc.doubleValue == m) { a.setMaxAcc(m) }
    }

    Head("Kept map data")
    Text("Maps kept on this phone for no signal. The land and the village are packed in the app and stay.",
        color = Dim, fontSize = 13.sp, modifier = Modifier.padding(vertical = 4.dp))
    val kept = Sources.ALL.filter { it.keep }.map { it to Tiles.keptBytes(a, it.id) }.filter { it.second > 0 }
    kept.forEach { (s, b) -> Action("${s.name}: ${mb(b)}", "Tap to clear it") { Tiles.forget(a, s.id); a.tick.intValue++ } }
    if (MapDownload.isPresent(a)) Action("Offline map of Croatia: ${mb(MapDownload.sizeOnDisk(a))}", "Tap to delete it; it can be downloaded again from Maps") { a.deleteCroatia() }
    if (kept.isEmpty() && !MapDownload.isPresent(a)) Text("Nothing kept yet.", color = Dim, fontSize = 13.sp, modifier = Modifier.padding(vertical = 4.dp))
    if (kept.size > 1) Action("Clear all kept tiles (${mb(kept.sumOf { it.second })})", "") { a.forgetAllKept() }

    Head("Owner sheets (private)")
    if (a.owners.intValue > 0) {
        Text("Kept on this phone: ${a.owners.intValue} parcels, read ${Owners.read}. Tap a parcel on the map, then Owners.",
            color = Dim, fontSize = 13.sp, modifier = Modifier.padding(vertical = 4.dp))
        Action("Pick a newer documents pack or owner file", "A new pack replaces the old one whole") { a.pickOwners() }
        Action("Remove the owner sheets and documents from this phone", "") { a.forgetOwners() }
    } else {
        Action("Owner sheets: pick the private documents pack", "Not in the app. The file stays in the app's own storage, like the Google key.") { a.pickOwners() }
    }

    Head("Google")
    Action(if (a.hasKey.value) "Google key: kept on this phone · pick another file" else "Google key: pick the text file with it",
        "Online only. Your own key, never in the app. Map and terrain work in the EU; satellite does not.") { a.pickKey() }

    About(a)
}

private fun mb(b: Long): String = if (b < 1_000_000) "${b / 1000} kB" else "${b / 1_000_000} MB"

@Composable
private fun WalksSheet(a: MainActivity, close: () -> Unit) {
    val list = a.walks.value
    if (list.isEmpty()) {
        Text("No walks yet. Press Record, walk, press Stop: the walk is kept here.", color = Dim, fontSize = 14.sp, modifier = Modifier.padding(vertical = 12.dp))
    }
    var open by remember { mutableStateOf<String?>(null) }
    var renaming by remember { mutableStateOf<Tracks.TrackFile?>(null) }
    var deleting by remember { mutableStateOf<Tracks.TrackFile?>(null) }
    list.forEach { t ->
        val pts = remember(t.file.absolutePath, t.modifiedMs) { a.pointsOf(t) }
        val st = remember(pts) { TrackMath.stats(pts) }
        val shown = t.file.name !in a.hidden.value
        Column(Modifier.fillMaxWidth().padding(vertical = 4.dp).clip(RoundedCornerShape(10.dp)).background(Color(0xFF171A20))
            .clickable { open = if (open == t.file.name) null else t.file.name }.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(t.name, color = Ink, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                    Text("${Geo.formatDistance(st.distanceM)} · ${Geo.formatDuration(st.durationMs)} · ${day(t.modifiedMs)}", color = Dim, fontSize = 13.sp)
                }
                Switch(checked = shown, onCheckedChange = { a.setWalkShown(t, it) }, colors = SwitchDefaults.colors(checkedTrackColor = Color(0xFF2E7D32)))
            }
            if (open == t.file.name) {
                val land = a.land.value
                val crossed = remember(pts, land) { LandMath.crossed(land, pts) }
                Text(LandMath.crossedSummary(land, crossed), color = Ink, fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp))
                heights(st, a.feet.value)?.let { Text(it, color = Ink, fontSize = 13.sp) }
                if (crossed.isNotEmpty()) {
                    Text(crossed.joinToString(", ") { c -> c.number + when (c.cls) { "A" -> " (green)"; "B" -> " (purple)"; "AB" -> " (both)"; else -> "" } },
                        color = Dim, fontSize = 12.sp)
                }
                Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Small("Show") { a.showWalk(t); close() }
                    Small("Rename") { renaming = t }
                    Small("GPX") { a.shareWalk(t) }
                    Small("Delete") { deleting = t }
                }
            }
        }
    }
    renaming?.let { t ->
        var name by remember(t.file.name) { mutableStateOf(if (Tracks.isDefaultName(t.name)) "" else t.name) }
        AlertDialog(
            onDismissRequest = { renaming = null },
            title = { Text("Rename the walk") },
            text = { OutlinedTextField(value = name, onValueChange = { name = it }, singleLine = true, placeholder = { Text(t.name) }) },
            confirmButton = { TextButton(onClick = { if (name.isNotBlank()) a.renameWalk(t, name); renaming = null }) { Text("Rename") } },
            dismissButton = { TextButton(onClick = { renaming = null }) { Text("Cancel") } },
        )
    }
    deleting?.let { t ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("Delete ${t.name}?") },
            text = { Text("The walk is gone from this phone. Export it as GPX first if you want to keep it.") },
            confirmButton = { TextButton(onClick = { a.deleteWalk(t); deleting = null }) { Text("Delete") } },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("Keep") } },
        )
    }
}

@Composable
private fun NameWalk(a: MainActivity, f: java.io.File) {
    var name by remember(f.name) { mutableStateOf("") }
    val t = a.walks.value.firstOrNull { it.file.name == f.name }
    AlertDialog(
        onDismissRequest = { a.finishedWalk.value = null },
        title = { Text("Walk saved") },
        text = {
            Column {
                t?.let { w ->
                    val pts = a.pointsOf(w)
                    val st = TrackMath.stats(pts)
                    Text("${Geo.formatDistance(st.distanceM)} · ${Geo.formatDuration(st.durationMs)}")
                    Text(LandMath.crossedSummary(a.land.value, LandMath.crossed(a.land.value, pts)), fontSize = 13.sp)
                    heights(st, a.feet.value)?.let { Text(it, fontSize = 13.sp) }
                }
                OutlinedTextField(value = name, onValueChange = { name = it }, singleLine = true,
                    placeholder = { Text(Tracks.displayName(f.name)) }, modifier = Modifier.padding(top = 8.dp))
            }
        },
        confirmButton = {
            TextButton(onClick = {
                if (name.isNotBlank() && t != null) a.renameWalk(t, name)
                a.finishedWalk.value = null
            }) { Text(if (name.isBlank()) "Keep the name" else "Save the name") }
        },
    )
}

@Composable
private fun OwnerSheetView(s: OwnerSheet) {
    Text("k.o. ${s.ko} · ${s.area} m²" + (if (s.inPlan.isNotEmpty() && s.inPlan != s.area) " (${s.inPlan} m² in the plan)" else "") +
        (if (s.address.isNotEmpty()) " · ${s.address}" else ""), color = Ink, fontSize = 14.sp, modifier = Modifier.padding(vertical = 4.dp))
    s.uses.forEach { (u, m) -> Text("Use: $u · $m m²", color = Dim, fontSize = 13.sp) }
    Text("Data of ${s.read} · names as the register writes them: SURNAME First name, father's name; R. = born; POK. = son or daughter of the late",
        color = Dim, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp))

    Head("PL · Cadastre, use: possession sheet ${s.sheet.ifEmpty { "–" }} (${s.holders.size})")
    if (s.holders.isEmpty()) Text("No holder in the source.", color = Dim, fontSize = 13.sp)
    s.holders.forEachIndexed { i, h ->
        Column(Modifier.fillMaxWidth().padding(vertical = 3.dp).clip(RoundedCornerShape(10.dp)).background(Color(0xFF171A20)).padding(10.dp)) {
            Text("${i + 1}. ${h.name}", color = Ink, fontSize = 15.sp, fontWeight = FontWeight.Bold)
            if (h.surnameOnly) Text("First name not in the source", color = Amber, fontSize = 12.sp)
            Text(listOf(h.share.ifEmpty { "share not given" } + (if (h.pct.isNotEmpty()) " (${h.pct})" else ""), h.kind)
                .joinToString(" · "), color = Dim, fontSize = 13.sp)
            if (h.place.isNotEmpty()) Text(h.place + if (h.abroad) " · abroad" else "", color = Dim, fontSize = 13.sp)
        }
    }
    s.register.forEach { r ->
        Head("ZK · Land register, ownership: ${r.book} uložak ${r.unit} (${r.entries.size})")
        r.entries.forEach { e ->
            Text((if (e.share.isNotEmpty()) "${e.share} (${e.pct}) · " else "") + e.name +
                (if (e.entry.isNotEmpty()) " · ${e.entry}" else "") + (if (e.surnameOnly) " · first name not in the source" else ""),
                color = Ink, fontSize = 13.sp, modifier = Modifier.padding(vertical = 2.dp))
        }
    }
    Text(if (s.encumbrance > 0) "Encumbrances: ${s.encumbrance} entr${if (s.encumbrance == 1) "y" else "ies"} on the C sheet of the land register (not read in detail)."
         else "Encumbrances: none on the C sheet of the land register.", color = Dim, fontSize = 13.sp, modifier = Modifier.padding(vertical = 6.dp))
}

@Composable
private fun DocOverlay(a: MainActivity, kind: Docs.Kind, s: OwnerSheet) {
    val refs = remember(s, kind) { Docs.of(s, kind) }
    val ref = a.docRef.value ?: refs.singleOrNull()
    val word = if (kind == Docs.Kind.PL) "PL · Posjedovni list" else "ZK · Vlasnički list"
    if (ref != null) { DocView(a, ref, s, onClose = { if (refs.size > 1 && a.docRef.value != null) a.docRef.value = null else a.docOpen.value = null }); return }
    BackHandler { a.docOpen.value = null }
    SheetFrame("$word · ${s.parcel}", a, onClose = { a.docOpen.value = null }, onSettings = null) {
        if (refs.isEmpty()) Text("Our data has no ${word.lowercase()} for this parcel.", color = Dim, fontSize = 14.sp, modifier = Modifier.padding(vertical = 8.dp))
        refs.forEach { r ->
            val held = Docs.held(a, r, s.ko)
            Action(r.label, if (held is Docs.Held.Original) "Official extract of ${held.date}" else "Prepared from our data") { a.docRef.value = r }
        }
    }
}

@Composable
private fun DocView(a: MainActivity, r: Docs.Ref, s: OwnerSheet, onClose: () -> Unit) {
    @Suppress("UNUSED_VARIABLE") val t = a.docsTick.intValue
    val held = remember(r, a.docsTick.intValue) { Docs.held(a, r, s.ko) }
    BackHandler(onBack = onClose)
    val width = a.resources.displayMetrics.widthPixels
    Column(Modifier.fillMaxSize().background(Color(0xFF0E1014)).windowInsetsPadding(WindowInsets.safeDrawing)) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(if (r.kind == Docs.Kind.PL) "PL · Posjedovni list (korištenje)" else "ZK · Vlasnički list (vlasništvo)", color = Ink, fontSize = 19.sp,
                    fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                Small("Close", onClose)
            }
            when (held) {
                is Docs.Held.Original -> {
                    Text(held.title, color = Ink, fontSize = 13.sp)
                    Text(if (held.imported) "Official extract, downloaded and imported ${held.date}, not updated since"
                         else "Official extract of ${held.date}, not updated since", color = Amber, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                }
                is Docs.Held.Prepared -> {
                    Text("${r.label} · k.o. ${s.ko}", color = Ink, fontSize = 13.sp)
                    Text("Prepared from our data of ${held.data?.optString("read")?.ifEmpty { null } ?: Docs.read}, NOT the official document",
                        color = Color(0xFFFF8A65), fontSize = 13.sp, fontWeight = FontWeight.Bold)
                }
            }
            Row(Modifier.padding(top = 6.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (held is Docs.Held.Original) Small("Share / open with") { a.sharePdf(held.file, "${r.label} ${held.date}") }
                Small("Get the official one") { a.openPortal(r, s) }
                Small(if (held is Docs.Held.Original && held.imported) "Import a newer PDF" else "Import PDF") { a.importPdf(r) }
            }
        }
        when (held) {
            is Docs.Held.Original -> {
                val pages = remember(held.file.path, held.file.lastModified()) { Docs.pages(held.file, width) }
                var scale by remember { mutableStateOf(1f) }
                var offset by remember { mutableStateOf(androidx.compose.ui.geometry.Offset.Zero) }
                Box(Modifier.fillMaxSize().clip(RoundedCornerShape(0.dp)).background(Color(0xFF2A2E36))
                    .pointerInput(Unit) {
                        detectTransformGestures { _, pan, zoom, _ ->
                            scale = (scale * zoom).coerceIn(1f, 6f)
                            offset = if (scale == 1f) androidx.compose.ui.geometry.Offset.Zero else offset + pan
                        }
                    }) {
                    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                        .graphicsLayer(scaleX = scale, scaleY = scale, translationX = offset.x, translationY = offset.y)) {
                        if (pages.isEmpty()) Text("The PDF could not be shown here; use Share / open with.", color = Ink, modifier = Modifier.padding(16.dp))
                        pages.forEach { b ->
                            androidx.compose.foundation.Image(b.asImageBitmap(), contentDescription = r.label,
                                modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp))
                        }
                    }
                }
            }
            is Docs.Held.Prepared -> Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).background(Color(0xFFF7F5EF)).padding(14.dp)) {
                val d = held.data
                if (d == null) Text("Our data does not hold this document.", color = Color.Black, fontSize = 14.sp)
                else if (r.kind == Docs.Kind.PL) PreparedPl(d, s) else PreparedZk(d, s)
            }
        }
    }
}

private val Paper = Color(0xFF1B1B1B)

@Composable
private fun DocHead(text: String) = Text(text, color = Paper, fontSize = 14.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 12.dp, bottom = 4.dp))

@Composable
private fun DocLine(text: String, bold: Boolean = false) = Text(text, color = Paper, fontSize = 13.sp,
    fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal, modifier = Modifier.padding(vertical = 2.dp))

@Composable
private fun PreparedPl(d: org.json.JSONObject, s: OwnerSheet) {
    Text("PRIJEPIS IZ NAŠIH PODATAKA, NIJE SLUŽBENI IZVADAK", color = Color(0xFFB3261E), fontSize = 12.sp, fontWeight = FontWeight.Bold)
    DocHead("PL · POSJEDOVNI LIST broj ${d.optString("number")}")
    DocLine("Katastarska općina: ${d.optString("ko").ifEmpty { s.ko }}")
    DocHead("Posjednici")
    val hs = d.optJSONArray("holders")
    for (i in 0 until (hs?.length() ?: 0)) {
        val h = hs!!.getJSONObject(i)
        DocLine("${i + 1}. ${h.optString("name")}", bold = true)
        DocLine("    udio ${h.optString("share").ifEmpty { "–" }} · ${h.optString("address")}")
    }
    DocHead("Katastarske čestice")
    val ps = d.optJSONArray("parcels")
    var sum = 0
    for (i in 0 until (ps?.length() ?: 0)) {
        val p = ps!!.getJSONObject(i)
        sum += p.optString("area").toIntOrNull() ?: 0
        DocLine("k.č. ${p.optString("number")} · ${p.optString("address")} · ${p.optString("use")} · ${p.optString("area")} m²")
    }
    DocLine("Ukupno: $sum m² (čestice ovog lista u našim podacima)", bold = true)
}

@Composable
private fun PreparedZk(d: org.json.JSONObject, s: OwnerSheet) {
    Text("PRIJEPIS IZ NAŠIH PODATAKA, NIJE SLUŽBENI IZVADAK", color = Color(0xFFB3261E), fontSize = 12.sp, fontWeight = FontWeight.Bold)
    DocHead("ZK · ZEMLJIŠNOKNJIŽNI ULOŽAK broj ${d.optString("unit")}")
    DocLine("Katastarska općina: ${d.optString("book").ifEmpty { s.ko }}")
    if (d.optString("court").isNotEmpty()) DocLine("Sud: ${d.optString("court")}")
    if (d.optString("status").isNotEmpty()) DocLine("Stanje: ${d.optString("status")}")
    DocHead("A. POSJEDOVNICA")
    val a1 = d.optJSONArray("a1")
    if ((a1?.length() ?: 0) == 0) DocLine("(u našim podacima bez popisa čestica)")
    for (i in 0 until (a1?.length() ?: 0)) {
        val p = a1!!.getJSONObject(i)
        DocLine("k.č. ${p.optString("number")} · ${p.optString("address")} · ${p.optString("area")} m²", bold = true)
        val parts = p.optJSONArray("parts")
        for (k in 0 until (parts?.length() ?: 0)) parts!!.getJSONObject(k).let { DocLine("    ${it.optString("use")} ${it.optString("area")} m²") }
    }
    val a2 = d.optJSONArray("a2")
    for (i in 0 until (a2?.length() ?: 0)) DocLine(a2!!.getString(i))
    DocHead("B. VLASTOVNICA")
    val b = d.optJSONArray("b")
    for (i in 0 until (b?.length() ?: 0)) {
        val sh = b!!.getJSONObject(i)
        DocLine(sh.optString("share"), bold = true)
        val os = sh.optJSONArray("owners")
        for (k in 0 until (os?.length() ?: 0)) os!!.getJSONObject(k).let {
            DocLine("    ${it.optString("name")}${it.optString("address").takeIf { x -> x.isNotEmpty() }?.let { x -> ", $x" } ?: ""}")
            if (it.optString("entry").isNotEmpty()) DocLine("    ${it.optString("entry")}")
        }
    }
    val be = d.optJSONArray("bEntries")
    for (i in 0 until (be?.length() ?: 0)) DocLine(be!!.getString(i))
    DocHead("C. TERETOVNICA")
    val c = d.optJSONArray("c")
    if ((c?.length() ?: 0) == 0) DocLine("Nema upisa.")
    for (i in 0 until (c?.length() ?: 0)) {
        val g = c!!.getJSONObject(i)
        DocLine(g.optString("group"), bold = true)
        val es = g.optJSONArray("entries")
        for (k in 0 until (es?.length() ?: 0)) DocLine(es!!.getString(k))
    }
}

@Composable
private fun About(a: MainActivity) {
    val land = a.land.value
    val whatsNew = remember { runCatching { a.assets.open("whatsnew.txt").bufferedReader().readText().trim() }.getOrDefault("") }
    Head("About")
    Text("${BuildConfig.APP_LABEL} · V${BuildConfig.VERSION_NAME}", color = Ink, fontSize = 17.sp, fontWeight = FontWeight.Bold,
        modifier = Modifier.padding(top = 4.dp))
    Text("Built ${BuildConfig.BUILD_DATE}", color = Dim, fontSize = 13.sp)
    val newer = AppUpdater.newer.longValue
    Action(
        AppUpdater.progress.value ?: if (newer > (BuildConfig.VERSION_NAME.toLongOrNull() ?: 0L)) "Update to V$newer" else "Check for update",
        "The same as a tap on the version at the top",
    ) { AppUpdater.checkNow(a) }
    Text(
        "${land.title}: where our land is, where we are and where we walk. Green and purple are the partner land; " +
            "solid = the whole parcel, dashed = a share or a family claim. This is a plan, nothing is built: the village plan " +
            "is a vision, and the app shows our land, it does not say what is permitted on it.",
        color = Ink, fontSize = 14.sp, modifier = Modifier.padding(vertical = 6.dp),
    )
    if (land.greenM2 > 0) Text("Inside the plan land: green ${land.greenM2} m², purple ${land.purpleM2} m² (weighted by share).", color = Dim, fontSize = 13.sp)
    if (whatsNew.isNotEmpty()) {
        Head("What is new")
        Text(whatsNew, color = Ink, fontSize = 13.sp, modifier = Modifier.padding(vertical = 3.dp))
    }
    Head("Honest notes")
    listOf(
        "Height above the sea comes from the GPS of the phone. Its error is often 5 to 15 m, more under trees and between walls; " +
            "the ± after the height says how sure the phone is.",
        "\"Ground\" is the height of the land from a satellite surface model (30 m cells). A surface model includes tree tops and roofs, " +
            "so under a wood the ground reads higher than the soil.",
        "Walk climbs count only rises of 3 m and more, so a phone resting on a table does not climb.",
        "The parcels are drawn from the state cadastre and can sit a few metres off on the ground; a surveyor decides a boundary, not this map.",
    ).forEach { Text(it, color = Dim, fontSize = 12.sp, modifier = Modifier.padding(vertical = 3.dp)) }
    Head("Map and height sources")
    (land.credits + listOf(
        "Aerial, HOK 1:5 000, TK25 1:25 000, cadastral parcels: Državna geodetska uprava (DGU), Open Licence of the Republic of Croatia; the land tiles from the DGU WMTS, reprojected for this app.",
        "OpenStreetMap: © OpenStreetMap contributors (ODbL); offline map of Croatia by mapsforge.",
        "OpenTopoMap: © OpenTopoMap (CC-BY-SA), SRTM. OpenSeaMap sea marks.",
        "Esri World Imagery: Esri, Vantor, Earthstar Geographics, and the GIS User Community.",
        "Sentinel-2 cloudless by EOX IT Services GmbH, contains modified Copernicus Sentinel data.",
        "EMODnet Bathymetry Consortium.",
        "Google Maps, with your own key (online only).",
        Elevation.demCredit,
        "Height above the sea: Android's own EGM2008 geoid on Android 14 and newer; " + Elevation.geoidCredit,
        "Map engine: VTM (mapsforge), LGPL-3.0. Walk recorder from Mantra Trail and ARKOD Layer.",
    )).forEach { Text(it, color = Dim, fontSize = 12.sp, modifier = Modifier.padding(vertical = 3.dp)) }
    Text("© 2026 Mantra Productions", color = Dim, fontSize = 12.sp, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(top = 16.dp))
}

@Composable
private fun PhotoView(a: MainActivity) {
    val land = a.land.value
    val bmp = remember(land.photoFile) {
        runCatching { a.assets.open(land.photoFile).use { android.graphics.BitmapFactory.decodeStream(it) } }.getOrNull()
    }
    BackHandler { a.photoOpen.value = false }
    var scale by remember { mutableStateOf(1f) }
    var offset by remember { mutableStateOf(androidx.compose.ui.geometry.Offset.Zero) }
    Box(Modifier.fillMaxSize().background(Color.Black)
        .pointerInput(Unit) {
            detectTransformGestures { _, pan, zoom, _ ->
                scale = (scale * zoom).coerceIn(1f, 8f)
                offset = if (scale == 1f) androidx.compose.ui.geometry.Offset.Zero else offset + pan
            }
        }) {
        if (bmp != null) {
            androidx.compose.foundation.Image(
                bitmap = bmp.asImageBitmap(), contentDescription = land.photoTitle,
                modifier = Modifier.fillMaxSize().graphicsLayer(scaleX = scale, scaleY = scale, translationX = offset.x, translationY = offset.y),
            )
        } else {
            Text("The photo is not in this build", color = Ink, modifier = Modifier.align(Alignment.Center))
        }
        Column(Modifier.align(Alignment.BottomStart).windowInsetsPadding(WindowInsets.safeDrawing).padding(12.dp)) {
            Text(land.photoCredit, color = Ink, fontSize = 14.sp, fontWeight = FontWeight.Bold)
            Text(land.photoNote, color = Dim, fontSize = 12.sp)
        }
        Box(Modifier.align(Alignment.TopEnd).windowInsetsPadding(WindowInsets.safeDrawing).padding(12.dp)) {
            Small("Close") { a.photoOpen.value = false }
        }
    }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun StatusLine(a: MainActivity, fix: Fix?) {
    var now by remember { mutableStateOf(android.os.SystemClock.elapsedRealtime()) }
    androidx.compose.runtime.LaunchedEffect(Unit) {
        while (true) { kotlinx.coroutines.delay(1_000); now = android.os.SystemClock.elapsedRealtime() }
    }
    val text = statusText(fix, a.smoothEle.value, a.coordFormat.value, a.feet.value, now)
    val stale = fix == null || age(fix, now) > 10_000
    Text(
        text, color = if (stale) Dim else Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 2,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.padding(bottom = 4.dp).fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(Color(0xE6000000))
            .border(1.dp, Line, RoundedCornerShape(10.dp))
            .combinedClickable(onClick = { a.cycleFormat() }, onLongClick = { a.copy(text) })
            .padding(horizontal = 10.dp, vertical = 6.dp),
    )
}

private fun age(f: Fix, now: Long): Long = f.elapsedMs?.let { now - it } ?: (System.currentTimeMillis() - f.timeMs)

fun statusText(fix: Fix?, smoothEle: Double?, format: Coords.Format, feet: Boolean, now: Long): String {
    if (fix == null) return "Waiting for GPS"
    val parts = mutableListOf(Coords.format(fix.lat, fix.lon, format))
    fix.accuracyM?.takeIf { it > 0f }?.let { parts[0] += " ±" + len(it.toDouble(), feet) }
    val ele = smoothEle ?: fix.ele
    if (ele != null) {
        val v = fix.vAccM?.let { " ±" + len(it.toDouble(), feet, unit = false) } ?: ""
        val u = if (feet) " ft" else " m"
        parts += if (fix.datum == Elevation.Datum.ELLIPSOID) "GPS ${len(ele, feet, unit = false)}$v$u above the ellipsoid, not the sea"
        else "${len(ele, feet, unit = false)}$v$u a.s.l."
    } else {
        parts += "no height yet"
    }
    Elevation.ground(fix.lat, fix.lon)?.let { parts += "ground ${len(it, feet)}" }
    val old = age(fix, now)
    if (old > 10_000) parts += "${old / 1000} s ago"
    return parts.joinToString(" · ")
}

private fun len(m: Double, feet: Boolean, unit: Boolean = true): String {
    val v = if (feet) m / 0.3048 else m
    return "%.0f".format(java.util.Locale.ROOT, v) + if (unit) (if (feet) " ft" else " m") else ""
}

private fun motion(f: Fix?, feet: Boolean): String {
    if (f == null) return ""
    val sp = f.speedMs?.let { if (feet) "%.1f mph".format(java.util.Locale.ROOT, it * 2.236936) else "%.1f km/h".format(java.util.Locale.ROOT, it * 3.6) }
    val hd = f.bearingDeg?.takeIf { (f.speedMs ?: 0f) > 0.5f }?.let { "${Geo.cardinal(it.toDouble())} ${it.toInt()}°" }
    return listOfNotNull(sp, hd).joinToString(" · ", prefix = if (sp != null || hd != null) " · " else "")
}

private fun heights(st: TrackStats, feet: Boolean): String? {
    val lo = st.minEle ?: return null
    val hi = st.maxEle ?: return null
    return "Up ${len(st.ascentM, feet)} · down ${len(st.descentM, feet)} · from ${len(lo, feet)} to ${len(hi, feet)} a.s.l."
}

private fun day(ms: Long): String = DateTimeFormatter.ofPattern("d.M.yyyy HH:mm").withZone(ZoneId.systemDefault()).format(Instant.ofEpochMilli(ms))

@Composable
private fun Card(top: androidx.compose.ui.unit.Dp = 8.dp, content: @Composable () -> Unit) {
    Box(Modifier.padding(top = top).fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Panel).padding(horizontal = 12.dp, vertical = 8.dp)) { content() }
}

@Composable
private fun Head(text: String) {
    Text(text.uppercase(), color = Amber, fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 14.dp, bottom = 4.dp))
}

@Composable
private fun Toggle(title: String, under: String, on: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().clickable { onChange(!on) }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, color = Ink, fontSize = 15.sp)
            if (under.isNotEmpty()) Text(under, color = Dim, fontSize = 12.sp)
        }
        Switch(checked = on, onCheckedChange = onChange, colors = SwitchDefaults.colors(checkedTrackColor = Color(0xFF2E7D32)))
    }
}

@Composable
private fun Pick(title: String, word: String, note: String, chosen: Boolean, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(if (chosen) Color(0xFF1D2A1F) else Color.Transparent)
        .clickable(onClick = onClick).padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(14.dp).clip(CircleShape).background(if (chosen) Color(0xFF39FF14) else Line))
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = Ink, fontSize = 15.sp)
            Text(word, color = Amber, fontSize = 12.sp)
            if (chosen && note.isNotEmpty()) Text(note, color = Dim, fontSize = 12.sp)
        }
    }
}

@Composable
private fun Action(title: String, under: String, onClick: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(vertical = 3.dp).clip(RoundedCornerShape(10.dp)).border(1.dp, Line, RoundedCornerShape(10.dp))
        .clickable(onClick = onClick).padding(10.dp)) {
        Text(title, color = Ink, fontSize = 15.sp)
        if (under.isNotEmpty()) Text(under, color = Dim, fontSize = 12.sp)
    }
}

@Composable
private fun Small(text: String, onClick: () -> Unit) {
    Text(text, color = Ink, fontSize = 14.sp, fontWeight = FontWeight.Bold,
        modifier = Modifier.clip(RoundedCornerShape(8.dp)).background(Color(0xFF252A33)).clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp))
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun Key(text: String, modifier: Modifier = Modifier, colour: Color = Ink, filled: Boolean = false, onLong: (() -> Unit)? = null, onClick: () -> Unit) {
    Box(
        modifier.height(52.dp).clip(RoundedCornerShape(14.dp)).background(if (filled) Color(0xFF3B82F6) else Panel)
            .border(1.dp, if (filled) Color(0xFF9CC2FF) else Line, RoundedCornerShape(14.dp))
            .combinedClickable(onClick = onClick, onLongClick = onLong),
        contentAlignment = Alignment.Center,
    ) { Text(text, color = if (filled) Color.White else colour, fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 1) }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun MyLocation(onMe: Boolean, locked: Boolean, onLong: () -> Unit, onClick: () -> Unit) {
    val blue = Color(0xFF3B82F6)
    Box(Modifier.size(52.dp)) {
    Box(
        Modifier.size(52.dp).clip(CircleShape).background(if (locked) blue else Panel)
            .border(1.dp, if (locked) Color(0xFF9CC2FF) else Line, CircleShape)
            .semantics { contentDescription = "My location" }
            .combinedClickable(onClick = onClick, onLongClick = onLong),
        contentAlignment = Alignment.Center,
    ) {
        val ink = when { locked -> Color.White; onMe -> blue; else -> Dim }
        androidx.compose.foundation.Canvas(Modifier.size(26.dp)) {
            val u = size.minDimension / 24f
            val c = center
            val stroke = androidx.compose.ui.graphics.drawscope.Stroke(width = 1.9f * u, cap = androidx.compose.ui.graphics.StrokeCap.Round)
            drawCircle(ink, radius = 8f * u, center = c, style = stroke, alpha = if (onMe || locked) 1f else 0.6f)
            if (onMe || locked) drawCircle(ink, radius = 4.6f * u, center = c)
            else drawCircle(ink, radius = 4.2f * u, center = c, style = stroke)
            for ((a, b) in listOf(
                androidx.compose.ui.geometry.Offset(12f, 1.6f) to androidx.compose.ui.geometry.Offset(12f, 4.6f),
                androidx.compose.ui.geometry.Offset(12f, 19.4f) to androidx.compose.ui.geometry.Offset(12f, 22.4f),
                androidx.compose.ui.geometry.Offset(1.6f, 12f) to androidx.compose.ui.geometry.Offset(4.6f, 12f),
                androidx.compose.ui.geometry.Offset(19.4f, 12f) to androidx.compose.ui.geometry.Offset(22.4f, 12f),
            )) drawLine(ink, a * u, b * u, strokeWidth = 1.9f * u, cap = androidx.compose.ui.graphics.StrokeCap.Round)
        }
    }
        if (locked) {
            Box(
                Modifier.align(Alignment.BottomEnd).offset(x = 3.dp, y = 3.dp).size(20.dp).clip(CircleShape).background(Color(0xFF0E1014))
                    .border(1.5.dp, Color.White, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                androidx.compose.foundation.Canvas(Modifier.size(11.dp)) {
                    val w = size.width; val h = size.height
                    drawRoundRect(Color.White, topLeft = androidx.compose.ui.geometry.Offset(0.08f * w, 0.45f * h),
                        size = androidx.compose.ui.geometry.Size(0.84f * w, 0.55f * h),
                        cornerRadius = androidx.compose.ui.geometry.CornerRadius(0.12f * w))
                    drawArc(Color.White, 180f, 180f, false, topLeft = androidx.compose.ui.geometry.Offset(0.24f * w, 0.05f * h),
                        size = androidx.compose.ui.geometry.Size(0.52f * w, 0.8f * h),
                        style = androidx.compose.ui.graphics.drawscope.Stroke(width = 0.14f * w))
                }
            }
        }
    }
}

@Composable
private fun Round(text: String, onClick: () -> Unit) {
    Box(
        Modifier.size(46.dp).clip(CircleShape).background(Panel).border(1.dp, Line, CircleShape).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Text(text, color = Ink, fontSize = 20.sp, fontWeight = FontWeight.Bold) }
}
