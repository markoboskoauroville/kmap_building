package com.mantra.kmap

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class MainActivity : ComponentActivity() {

    lateinit var store: Store
    private lateinit var locator: Locator
    var canvas: MapCanvas? = null

    val land = mutableStateOf(Land.EMPTY)
    val baseId = mutableStateOf(Sources.FIRST_BASE.id)
    val overlayIds = mutableStateOf(Sources.FIRST_OVERLAYS)
    val note = mutableStateOf<String?>(null)
    val tapped = mutableStateOf<Parcel?>(null)
    val tappedNone = mutableStateOf(false)
    val owners = androidx.compose.runtime.mutableIntStateOf(0)   // v11: parcels in the private owner file, 0 = none
    val ownerOf = mutableStateOf<String?>(null)                  // v11: the parcel whose owner sheet is open
    val walks = mutableStateOf<List<Tracks.TrackFile>>(emptyList())
    val hidden = mutableStateOf<Set<String>>(emptySet())
    val download = mutableStateOf<String?>(null)
    val locked = mutableStateOf(false)
    val onMe = mutableStateOf(false)   // v14: the map was put on me by ME (filled icon) until moved by hand
    val lockOnRecord = mutableStateOf(true)
    val headingUp = mutableStateOf(false)
    val screenOnLocked = mutableStateOf(false)
    private var centreWhenFix = false
    val maxAcc = androidx.compose.runtime.mutableDoubleStateOf(TrackRules.MAX_ACCURACY_M)
    val hasKey = mutableStateOf(false)
    val tick = mutableIntStateOf(0)
    val finishedWalk = mutableStateOf<File?>(null)
    val photoOpen = mutableStateOf(false)
    val statusOn = mutableStateOf(true)
    val feet = mutableStateOf(false)
    val coordFormat = mutableStateOf(Coords.Format.DECIMAL)
    val smoothEle = mutableStateOf<Double?>(null)
    private var smoothAt = 0L
    private var smoothDatum: Elevation.Datum? = null
    val baseManual = mutableStateOf(false)
    val mapNote = mutableStateOf<String?>(null)
    private var checkedAt: Pair<Double, Double>? = null
    private var checkedTime = 0L
    private var mode: String? = null
    private var checking = false
    private var wasOnline: Boolean? = null
    private var downloadJob: Job? = null
    private var pendingRecord = false

    private val askLocation = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { granted ->
        if (granted[Manifest.permission.ACCESS_FINE_LOCATION] == true || granted[Manifest.permission.ACCESS_COARSE_LOCATION] == true) {
            locator.start()
            if (pendingRecord) startRecording()
        } else {
            say("Without location the app cannot show where you are, or record a walk")
        }
        pendingRecord = false
    }

    private val pickOwnersFile = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri == null) return@registerForActivityResult
        val bytes = runCatching { contentResolver.openInputStream(uri)?.use { it.readBytes() } }.getOrNull()
        val isPack = bytes != null && Docs.isZip(bytes)
        val text = if (bytes == null) null else if (isPack) Docs.takePack(this, bytes) else String(bytes)
        val n = text?.let { Owners.take(this, it) }
        if (n == null) say(if (isPack) "That pack could not be read" else "That file holds no owner sheets") else {
            owners.intValue = n
            docsTick.intValue++
            say("${if (isPack) "Documents pack" else "Owner sheets"} for $n parcels kept on this phone. Tap a parcel. You can delete the picked file now.")
        }
    }

    fun pickOwners() = pickOwnersFile.launch(arrayOf("*/*"))

    val docOpen = mutableStateOf<Pair<Docs.Kind, String>?>(null)   // kind and parcel number
    val docRef = mutableStateOf<Docs.Ref?>(null)                   // the document on screen
    val docsTick = androidx.compose.runtime.mutableIntStateOf(0)
    private var importFor: Docs.Ref? = null
    private val pickPdf = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        val r = importFor ?: return@registerForActivityResult
        if (uri == null) return@registerForActivityResult
        val bytes = runCatching { contentResolver.openInputStream(uri)?.use { it.readBytes() } }.getOrNull()
        if (bytes != null && Docs.importPdf(this, r, bytes)) { docsTick.intValue++; say("Kept as the official ${r.label}") }
        else say("That is not a PDF")
    }
    fun importPdf(r: Docs.Ref) { importFor = r; pickPdf.launch(arrayOf("application/pdf")) }

    fun openPortal(r: Docs.Ref, s: OwnerSheet) {
        val words = if (r.kind == Docs.Kind.PL) "k.o. ${s.ko}, posjedovni list ${r.key}" else "${r.label}, k.o. ${s.ko}"
        val cm = getSystemService(CLIPBOARD_SERVICE) as android.content.ClipboardManager
        cm.setPrimaryClip(android.content.ClipData.newPlainText("Portal", words))
        say("Copied: $words. On the portal, download the extract (PDF), then come back and import it.")
        startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(Docs.portalLink(r, s.koId))))
    }

    fun sharePdf(f: File, name: String) {
        val dir = File(cacheDir, "share").apply { deleteRecursively(); mkdirs() }
        val copy = File(dir, name.replace(Regex("[^\\p{L}0-9 ._-]"), "_") + ".pdf")
        f.copyTo(copy, overwrite = true)
        val uri = FileProvider.getUriForFile(this, "$packageName.files", copy)
        startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("application/pdf")
            .putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), name))
    }
    fun forgetOwners() { Owners.forget(this); Docs.forget(this); owners.intValue = 0; ownerOf.value = null; docRef.value = null; docOpen.value = null; say("Owner sheets and documents removed from this phone") }

    private val pickKeyFile = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri == null) return@registerForActivityResult
        val text = runCatching { contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() } }.getOrNull()
        val found = Keys.parse(text.orEmpty()).firstOrNull { it.provider == Keys.Provider.GOOGLE }
        if (found == null) {
            say("There is no Google key in that file (Google keys start with AIza)")
        } else {
            store.googleKey = found.key
            GoogleTiles.forget()
            hasKey.value = true
            say("Google key kept on this phone. Choose a Google map.")
            Sources.byId(baseId.value)?.let { if (it.kind == Source.Kind.GOOGLE) chooseBase(it) }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        store = Store(this)
        Tiles.context = applicationContext
        GoogleTiles.context = applicationContext
        locator = Locator(this)
        baseId.value = store.base
        overlayIds.value = store.overlays
        hidden.value = store.hiddenWalks
        hasKey.value = !store.googleKey.isNullOrEmpty()
        baseManual.value = store.baseManual
        statusOn.value = store.statusOn
        feet.value = store.feet
        coordFormat.value = store.coordFormat
        lockOnRecord.value = store.lockOnRecord
        headingUp.value = store.headingUp
        screenOnLocked.value = store.screenOnLocked
        TrackRules.maxAccuracyM = store.maxAccuracyM
        maxAcc.doubleValue = store.maxAccuracyM
        Elevation.init(applicationContext)
        Owners.load(applicationContext); owners.intValue = Owners.count
        Docs.load(applicationContext)
        val c = MapCanvas(this, store)
        canvas = c
        c.headingUp = store.headingUp
        c.onMovedByHand = { if (onMe.value) onMe.value = false }
        c.onDragWhileLocked = {
            locked.value = false; store.locked = false; onMe.value = false; keepScreen()
            window.decorView.performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY)
            say("Lock released: you moved the map")
        }
        if (store.locked) { locked.value = true; c.lock(true, null); keepScreen() }   // the lock survives a return to the app
        lifecycleScope.launch {   // v12: the dot goes grey when the fix is older than 10 s
            while (true) {
                delay(2_000)
                val f = Trail.fix.value
                val age = f?.let { x -> x.elapsedMs?.let { android.os.SystemClock.elapsedRealtime() - it } ?: (System.currentTimeMillis() - x.timeMs) }
                c.setStale(age != null && age > 10_000)
            }
        }
        c.onTap = { lat, lon ->
            val p = land.value.parcelAt(lat, lon)
            tapped.value = p
            tappedNone.value = p == null
        }
        setContent { Screen(this) }

        lifecycleScope.launch {
            val l = withContext(Dispatchers.IO) {
                runCatching { Land.parse(assets.open("land.json").bufferedReader().use { it.readText() }) }.getOrNull()
            }
            if (l == null) say("The land data is not in this build") else land.value = l
            applyLayers()
            checkMap(store.lastLat, store.lastLon, force = true)
            refreshWalks()
        }
        lifecycleScope.launch { Trail.fix.collect { f -> onFix(f) } }
        lifecycleScope.launch { Trail.line.collect { pts -> canvas?.drawRecording(pts) } }
        lifecycleScope.launch {
            Trail.justFinished.collect { f ->
                if (f != null) {
                    Trail.dealtWith()
                    refreshWalks()
                    finishedWalk.value = f
                }
            }
        }
        lifecycleScope.launch { Trail.note.collect { n -> if (n != null) { say(n); Trail.say(null) } } }
        askForLocation()
        AppUpdater.checkAtStart(this)
    }

    private fun onFix(f: Fix?) {
        smooth(f)
        if (f != null) checkMap(f.lat, f.lon)
        canvas?.drawPosition(f)
        if (f != null && centreWhenFix) { centreWhenFix = false; canvas?.centreOnce(f); onMe.value = true; say(null) }
    }

    private fun smooth(f: Fix?) {
        val e = f?.ele ?: run { if (f != null) smoothEle.value = null; return }
        val t = f.elapsedMs ?: android.os.SystemClock.elapsedRealtime()
        val s = smoothEle.value
        smoothEle.value = if (s == null || f.datum != smoothDatum || t - smoothAt > 30_000 || Math.abs(e - s) > 30) e else s + 0.3 * (e - s)
        smoothAt = t
        smoothDatum = f.datum
    }

    fun setStatusOn(on: Boolean) { statusOn.value = on; store.statusOn = on }
    fun setLockOnRecord(on: Boolean) { lockOnRecord.value = on; store.lockOnRecord = on }
    fun setHeadingUp(on: Boolean) { headingUp.value = on; store.headingUp = on; canvas?.headingUp = on; if (!on) canvas?.northUp() }
    fun setScreenOnLocked(on: Boolean) { screenOnLocked.value = on; store.screenOnLocked = on; keepScreen() }

    fun setLocked(on: Boolean, why: String? = null) {
        if (locked.value == on) return
        locked.value = on
        store.locked = on
        onMe.value = on
        canvas?.lock(on, Trail.fix.value)
        window.decorView.performHapticFeedback(
            if (on) android.view.HapticFeedbackConstants.LONG_PRESS else android.view.HapticFeedbackConstants.VIRTUAL_KEY)
        keepScreen()
        when {
            why != null -> say(why)
            on && Trail.fix.value == null -> say("Locked on me · waiting for GPS")
            on && store.lockHints < 3 -> { store.lockHints = store.lockHints + 1; say("Locked on me · long-press the location button to release") }
            !on -> say("Lock released")
        }
    }

    private fun keepScreen() {
        if (locked.value && screenOnLocked.value) window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        else window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }

    fun setFocus(fx: Float, fy: Float) { canvas?.setFocus(fx, fy) }

    fun crosshairAt(): Pair<Float, Float>? = canvas?.crosshairOnScreen()
    fun setMaxAcc(m: Double) { maxAcc.doubleValue = m; store.maxAccuracyM = m; TrackRules.maxAccuracyM = m }
    fun setFeet(on: Boolean) { feet.value = on; store.feet = on }
    fun setFormat(f: Coords.Format) { coordFormat.value = f; store.coordFormat = f }
    fun cycleFormat() { coordFormat.value = Coords.next(coordFormat.value); store.coordFormat = coordFormat.value }

    fun copy(text: String) {
        val cm = getSystemService(CLIPBOARD_SERVICE) as android.content.ClipboardManager
        cm.setPrimaryClip(android.content.ClipData.newPlainText("Position", text))
        if (Build.VERSION.SDK_INT < 33) say("Copied: $text")
    }

    fun say(text: String?) {
        note.value = text
        if (text != null) lifecycleScope.launch {
            delay(5_000)
            if (note.value == text) note.value = null
        }
    }

    private fun hasLocation(): Boolean =
        ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

    private fun askForLocation() {
        if (hasLocation()) {
            locator.start()
            return
        }
        val wanted = mutableListOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
        if (Build.VERSION.SDK_INT >= 33) wanted.add(Manifest.permission.POST_NOTIFICATIONS)
        askLocation.launch(wanted.toTypedArray())
    }

    fun overlayOn(id: String): Boolean = id in overlayIds.value

    fun setOverlay(id: String, on: Boolean) {
        overlayIds.value = if (on) overlayIds.value + id else overlayIds.value - id
        store.overlays = overlayIds.value
        applyOverlays()
    }

    fun chooseBase(s: Source) {
        baseManual.value = true
        store.baseManual = true
        setBaseId(s.id)
        recheck()
    }

    fun chooseAutomatic() {
        baseManual.value = false
        store.baseManual = false
        mode = null
        recheck()
    }

    private fun setBaseId(id: String) {
        baseId.value = id
        store.base = id
        applyBase()
    }

    private fun recheck() {
        val f = Trail.fix.value
        if (f != null) checkMap(f.lat, f.lon, force = true) else checkMap(store.lastLat, store.lastLon, force = true)
    }

    private fun isOnline(): Boolean {
        val cm = getSystemService(CONNECTIVITY_SERVICE) as android.net.ConnectivityManager
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
        return caps.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            caps.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }

    private fun checkMap(lat: Double, lon: Double, force: Boolean = false) {
        val now = android.os.SystemClock.elapsedRealtime()
        val last = checkedAt
        if (!force && last != null && Geo.distance(last.first, last.second, lat, lon) < 300 && now - checkedTime < 20_000) return
        if (checking) return
        checking = true
        checkedAt = lat to lon; checkedTime = now
        lifecycleScope.launch {
            try {
                val online = isOnline()
                if (online && wasOnline == false) applyLayers()
                wasOnline = online
                val z = 15
                val x = Geo.tileX(lon, z); val y = Geo.tileY(lat, z)
                val dof = Sources.byId("dof")!!
                val packedHere = withContext(Dispatchers.IO) { Tiles.isPackedAt(dof, z, x, y) }
                if (!baseManual.value) {
                    val dguAnswers = !packedHere && online && withContext(Dispatchers.IO) { Tiles.get(dof, z, x, y, online = true) != null }
                    val want = when {
                        packedHere -> "packed"
                        dguAnswers -> "dgu"
                        online -> "osm"
                        else -> "none"
                    }
                    if (want != mode) {
                        val firstTime = mode == null
                        mode = want
                        val id = if (want == "osm") "osm" else "dof"
                        if (id != baseId.value) setBaseId(id)
                        if (!firstTime || want != "packed") say(when (want) {
                            "packed" -> "Map: the aerial packed in the app (the land)"
                            "dgu" -> "Map: state aerial from the internet (away from the land)"
                            "osm" -> "Map: OpenStreetMap (no state aerial here)"
                            else -> null
                        })
                    }
                }
                val s = Sources.byId(baseId.value)
                val hasHere = when {
                    s == null -> false
                    s.kind == Source.Kind.VECTOR_FILE -> MapDownload.isPresent(this@MainActivity)
                    s.kind == Source.Kind.NONE -> true
                    else -> withContext(Dispatchers.IO) {
                        val zz = (canvas?.zoom() ?: z).coerceIn(s.minZoom, s.maxZoom)
                        val xx = Geo.tileX(lon, zz); val yy = Geo.tileY(lat, zz)
                        Tiles.isPackedAt(s, zz, xx, yy) ||
                            (s.kind != Source.Kind.WMTS3765 && java.io.File(Tiles.keptDir(this@MainActivity, s.id), "$zz/$xx/$yy").exists()) ||
                            (s.kind == Source.Kind.WMTS3765 && Wmts.keptAt(s.wmtsLayer ?: "", lat, lon, zz,
                                java.io.File(java.io.File(filesDir, "tiles"), "wmts")))
                    }
                }
                mapNote.value = if (!online && !hasHere) "No offline map here" else null
            } finally {
                checking = false
            }
        }
    }

    private fun applyLayers() {
        applyBase()
        applyOverlays()
    }

    private fun applyBase() {
        val s = Sources.byId(baseId.value) ?: Sources.FIRST_BASE
        val c = canvas ?: return
        if (s.kind == Source.Kind.GOOGLE) {
            val key = store.googleKey
            if (key.isNullOrEmpty()) {
                c.setBase(Sources.byId("none")!!)
                say("Google needs your own key: pick the text file with it (Maps, Google key)")
                return
            }
            lifecycleScope.launch {
                val r = GoogleTiles.session(s.googleType ?: "roadmap", s.googleRoads, key)
                if (r.token == null) {
                    say(r.problem)
                    c.setBase(Sources.byId("none")!!)
                } else {
                    Tiles.googleSession = r.token
                    Tiles.googleKey = key
                    c.setBase(s)?.let { say(it) }
                }
            }
            return
        }
        c.setBase(s)?.let { say(it) }
    }

    private fun applyOverlays() {
        val c = canvas ?: return
        val order = listOf("photo", "cadastre", "lines", "plan", "laser", "seamarks")
        c.setOverlays(order.filter { overlayOn(it) && available(it) }.mapNotNull { Sources.byId(it) })
        c.setCamp(land.value.camp, overlayOn("camp"))
        drawWalks()
    }

    fun available(id: String): Boolean {
        val s = Sources.byId(id) ?: return id == "camp"
        return s.bundle == null || s.url != null || Tiles.isPacked(s.bundle)
    }

    fun pickKey() = pickKeyFile.launch(arrayOf("text/*", "application/octet-stream", "*/*"))

    fun centreOnMe() {
        if (locked.value) { setLocked(false); return }   // a tap on ME while locked releases
        val f = Trail.fix.value
        if (f == null) {
            say(if (hasLocation()) "Waiting for GPS" else "Location is off for this app")
            if (!hasLocation()) askForLocation() else centreWhenFix = true
            return
        }
        canvas?.centreOnce(f)
        onMe.value = true
    }

    fun goToLand() {
        val l = land.value
        onMe.value = false
        canvas?.goTo(l.home.lat, l.home.lon, l.homeZoom)
    }

    fun startRecording() {
        if (!hasLocation()) {
            pendingRecord = true
            askForLocation()
            return
        }
        TrailService.start(this, TrailService.defaultName())
        if (lockOnRecord.value) setLocked(true, "Recording · locked on me")
        say("Recording. It goes on with the screen off; the notification stops it too.")
    }

    fun pauseOrResume() {
        TrailService.send(this, if (Trail.paused.value) TrailService.ACTION_RESUME else TrailService.ACTION_PAUSE)
    }

    fun stopRecording() = TrailService.send(this, TrailService.ACTION_STOP)

    fun walksDir(): File = File(filesDir, "tracks").apply { mkdirs() }

    fun refreshWalks() {
        val now = TrailService.currentFile
        walks.value = Tracks.list(walksDir()).filter { it.file.absolutePath != now?.absolutePath }
        drawWalks()
    }

    private val palette = listOf(0xFFFF3B30, 0xFF22D3EE, 0xFFFFD60A, 0xFFFF9F0A, 0xFF5AC8FA, 0xFFFF2D55)

    private val pointsCache = HashMap<String, Pair<Long, List<Fix>>>()

    fun pointsOf(t: Tracks.TrackFile): List<Fix> {
        val key = t.file.absolutePath
        pointsCache[key]?.let { if (it.first == t.modifiedMs) return it.second }
        val pts = runCatching { GpxRead.points(t.file.readText()) }.getOrDefault(emptyList())
        pointsCache[key] = t.modifiedMs to pts
        return pts
    }

    private fun drawWalks() {
        val shown = walks.value.filter { it.file.name !in hidden.value }
        lifecycleScope.launch {
            val lines = withContext(Dispatchers.IO) {
                shown.mapIndexed { i, t -> pointsOf(t) to palette[i % palette.size].toInt() }
            }
            canvas?.setWalks(lines)
        }
    }

    fun setWalkShown(t: Tracks.TrackFile, show: Boolean) {
        hidden.value = if (show) hidden.value - t.file.name else hidden.value + t.file.name
        store.hiddenWalks = hidden.value
        drawWalks()
    }

    fun showWalk(t: Tracks.TrackFile) {
        if (t.file.name in hidden.value) setWalkShown(t, true)
        val pts = pointsOf(t)
        if (pts.isNotEmpty()) {
            val mid = pts[pts.size / 2]
            canvas?.goTo(mid.lat, mid.lon, 17)
        }
    }

    fun renameWalk(t: Tracks.TrackFile, name: String) {
        val wasHidden = t.file.name in hidden.value
        val (f, problem) = Tracks.rename(t.file, name)
        if (f == null) { say(problem); return }
        if (wasHidden) { hidden.value = hidden.value - t.file.name + f.name; store.hiddenWalks = hidden.value }
        refreshWalks()
    }

    fun deleteWalk(t: Tracks.TrackFile) {
        Tracks.delete(t.file)?.let { say(it); return }
        hidden.value = hidden.value - t.file.name
        store.hiddenWalks = hidden.value
        refreshWalks()
        say("Walk deleted")
    }

    fun shareWalk(t: Tracks.TrackFile) {
        val uri = FileProvider.getUriForFile(this, "$packageName.files", t.file)
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "application/gpx+xml"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, t.name)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        startActivity(Intent.createChooser(send, "Export ${t.name} (GPX)"))
    }

    private fun writeKml(): File {
        val shown = walks.value.filter { it.file.name !in hidden.value }.map { it.name to pointsOf(it) }
        val dir = File(cacheDir, "kml").apply { mkdirs() }
        val f = File(dir, "${land.value.title}.kml")
        f.writeText(Kml.build(land.value, shown))
        return f
    }

    fun openInEarth() {
        lifecycleScope.launch {
            val f = withContext(Dispatchers.IO) { writeKml() }
            val uri = FileProvider.getUriForFile(this@MainActivity, "$packageName.files", f)
            val earth = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.google-earth.kml+xml")
                setPackage("com.google.earth")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            try {
                startActivity(earth)
            } catch (e: Exception) {
                say("Google Earth is not on this phone: sharing the KML file instead")
                shareKml(f, uri)
            }
        }
    }

    fun shareKml() {
        lifecycleScope.launch {
            val f = withContext(Dispatchers.IO) { writeKml() }
            shareKml(f, FileProvider.getUriForFile(this@MainActivity, "$packageName.files", f))
        }
    }

    private fun shareKml(f: File, uri: Uri) {
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "application/vnd.google-earth.kml+xml"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, f.name)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        startActivity(Intent.createChooser(send, "Save or send ${f.name}"))
    }

    fun downloadArea(s: Source) {
        if (!s.keep) { say("${s.name} may not be kept on the phone"); return }
        if (downloadJob?.isActive == true) { downloadJob?.cancel(); download.value = null; return }
        val box = canvas?.visibleBox() ?: return
        val z0 = (canvas?.zoom() ?: 16).coerceIn(s.minZoom, s.maxZoom)
        val tiles = (z0..minOf(z0 + 2, s.maxZoom)).flatMap { Sources.tilesIn(box[0], box[1], box[2], box[3], it) }
        if (tiles.size > 3000) { say("That is ${tiles.size} tiles: zoom in to a smaller area first"); return }
        downloadJob = lifecycleScope.launch(Dispatchers.IO) {
            var got = 0; var failed = 0
            tiles.forEachIndexed { i, (z, x, y) ->
                if (Tiles.get(s, z, x, y, online = true) != null) got++ else failed++
                download.value = "${s.name}: ${i + 1} of ${tiles.size}"
                if ((i + 1) % 10 == 0) withContext(Dispatchers.Main) { tick.intValue++ }
                delay(60)
            }
            download.value = null
            withContext(Dispatchers.Main) {
                say("Kept $got tiles of ${s.name}" + if (failed > 0) ", $failed did not come (${Tiles.lastProblem})" else "")
                tick.intValue++
            }
        }
    }

    fun downloadCroatia() {
        if (MapDownload.live.value?.running == true) return
        lifecycleScope.launch {
            val problem = MapDownload.fetch(this@MainActivity) { p -> download.value = "Croatia map: " + MapDownload.line(p) }
            download.value = null
            say(problem ?: "The offline map of Croatia is on the phone")
            tick.intValue++
            if (problem == null && baseId.value == "offline") applyBase()
        }
    }

    fun deleteCroatia() {
        MapDownload.target(this).delete()
        java.io.File(MapDownload.target(this).parentFile, "${OfflineMap.NAME}.part").delete()
        tick.intValue++
        if (baseId.value == "offline") chooseAutomatic()
        say("The offline map of Croatia is off the phone")
    }

    fun forgetAllKept() {
        Sources.ALL.filter { it.keep }.forEach { Tiles.forget(this, it.id) }
        java.io.File(filesDir, "tiles").deleteRecursively()
        tick.intValue++
        recheck()
        say("Kept map tiles cleared")
    }

    override fun onResume() {
        super.onResume()
        canvas?.resume()
        AppUpdater.resume(this)
        if (::locator.isInitialized && hasLocation()) locator.start()
        refreshWalks()
    }

    override fun onPause() {
        canvas?.remember()
        canvas?.pause()
        if (::locator.isInitialized) locator.stop()
        super.onPause()
    }

    override fun onDestroy() {
        canvas?.destroy()
        super.onDestroy()
    }
}
