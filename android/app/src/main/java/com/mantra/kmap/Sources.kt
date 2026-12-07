package com.mantra.kmap

data class Source(
    val id: String,
    val name: String,
    val group: Group,
    val kind: Kind,
    val url: String?,
    val attribution: String,
    val minZoom: Int = 2,
    val maxZoom: Int = 19,
    val bundle: String? = null,
    val bundleZooms: IntRange = IntRange.EMPTY,
    val bundleExt: String = "jpg",
    val keep: Boolean = false,
    val note: String = "",
    val alpha: Float = 1f,
    val googleType: String? = null,
    val googleRoads: Boolean = false,
    val wmtsLayer: String? = null,
) {
    enum class Group { BASE, OVERLAY }
    enum class Kind { XYZ, WMS, WMTS3765, GOOGLE, BUNDLE, VECTOR_FILE, GRID, NONE }

    val needsKey: Boolean get() = kind == Kind.GOOGLE
    val offlineWord: String
        get() = when {
            kind == Kind.VECTOR_FILE -> "offline, one download"
            bundle != null && url == null -> "offline, packed in the app"
            bundle != null -> "offline here, online elsewhere"
            keep -> "online, can be downloaded"
            kind == Kind.NONE -> ""
            else -> "online only"
        }
}

object Sources {

    const val USER_AGENT = "MantraMap/1 (Android; small-area land map)"

    const val LOCAL = "https://tiles.local"

    private const val DGU_CREDIT = "DGU (State Geodetic Administration), Open Licence RH"

