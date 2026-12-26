package com.musicplayer.lite

import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.content.pm.Signature
import android.os.Build
import java.io.File
import java.security.MessageDigest
import java.util.Collections

/**
 * Checks a downloaded file before Android is asked to install it: it must be this app, newer
 * than the installed version, and signed by the same key (Android refuses anything else, and
 * saying so here gives a clear message instead of a vague install failure).
 */
object ApkVerifier {

    /** Returns 0 when the file can be installed over this app, otherwise a string resource saying why not. */
    @JvmStatic
    fun check(c: Context, apk: File, installedVersion: String?): Int {
        val pm = c.packageManager
        val flags = signerFlags()
        val archive = pm.getPackageArchiveInfo(apk.absolutePath, flags) ?: return R.string.upd_err_invalid
        val installedSigners = try {
            signers(pm.getPackageInfo(c.packageName, flags))
        } catch (e: PackageManager.NameNotFoundException) {
            return R.string.upd_err_invalid
        }
        return judge(c.packageName, archive.packageName, archive.versionName, installedVersion,
            signers(archive), installedSigners)
    }

    /** The decision itself, apart from reading the files, so it can be tried with any input. */
    @JvmStatic
    fun judge(
        ownPackage: String, archivePackage: String?, archiveVersion: String?, installedVersion: String?,
        archiveSigners: Set<String>, installedSigners: Set<String>,
    ): Int {
        if (ownPackage != archivePackage) return R.string.upd_err_wrong_app
        if (!Release.isNewer(archiveVersion, installedVersion)) return R.string.upd_err_old
        // Only a clear mismatch is reported here. If a device does not let us read one side's
        // certificates, Android's installer still makes the final call.
        if (archiveSigners.isNotEmpty() && installedSigners.isNotEmpty()
            && Collections.disjoint(archiveSigners, installedSigners)
        ) {
            return R.string.upd_err_signature
        }
        return 0
    }

    /** What to ask Android for, so that [signers] can read the certificates. */
    @Suppress("DEPRECATION")
    fun signerFlags(): Int =
        if (Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES else PackageManager.GET_SIGNATURES

    /** The SHA-256 of each certificate that signed a package, in small hex letters. */
    @Suppress("DEPRECATION")
    fun signers(info: PackageInfo): Set<String> {
        val out = HashSet<String>()
        var all: Array<Signature>? = null
        if (Build.VERSION.SDK_INT >= 28) {
            val si = info.signingInfo
            if (si != null) {
                all = if (si.hasMultipleSigners()) si.apkContentsSigners else si.signingCertificateHistory
            }
        } else {
            all = info.signatures
        }
        if (all == null) return out
        for (s in all) out.add(sha256(s.toByteArray()))
        return out
    }

    private fun sha256(data: ByteArray): String =
        ReleaseApi.hex(MessageDigest.getInstance("SHA-256").digest(data))
}
