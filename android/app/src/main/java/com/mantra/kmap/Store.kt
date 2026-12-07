package com.mantra.kmap

import android.content.Context

class Store(context: Context) {

    private val p = context.getSharedPreferences("kmap", Context.MODE_PRIVATE)

    var lastLat: Double
        get() = p.getString("lat", null)?.toDoubleOrNull() ?: 44.0370
        set(v) = p.edit().putString("lat", v.toString()).apply()

    var lastLon: Double
        get() = p.getString("lon", null)?.toDoubleOrNull() ?: 15.2291
        set(v) = p.edit().putString("lon", v.toString()).apply()

    var lastZoom: Int
        get() = p.getInt("zoom", 17)
        set(v) = p.edit().putInt("zoom", v).apply()

    var base: String
        get() = p.getString("base", null) ?: Sources.FIRST_BASE.id
        set(v) = p.edit().putString("base", v).apply()

    var overlays: Set<String>
        get() = p.getStringSet("overlays", null) ?: Sources.FIRST_OVERLAYS
        set(v) = p.edit().putStringSet("overlays", HashSet(v)).apply()

    var hiddenWalks: Set<String>
        get() = p.getStringSet("hiddenWalks", null) ?: emptySet()
        set(v) = p.edit().putStringSet("hiddenWalks", HashSet(v)).apply()

    var lockOnRecord: Boolean
        get() = p.getBoolean("follow", true)
        set(v) = p.edit().putBoolean("follow", v).apply()

    var locked: Boolean
        get() = p.getBoolean("locked", false)
        set(v) = p.edit().putBoolean("locked", v).apply()

    var headingUp: Boolean
        get() = p.getBoolean("headingUp", false)
        set(v) = p.edit().putBoolean("headingUp", v).apply()

    var screenOnLocked: Boolean
        get() = p.getBoolean("screenOnLocked", false)
        set(v) = p.edit().putBoolean("screenOnLocked", v).apply()

    var lockHints: Int
        get() = p.getInt("lockHints", 0)
        set(v) = p.edit().putInt("lockHints", v).apply()

    var maxAccuracyM: Double
        get() = p.getFloat("maxAccuracyM", TrackRules.MAX_ACCURACY_M.toFloat()).toDouble()
        set(v) = p.edit().putFloat("maxAccuracyM", v.toFloat()).apply()

    var googleKey: String?
        get() = p.getString("googleKey", null)
        set(v) = p.edit().putString("googleKey", v).apply()

    var statusOn: Boolean
        get() = p.getBoolean("statusOn", true)
        set(v) = p.edit().putBoolean("statusOn", v).apply()

    var feet: Boolean
        get() = p.getBoolean("feet", false)
        set(v) = p.edit().putBoolean("feet", v).apply()

    var coordFormat: Coords.Format
        get() = runCatching { Coords.Format.valueOf(p.getString("coordFormat", null) ?: "DECIMAL") }.getOrDefault(Coords.Format.DECIMAL)
        set(v) = p.edit().putString("coordFormat", v.name).apply()

    var baseManual: Boolean
        get() = p.getBoolean("baseManual", false)
        set(v) = p.edit().putBoolean("baseManual", v).apply()
}