    val BASES: List<Source> = listOf(
        Source(
            "dof", "Aerial, DGU orthophoto", Source.Group.BASE, Source.Kind.WMTS3765, "wmts", "Aerial: $DGU_CREDIT",
            minZoom = 7, maxZoom = 19, bundle = "dof", bundleZooms = 12..18, keep = true, wmtsLayer = "DOF",
            note = "The land and the village are in the app (no signal needed); elsewhere in Croatia the same clean state tiles come online and stay on the phone once seen.",
        ),
        Source(
            "dof2023", "Aerial, DGU 2022/23 (online)", Source.Group.BASE, Source.Kind.WMS,
            "https://geoportal.dgu.hr/services/dof/wms?SERVICE=WMS&VERSION=1.1.1&REQUEST=GetMap&LAYERS=DOF_LIDAR_2022_2023&STYLES=&SRS=EPSG:900913&BBOX={bbox}&WIDTH=256&HEIGHT=256&FORMAT=image/jpeg",
            "Aerial 2022/23: $DGU_CREDIT", minZoom = 8, maxZoom = 19, keep = true,
            note = "Anywhere in Croatia. DGU marks every online tile with its GEOPORTAL logo.",
        ),
        Source(
            "dof2011", "Aerial, DGU 2011 (online)", Source.Group.BASE, Source.Kind.WMS,
            "https://geoportal.dgu.hr/services/dof/wms?SERVICE=WMS&VERSION=1.1.1&REQUEST=GetMap&LAYERS=DOF5_2011&STYLES=&SRS=EPSG:900913&BBOX={bbox}&WIDTH=256&HEIGHT=256&FORMAT=image/jpeg",
            "Aerial 2011: $DGU_CREDIT", minZoom = 8, maxZoom = 18, keep = true,
            note = "The older flight, to compare. DGU marks every online tile.",
        ),
        Source(
            "hok", "Base map 1:5 000, DGU HOK", Source.Group.BASE, Source.Kind.WMTS3765, "wmts", "HOK5: $DGU_CREDIT",
            minZoom = 12, maxZoom = 18, bundle = "hok", bundleZooms = 14..17, keep = true, wmtsLayer = "HOK",
            note = "Contours, dry-stone walls, field names. Packed in the app for the land and the village.",
        ),
        Source(
            "tk25", "Topographic 1:25 000, DGU TK25", Source.Group.BASE, Source.Kind.WMTS3765, "wmts", "TK25: $DGU_CREDIT",
            minZoom = 9, maxZoom = 17, bundle = "tk25", bundleZooms = 12..16, keep = true, wmtsLayer = "TK25",
            note = "The island round the land, packed in the app.",
        ),
        Source(
            "offline", "Offline map of Croatia (OSM)", Source.Group.BASE, Source.Kind.VECTOR_FILE, null,
            "© OpenStreetMap contributors (ODbL) · mapsforge", minZoom = 4, maxZoom = 22,
            note = "Roads, paths and places for all of Croatia; one download of 176 MB, then no signal needed.",
        ),
        Source(
            "osm", "OpenStreetMap", Source.Group.BASE, Source.Kind.XYZ, "https://tile.openstreetmap.org/{z}/{x}/{y}.png",
            "© OpenStreetMap contributors", maxZoom = 19,
            note = "Online only: the OSM tile policy forbids keeping its tiles. Offline OSM is the Croatia map above.",
        ),
        Source(
            "topo", "OpenTopoMap (contours)", Source.Group.BASE, Source.Kind.XYZ, "https://tile.opentopomap.org/{z}/{x}/{y}.png",
            "Map data © OpenStreetMap contributors, SRTM · style © OpenTopoMap (CC-BY-SA)", maxZoom = 17,
            note = "Online only: a free volunteer server, no bulk downloads.",
        ),
        Source(
            "esri", "World Imagery (Esri)", Source.Group.BASE, Source.Kind.XYZ,
            "https://server.arcgisonline.com/ArcGIS/rest/services/World_Imagery/MapServer/tile/{z}/{y}/{x}",
            "Esri, Vantor, Earthstar Geographics, and the GIS User Community", maxZoom = 19,
            note = "Online only: Esri's terms do not allow this layer offline.",
        ),
        Source(
            "s2-2024", "Sentinel-2 cloudless 2024 (EOX)", Source.Group.BASE, Source.Kind.XYZ,
            "https://tiles.maps.eox.at/wmts/1.0.0/s2cloudless-2024_3857/default/g/{z}/{y}/{x}.jpg",
            "Sentinel-2 cloudless 2024 by EOX IT Services GmbH (contains modified Copernicus Sentinel data 2024), CC BY-NC-SA 4.0",
            maxZoom = 16, note = "Satellite, 10 m: the whole island at a glance. Non-commercial use. Online only.",
        ),
        Source(
            "s2-2016", "Sentinel-2 cloudless 2016 (EOX)", Source.Group.BASE, Source.Kind.XYZ,
            "https://tiles.maps.eox.at/wmts/1.0.0/s2cloudless_3857/default/g/{z}/{y}/{x}.jpg",
            "Sentinel-2 cloudless by EOX IT Services GmbH (contains modified Copernicus Sentinel data 2016 & 2017), CC BY 4.0",
            maxZoom = 15, note = "The older mosaic, open licence. Online only.",
        ),
        Source(
            "bathy", "Sea depth, EMODnet Bathymetry", Source.Group.BASE, Source.Kind.XYZ,
            "https://tiles.emodnet-bathymetry.eu/2020/baselayer/web_mercator/{z}/{x}/{y}.png",
            "EMODnet Bathymetry Consortium (2020)", maxZoom = 12,
            note = "The sea floor of the Adriatic, coarse (about 100 m). Online only.",
        ),
        Source(
            "g-map", "Google map", Source.Group.BASE, Source.Kind.GOOGLE,
            "https://tile.googleapis.com/v1/2dtiles/{z}/{x}/{y}?session={session}&key={key}", "Google Maps",
            maxZoom = 21, googleType = "roadmap",
            note = "Online only (Google forbids keeping its tiles). Needs your own Google key, from a text file.",
        ),
        Source(
            "g-terrain", "Google terrain", Source.Group.BASE, Source.Kind.GOOGLE,
            "https://tile.googleapis.com/v1/2dtiles/{z}/{x}/{y}?session={session}&key={key}", "Google Maps",
            maxZoom = 21, googleType = "terrain",
            note = "Online only. Needs your own Google key.",
        ),
        Source(
            "g-sat", "Google satellite", Source.Group.BASE, Source.Kind.GOOGLE,
            "https://tile.googleapis.com/v1/2dtiles/{z}/{x}/{y}?session={session}&key={key}", "Google Maps",
            maxZoom = 21, googleType = "satellite", googleRoads = true,
            note = "Online only. Google refuses satellite to accounts in the EU; then use the DGU aerial.",
        ),
        Source(
            "none", "No map (lines only)", Source.Group.BASE, Source.Kind.NONE, null, "",
            note = "Black ground: only the land lines, the plan and your walks.",
        ),
    )

