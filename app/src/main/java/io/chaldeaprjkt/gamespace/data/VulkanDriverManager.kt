/*
 * Copyright (C) 2024-2026 Lunaris AOSP
 * SPDX-License-Identifier: Apache-2.0
 */

package io.chaldeaprjkt.gamespace.data

import android.app.ActivityManager
import android.app.IGameManagerService
import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.ParcelFileDescriptor
import android.os.ServiceManager
import android.os.SystemProperties
import android.provider.OpenableColumns
import com.android.internal.util.lunaris.GameDriverUtils
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipException
import java.util.zip.ZipFile
import javax.inject.Inject
import javax.inject.Singleton
import org.json.JSONObject

data class VulkanDriver(val id: String, val name: String)

@Singleton
class VulkanDriverManager @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private val service: IGameManagerService
        get() = IGameManagerService.Stub.asInterface(
            ServiceManager.getServiceOrThrow(Context.GAME_SERVICE)
        )

    val isSupported: Boolean =
        "arm64-v8a" in Build.SUPPORTED_64_BIT_ABIS &&
            (SystemProperties.get("ro.hardware.vulkan") == ADRENO ||
                SystemProperties.get("ro.hardware.egl") == ADRENO)

    fun getDrivers(): List<VulkanDriver> {
        val drivers = service.gameDrivers
        return drivers.keySet()
            .map { VulkanDriver(it, drivers.getString(it) ?: it) }
            .sortedBy { it.name.lowercase() }
    }

    fun importDriver(uri: Uri) {
        val source = File.createTempFile("driver", ".pkg", context.cacheDir)
        val library = File.createTempFile("driver", ".so", context.cacheDir)
        try {
            val input = context.contentResolver.openInputStream(uri)
                ?: throw IOException("Unable to open $uri")
            input.use { copy(it, source) }
            val fallbackName = displayName(uri)
            if (isZip(source)) {
                val name = try {
                    extract(source, library)
                } catch (e: ZipException) {
                    throw IllegalArgumentException("Invalid archive", e)
                }
                install(name ?: fallbackName, library)
            } else {
                install(fallbackName, source)
            }
        } finally {
            source.delete()
            library.delete()
        }
    }

    fun removeDriver(id: String) = service.removeGameDriver(id)

    fun canUseDriver(packageName: String): Boolean = try {
        val info = context.packageManager.getApplicationInfo(
            packageName, PackageManager.ApplicationInfoFlags.of(0)
        )
        info.primaryCpuAbi?.contains("64") != false &&
            !info.isPrivilegedApp &&
            (info.flags and ApplicationInfo.FLAG_SYSTEM == 0 ||
                info.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP != 0)
    } catch (_: PackageManager.NameNotFoundException) {
        false
    }

    fun getDriver(packageName: String): String? =
        GameDriverUtils.getDriver(context.contentResolver, packageName)

    fun setDriver(packageName: String, id: String?) =
        GameDriverUtils.setDriver(context.contentResolver, packageName, id)

    fun switchDriver(packageName: String, id: String?): Boolean {
        if (getDriver(packageName) == id) return false
        setDriver(packageName, id)
        context.getSystemService(ActivityManager::class.java)
            .forceStopPackageAsUser(packageName, ActivityManager.getCurrentUser())
        return true
    }

    private fun install(name: String, library: File) {
        ParcelFileDescriptor.open(library, ParcelFileDescriptor.MODE_READ_ONLY).use {
            service.installGameDriver(name, it)
        }
    }

    private fun extract(source: File, target: File): String? = ZipFile(source).use { zip ->
        val entries = zip.entries().asSequence().filterNot { it.isDirectory }.toList()
        val meta = entries.firstOrNull { it.fileName == META_FILE && it.size <= MAX_META_SIZE }
            ?.let { entry ->
                runCatching {
                    JSONObject(zip.getInputStream(entry).use { it.readBytes().decodeToString() })
                }.getOrNull()
            }
        val libraries = entries.filter { it.fileName.endsWith(".so") }
        val library = libraries.firstOrNull { it.fileName == meta?.optString("libraryName") }
            ?: libraries.firstOrNull { it.fileName.startsWith("vulkan.") }
            ?: libraries.singleOrNull()
            ?: throw IllegalArgumentException("No Vulkan driver in archive")
        zip.getInputStream(library).use { copy(it, target) }
        meta?.optString("name")?.takeIf { it.isNotBlank() }
    }

    private fun copy(input: InputStream, target: File) {
        target.outputStream().use { output ->
            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
            var total = 0L
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                total += read
                require(total <= MAX_FILE_SIZE) { "Driver is too large" }
                output.write(buffer, 0, read)
            }
        }
    }

    private fun isZip(file: File): Boolean = file.inputStream().use {
        it.read() == 'P'.code && it.read() == 'K'.code
    }

    private fun displayName(uri: Uri): String =
        context.contentResolver
            .query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { if (it.moveToFirst()) it.getString(0) else null }
            ?.substringBeforeLast('.')
            .orEmpty()

    private val ZipEntry.fileName: String
        get() = name.substringAfterLast('/')

    companion object {
        private const val ADRENO = "adreno"
        private const val META_FILE = "meta.json"
        private const val MAX_META_SIZE = 64 * 1024L
        private const val MAX_FILE_SIZE = 64 * 1024 * 1024L
    }
}
