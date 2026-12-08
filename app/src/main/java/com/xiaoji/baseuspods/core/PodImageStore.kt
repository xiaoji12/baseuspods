package com.xiaoji.baseuspods.core

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.SharedPreferences
import android.database.Cursor
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.ParcelFileDescriptor
import com.xiaoji.baseuspods.BuildConfig
import com.xiaoji.baseuspods.R
import java.io.File

enum class ArtworkSlot(val prefKey: String, val fileName: String, val fallbackRes: Int) {
    BOX("art_box", "custom_box.webp", R.drawable.img_box),
    LEFT("art_left", "custom_left.webp", R.drawable.img_left),
    RIGHT("art_right", "custom_right.webp", R.drawable.img_right),
}

object PodImageStore {
    const val AUTHORITY = "${BuildConfig.APPLICATION_ID}.podimages"

    fun imageDir(context: Context): File = File(context.filesDir, "artwork").apply { mkdirs() }

    fun saveCustomImage(context: Context, prefs: SharedPreferences, slot: ArtworkSlot, sourceUri: Uri): Boolean {
        return runCatching {
            val raw = context.contentResolver.openInputStream(sourceUri)?.use { BitmapFactory.decodeStream(it) }
                ?: return false
            val maxDim = 480
            val bmp = if (raw.width > maxDim || raw.height > maxDim) {
                val scale = maxDim.toFloat() / maxOf(raw.width, raw.height)
                Bitmap.createScaledBitmap(raw, (raw.width * scale).toInt().coerceAtLeast(1), (raw.height * scale).toInt().coerceAtLeast(1), true)
            } else {
                raw
            }
            val dst = File(imageDir(context), slot.fileName)
            dst.outputStream().use { out ->
                bmp.compress(Bitmap.CompressFormat.WEBP_LOSSY, 88, out)
            }
            if (bmp !== raw) bmp.recycle()
            raw.recycle()
            prefs.edit().putString(slot.prefKey, slot.fileName).apply()
            true
        }.getOrDefault(false)
    }

    fun resetAll(context: Context, prefs: SharedPreferences) {
        val editor = prefs.edit()
        ArtworkSlot.entries.forEach { slot ->
            File(imageDir(context), slot.fileName).delete()
            editor.remove(slot.prefKey)
        }
        editor.apply()
    }

    fun loadLocalBitmap(context: Context, prefs: SharedPreferences, slot: ArtworkSlot): Bitmap? {
        val customName = prefs.getString(slot.prefKey, null)
        if (!customName.isNullOrBlank()) {
            val f = File(imageDir(context), customName)
            if (f.isFile) BitmapFactory.decodeFile(f.absolutePath)?.let { return it }
        }
        return BitmapFactory.decodeResource(context.resources, slot.fallbackRes)
    }

    /** Cross-process loader used from system Bluetooth/Xiaomi processes via PodImageProvider. */
    fun loadRemoteBitmap(context: Context, prefs: SharedPreferences, slot: ArtworkSlot): Bitmap? {
        val customName = runCatching { prefs.getString(slot.prefKey, null) }.getOrNull()
        if (!customName.isNullOrBlank()) {
            val uri = Uri.parse("content://$AUTHORITY/$customName")
            val custom = runCatching {
                context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) }
            }.getOrNull()
            if (custom != null) return custom
        }
        val modCtx = runCatching {
            context.createPackageContext(BuildConfig.APPLICATION_ID, Context.CONTEXT_IGNORE_SECURITY)
        }.getOrNull() ?: return null
        return BitmapFactory.decodeResource(modCtx.resources, slot.fallbackRes)
    }
}

class PodImageProvider : ContentProvider() {
    override fun onCreate(): Boolean = true

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor? {
        if (mode != "r") throw SecurityException("Read-only")
        val ctx = context ?: return null
        val name = uri.lastPathSegment ?: return null
        if (ArtworkSlot.entries.none { it.fileName == name }) return null
        val dir = PodImageStore.imageDir(ctx)
        val file = File(dir, name).canonicalFile
        if (!file.path.startsWith(dir.canonicalPath) || !file.isFile) return null
        return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
    }

    override fun getType(uri: Uri): String = "image/webp"
    override fun query(u: Uri, p: Array<out String>?, s: String?, sa: Array<out String>?, so: String?): Cursor? = null
    override fun insert(u: Uri, v: ContentValues?): Uri? = null
    override fun delete(u: Uri, s: String?, sa: Array<out String>?): Int = 0
    override fun update(u: Uri, v: ContentValues?, s: String?, sa: Array<out String>?): Int = 0
}