    val OVERLAYS: List<Source> = listOf(
        Source("laser", "Partner land (laser)", Source.Group.OVERLAY, Source.Kind.BUNDLE, null, "",
            minZoom = 12, maxZoom = 19, bundle = "laser", bundleZooms = 14..19, bundleExt = "png"),
        Source("lines", "Parcel lines and numbers", Source.Group.OVERLAY, Source.Kind.BUNDLE, null,
            "Parcels: DGU INSPIRE cadastral parcels", minZoom = 13, maxZoom = 19, bundle = "lines", bundleZooms = 14..19, bundleExt = "png"),
        Source("plan", "Village plan v2 (a vision)", Source.Group.OVERLAY, Source.Kind.BUNDLE, null, "",
            minZoom = 13, maxZoom = 19, bundle = "plan", bundleZooms = 14..19, bundleExt = "png",
            note = "Rings, pyramid, temples, houses, bunje, Long Table, Sound Temple, granary. Nothing is built."),
        Source("photo", "Aerial photo", Source.Group.OVERLAY, Source.Kind.BUNDLE, null, "",
            minZoom = 13, maxZoom = 19, bundle = "photo", bundleZooms = 14..19, bundleExt = "png"),
        Source("cadastre", "State cadastre (online)", Source.Group.OVERLAY, Source.Kind.WMS,
            "https://api.uredjenazemlja.hr/services/inspire/cp_wms/wms?SERVICE=WMS&VERSION=1.3.0&REQUEST=GetMap&LAYERS=CP.CadastralParcel&STYLES=&CRS=EPSG:3857&BBOX={bbox}&WIDTH=256&HEIGHT=256&FORMAT=image/png&TRANSPARENT=true",
            "Cadastre: DGU INSPIRE (online)", minZoom = 15, maxZoom = 19, keep = true,
            note = "The state's own parcel layer, anywhere in Croatia, as ARKOD Layer draws it."),
        Source("seamarks", "Sea marks (OpenSeaMap)", Source.Group.OVERLAY, Source.Kind.XYZ,
            "https://tiles.openseamap.org/seamark/{z}/{x}/{y}.png", "Sea marks © OpenSeaMap, OpenStreetMap contributors",
            minZoom = 9, maxZoom = 18, note = "Buoys, lights, harbours. Online only."),
    )

    val GRID = Source("grid", "Grid", Source.Group.BASE, Source.Kind.GRID, "grid", "", minZoom = 2, maxZoom = 22)

    val ALL: List<Source> = BASES + OVERLAYS + GRID

    fun byId(id: String?): Source? = ALL.firstOrNull { it.id == id }

    val FIRST_BASE = BASES.first()

    val FIRST_OVERLAYS = setOf("laser", "lines", "camp")

    fun url(s: Source, z: Int, x: Int, y: Int, session: String? = null, key: String? = null): String? {
        val t = s.url ?: return null
        return when (s.kind) {
            Source.Kind.WMTS3765, Source.Kind.GRID -> null
            Source.Kind.WMS -> t.replace("{bbox}", bbox3857(z, x, y))
            Source.Kind.GOOGLE -> if (session.isNullOrEmpty() || key.isNullOrEmpty()) null
            else t.replace("{z}", "$z").replace("{x}", "$x").replace("{y}", "$y").replace("{session}", session).replace("{key}", key)
            else -> t.replace("{z}", "$z").replace("{x}", "$x").replace("{y}", "$y")
        }
    }

    fun bbox3857(z: Int, x: Int, y: Int): String {
        val world = 2 * Math.PI * 6378137.0
        val size = world / (1 shl z)
        val minx = -world / 2 + x * size
        val maxy = world / 2 - y * size
        return String.format(java.util.Locale.US, "%.4f,%.4f,%.4f,%.4f", minx, maxy - size, minx + size, maxy)
    }

    fun tilesIn(s: Double, w: Double, n: Double, e: Double, z: Int): List<Triple<Int, Int, Int>> {
        val x0 = Geo.tileX(w, z); val x1 = Geo.tileX(e, z)
        val y0 = Geo.tileY(n, z); val y1 = Geo.tileY(s, z)
        val out = ArrayList<Triple<Int, Int, Int>>()
        for (x in x0..x1) for (y in y0..y1) out.add(Triple(z, x, y))
        return out
    }
}
