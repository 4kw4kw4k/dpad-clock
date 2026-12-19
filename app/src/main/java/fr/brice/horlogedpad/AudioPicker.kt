package fr.brice.horlogedpad

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import java.io.File
import java.io.FileInputStream

/**
 * Choix d'un MP3 de sonnerie. Sur le Keitai, Datafolder est privilégié
 * (l'application Fichiers plante), explorateur en alternative.
 * Le fichier choisi est copié dans le stockage interne : la sonnerie
 * reste lisible après redémarrage, sans dépendre des permissions.
 */
object AudioPicker {
    const val PERMISSION_REQUEST = 78
    private const val MAX_BYTES = 40L * 1024 * 1024

    fun hasPermission(activity: Activity): Boolean =
        activity.checkSelfPermission(android.Manifest.permission.READ_EXTERNAL_STORAGE) ==
            android.content.pm.PackageManager.PERMISSION_GRANTED

    fun requestPermission(activity: Activity) {
        activity.requestPermissions(
            arrayOf(android.Manifest.permission.READ_EXTERNAL_STORAGE),
            PERMISSION_REQUEST
        )
    }

    fun launch(activity: Activity, requestCode: Int): Boolean {
        for (pkg in candidatePackages(activity)) {
            for (intent in pickIntents()) {
                try {
                    activity.startActivityForResult(intent.setPackage(pkg), requestCode)
                    return true
                } catch (_: Exception) {
                }
            }
        }
        for (intent in pickIntents()) {
            try {
                activity.startActivityForResult(intent, requestCode)
                return true
            } catch (_: Exception) {
            }
        }
        return false
    }

