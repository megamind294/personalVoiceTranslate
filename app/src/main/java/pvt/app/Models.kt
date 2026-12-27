package pvt.app

import android.content.Context
import android.net.Uri
import java.io.File
import java.security.MessageDigest
import java.util.zip.ZipInputStream

object Native {
    init { System.loadLibrary("interpreter") }
    private external fun call(op: Int, data: ByteArray, audio: ShortArray?, threads: Int): ByteArray
    fun run(op: Int, text: String = "", audio: ShortArray? = null, threads: Int = 2) =
        call(op, text.toByteArray(), audio, threads).decodeToString()
}

class Models(private val context: Context) {
    val root = File(context.filesDir, "models")
    private val backup = File(context.filesDir, "previous")
    private val hashes = context.assets.open("checksums").bufferedReader().useLines { lines ->
        lines.map { listOf(it.substringBeforeLast(' '),it.substringAfterLast(' ')) }.groupBy({it[0]}, {it[1]})
    }
    init { if (!root.exists()) backup.renameTo(root) }
    fun verify(folder: File = root): String {
        var profile = ""
        for ((path, expected) in hashes) {
            val digest = MessageDigest.getInstance("SHA-256")
            File(folder,path).inputStream().use { input ->
                val buffer = ByteArray(65536)
                while (true) {
                    val n = input.read(buffer)
                    if (n < 0) break
                    digest.update(buffer,0,n)
                }
            }
            val hash = digest.digest().joinToString("") { "%02x".format(it) }
            require(hash in expected)
            if (path == "speech.bin") profile = if (hash == expected.first()) "Tiny" else "Base"
        }
        return profile
    }
    fun delete() { Piper.unload(); backup.deleteRecursively(); root.deleteRecursively() }
    fun install(uri: Uri, progress: (Int) -> Unit): String {
        val stage = File(context.filesDir,"staging")
        stage.deleteRecursively()
        require(context.filesDir.usableSpace > 320_000_000)
        try {
            ZipInputStream(requireNotNull(context.contentResolver.openInputStream(uri))).use { zip ->
                val seen = mutableSetOf<String>()
                var bytes = 0L
                val buffer = ByteArray(65536)
                while (true) {
                    val name = zip.nextEntry?.name ?: break
                    require(name in hashes && seen.add(name))
                    val file = File(stage,name)
                    file.parentFile?.mkdirs()
                    file.outputStream().use { out ->
                        while (true) {
                            val n = zip.read(buffer)
                            if (n < 0) break
                            bytes += n
                            require(bytes <= 300_000_000)
                            out.write(buffer,0,n)
                        }
                    }
                    progress((bytes/1000000).toInt())
                }
            }
            val profile = verify(stage)
            Piper.unload()
            backup.deleteRecursively()
            if (root.exists()) check(root.renameTo(backup))
            if (!stage.renameTo(root)) {
                backup.renameTo(root)
                error("Installation failed")
            }
            backup.deleteRecursively()
            return profile
        } finally { stage.deleteRecursively() }
    }
}
