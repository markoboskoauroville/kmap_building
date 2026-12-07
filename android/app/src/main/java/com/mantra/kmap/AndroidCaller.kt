package com.mantra.kmap

import android.content.Context
import android.content.pm.PackageManager
import java.security.MessageDigest

object AndroidCaller {

    @Volatile
    private var fingerprint: String? = null

    @Volatile
    private var packageName: String? = null

    fun headers(context: Context): Map<String, String> {
        val name = packageName ?: context.packageName.also { packageName = it }
        val cert = fingerprint ?: sha1Of(context)?.also { fingerprint = it }
        if (cert == null) return emptyMap()
        return mapOf("X-Android-Package" to name, "X-Android-Cert" to cert)
    }

    private fun sha1Of(context: Context): String? = runCatching {
        val pm = context.packageManager
        val bytes = if (android.os.Build.VERSION.SDK_INT >= 28) {
            val info = pm.getPackageInfo(
                context.packageName,
                PackageManager.GET_SIGNING_CERTIFICATES,
            )
            info.signingInfo?.apkContentsSigners?.firstOrNull()?.toByteArray()
        } else {
            @Suppress("DEPRECATION")
            val info = pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNATURES)
            @Suppress("DEPRECATION")
            info.signatures?.firstOrNull()?.toByteArray()
        } ?: return@runCatching null
        MessageDigest.getInstance("SHA1").digest(bytes)
            .joinToString("") { "%02X".format(it) }
    }.getOrNull()
}