    private fun pickIntents(): List<Intent> = listOf(
        Intent(Intent.ACTION_GET_CONTENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "audio/*"
        },
        Intent(Intent.ACTION_PICK).apply { type = "audio/*" },
        Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "audio/*"
        }
    ).onEach {
        it.addFlags(
            Intent.FLAG_ACTIVITY_NO_USER_ACTION or
                Intent.FLAG_GRANT_READ_URI_PERMISSION
        )
    }

    private fun candidatePackages(activity: Activity): List<String> {
        val pm = activity.packageManager
        val result = mutableListOf<String>()
        try {
            val launcher = Intent(Intent.ACTION_MAIN)
                .addCategory(Intent.CATEGORY_LAUNCHER)
            for (ri in pm.queryIntentActivities(launcher, 0)) {
                val label = ri.loadLabel(pm).toString().lowercase()
                    .replace(" ", "").replace("_", "").replace("-", "")
                if (label.contains("datafolder") || label.contains("データフォルダ")) {
                    result.add(ri.activityInfo.packageName)
                }
            }
        } catch (_: Exception) {
        }
        for (intent in pickIntents()) {
            try {
                for (ri in pm.queryIntentActivities(intent, 0)) {
                    val pkg = ri.activityInfo.packageName
                    if (pkg != activity.packageName && pkg !in result &&
                        !pkg.lowercase().contains("documentsui")
                    ) result.add(pkg)
                }
            } catch (_: Exception) {
            }
        }
        return result
    }

    fun extractUri(data: Intent?): Uri? {
        if (data == null) return null
        data.data?.let { return it }
        try {
            val clip = data.clipData
            if (clip != null) {
                for (i in 0 until clip.itemCount) {
                    val item = clip.getItemAt(i) ?: continue
                    item.uri?.let { return it }
                    item.text?.toString()?.trim()?.takeIf { it.isNotEmpty() }
                        ?.let { return Uri.parse(it) }
                }
            }
        } catch (_: Exception) {
        }
        try {
            val extras = data.extras
            if (extras != null) {
                for (key in extras.keySet()) {
                    @Suppress("DEPRECATION")
                    when (val value = extras.get(key)) {
                        is Uri -> return value
                        is String -> {
                            val text = value.trim()
                            if (text.startsWith("content://") ||
                                text.startsWith("file://") ||
                                text.startsWith("/")
                            ) return Uri.parse(text)
                        }
                    }
                }
            }
        } catch (_: Exception) {
        }
        return data.dataString?.trim()?.takeIf { it.isNotEmpty() }
            ?.let { Uri.parse(it) }
    }

    fun displayName(ctx: Context, uri: Uri): String {
        try {
            ctx.contentResolver.query(
                uri,
                arrayOf(android.provider.OpenableColumns.DISPLAY_NAME),
                null, null, null
            )?.use { c ->
                if (c.moveToFirst()) {
                    val i = c.getColumnIndex(
                        android.provider.OpenableColumns.DISPLAY_NAME
                    )
                    if (i >= 0) c.getString(i)?.let { return it }
                }
            }
        } catch (_: Exception) {
        }
        return uri.lastPathSegment?.substringAfterLast('/') ?: "Sonnerie choisie"
    }

    /** Copie le MP3 en interne. Retourne le fichier, ou null + motif. */
    fun copyToInternal(ctx: Context, uri: Uri, alarmId: Int): Pair<File?, String?> {
        val dir = File(ctx.filesDir, "ringtones").apply { mkdirs() }
        val dest = File(dir, "alarm-$alarmId.mp3")
        val tmp = File(dir, "alarm-$alarmId.tmp")
        var lastError: Exception? = null
        for (open in openStrategies(ctx, uri)) {
            try {
                val input = open() ?: continue
                var total = 0L
                var tooBig = false
                input.use { stream ->
                    tmp.outputStream().use { output ->
                        val buffer = ByteArray(32768)
                        while (true) {
                            val read = stream.read(buffer)
                            if (read < 0) break
                            total += read
                            if (total > MAX_BYTES) {
                                tooBig = true
                                break
                            }
                            output.write(buffer, 0, read)
                        }
                    }
                }
                if (tooBig) {
                    tmp.delete()
                    return null to "fichier trop volumineux (40 Mio maximum)"
                }
                if (tmp.length() == 0L) {
                    lastError = java.io.IOException("fichier vide")
                    continue
                }
                if (!tmp.renameTo(dest)) {
                    tmp.copyTo(dest, overwrite = true)
                    tmp.delete()
                }
                return dest to null
            } catch (e: Exception) {
                lastError = e
            }
        }
        tmp.delete()
        return null to (lastError?.message
            ?: lastError?.javaClass?.simpleName ?: "lecture impossible")
    }

    private fun openStrategies(
        ctx: Context,
        uri: Uri
    ): List<() -> java.io.InputStream?> {
        val resolver = ctx.contentResolver
        return listOf(
            {
                try {
                    resolver.takePersistableUriPermission(
                        uri, Intent.FLAG_GRANT_READ_URI_PERMISSION
                    )
                } catch (_: Exception) {
                }
                resolver.openInputStream(uri)
            },
            {
                resolver.openFileDescriptor(uri, "r")?.let {
                    FileInputStream(it.fileDescriptor)
                }
            },
            {
                val path = if (uri.scheme == "file") uri.path else uri.toString()
                externalFile(ctx, path)?.let { FileInputStream(it) }
            },
            {
                var path: String? = null
                try {
                    resolver.query(
                        uri,
                        arrayOf(android.provider.MediaStore.MediaColumns.DATA),
                        null, null, null
                    )?.use { c ->
                        if (c.moveToFirst()) {
                            val i = c.getColumnIndex(
                                android.provider.MediaStore.MediaColumns.DATA
                            )
                            if (i >= 0) path = c.getString(i)
                        }
                    }
                } catch (_: Exception) {
                }
                externalFile(ctx, path)?.let { FileInputStream(it) }
            }
        )
    }

    private fun externalFile(ctx: Context, path: String?): File? {
        if (path.isNullOrEmpty()) return null
        return try {
            val file = File(path).canonicalFile
            if (!file.isFile) return null
            val roots = mutableListOf<File>()
            @Suppress("DEPRECATION")
            Environment.getExternalStorageDirectory()
                ?.canonicalFile?.let { roots.add(it) }
            ctx.getExternalFilesDirs(null).filterNotNull().forEach { dir ->
                val root = dir.absolutePath.substringBefore("/Android/")
                if (root.isNotEmpty()) roots.add(File(root).canonicalFile)
            }
            val allowed = roots.any {
                file.path == it.path ||
                    file.path.startsWith(it.path + File.separator)
            }
            if (allowed) file else null
        } catch (_: Exception) {
            null
        }
    }
}
