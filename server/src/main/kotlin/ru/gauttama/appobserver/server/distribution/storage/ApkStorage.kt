package ru.gauttama.appobserver.server.distribution.storage

import java.io.InputStream
import java.nio.file.Files
import java.nio.file.Path
import java.security.MessageDigest
import kotlin.io.path.exists
import kotlin.io.path.inputStream

interface ApkStorage {
    fun store(storageKey: String, bytes: ByteArray): StoredApk
    fun open(storageKey: String): InputStream
    fun exists(storageKey: String): Boolean
    fun delete(storageKey: String)
}

data class StoredApk(
    val storageKey: String,
    val sizeBytes: Long,
    val sha256: String,
)

class FileApkStorage(
    private val root: Path,
) : ApkStorage {
    init {
        Files.createDirectories(root)
    }

    override fun store(storageKey: String, bytes: ByteArray): StoredApk {
        require(storageKey.isNotBlank() && !storageKey.contains("..")) { "invalid storage key" }
        val target = root.resolve(storageKey).normalize()
        require(target.startsWith(root.normalize())) { "path escape" }
        Files.createDirectories(target.parent)
        Files.write(target, bytes)
        return StoredApk(
            storageKey = storageKey,
            sizeBytes = bytes.size.toLong(),
            sha256 = sha256(bytes),
        )
    }

    override fun open(storageKey: String): InputStream {
        val target = resolve(storageKey)
        require(target.exists()) { "apk not found" }
        return target.inputStream()
    }

    override fun exists(storageKey: String): Boolean = resolve(storageKey).exists()

    override fun delete(storageKey: String) {
        Files.deleteIfExists(resolve(storageKey))
    }

    private fun resolve(storageKey: String): Path {
        require(storageKey.isNotBlank() && !storageKey.contains("..")) { "invalid storage key" }
        val target = root.resolve(storageKey).normalize()
        require(target.startsWith(root.normalize())) { "path escape" }
        return target
    }

    companion object {
        fun sha256(bytes: ByteArray): String {
            val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
            return digest.joinToString("") { "%02x".format(it) }
        }

        fun fromEnv(testing: Boolean): FileApkStorage {
            val dir = System.getenv("APK_STORAGE_DIR")
                ?.takeIf { it.isNotBlank() }
                ?: if (testing) {
                    Files.createTempDirectory("apk-storage-test").toString()
                } else {
                    "data/apk"
                }
            return FileApkStorage(Path.of(dir))
        }
    }
}
