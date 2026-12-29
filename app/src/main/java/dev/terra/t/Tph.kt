package dev.terra.t

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.nio.ByteBuffer
import java.security.MessageDigest
import java.util.zip.ZipInputStream
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener

data class PluginInfo(
    val id: String,
    val name: String,
    val version: String,
    val author: String,
    val description: String,
    val target: String,
    val hasDex: Boolean,
    val sha256: String,
    val enabled: Boolean = false
)

internal data class TphRule(
    val owner: String, val method: String, val type: String,
    val result: Class<*>, val value: Any
)

internal data class TphArchive(
    val info: PluginInfo, val rules: List<TphRule>, val dex: ByteArray?
) {
    fun matches(version: String) = info.target == "*" ||
        (if (info.target.endsWith(".*")) version.startsWith(info.target.dropLast(1))
        else info.target == version)
}

/** The parser has no dependency on Android or Xposed. It never extracts a user-supplied path. */
internal object Tph {
    const val MAX_BYTES = 4 * 1024 * 1024
    const val GREETING = "dev.terra.t.Greeting"
    private const val AWEME = "com.ss.android.ugc.aweme.feed.model.Aweme"
    private const val VIDEO = "com.ss.android.ugc.aweme.feed.model.Video"
    private val idPattern = Regex("[A-Za-z][A-Za-z0-9_-]*(?:[.][A-Za-z0-9_-]+)*")
    private val targets = mapOf(
        "${GREETING}.text" to String::class.java,
        "${AWEME}.isAd" to Boolean::class.javaPrimitiveType!!,
        "${AWEME}.getDesc" to String::class.java,
        "${AWEME}.getAwemeType" to Int::class.javaPrimitiveType!!,
        "${VIDEO}.getDuration" to Int::class.javaPrimitiveType!!
    )
    private val limits = mapOf(
        "manifest.json" to 16384, "hooks.json" to 65536, "patch.dex" to 3 * 1024 * 1024
    )

    fun checkId(id: String) {
        require(id.length in 1..64 && idPattern.matches(id)) { "Некорректный id плагина" }
    }

    fun read(input: InputStream, max: Int = MAX_BYTES): ByteArray {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        while (true) {
            val n = input.read(buffer)
            if (n < 0) return out.toByteArray()
            require(n > 0 && n <= max - out.size()) { "Превышен размер файла .tph" }
            out.write(buffer, 0, n)
        }
    }

    fun hash(bytes: ByteArray): String = MessageDigest.getInstance("SHA-256")
        .digest(bytes).joinToString("") { (it.toInt() and 255).toString(16).padStart(2, '0') }

    private fun json(raw: ByteArray): Any {
        val decoded = Charsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(raw)).toString()
        val reader = JSONTokener(decoded)
        val value = reader.nextValue()
        require(reader.nextClean().code == 0) { "Лишние данные в JSON" }
        return value
    }

    private fun JSONObject.text(key: String, limit: Int): String {
        val s = opt(key) as? String
        require(s != null && s.isNotBlank() && s.length <= limit && '\u0000' !in s) {
            "Проверь поле $key"
        }
        return s
    }

    private fun rule(o: JSONObject): TphRule {
        val owner = o.text("class", 160)
        val method = o.text("method", 80)
        val type = o.text("type", 12)
        require(type in setOf("before", "after", "replace")) { "Неизвестный тип хука" }
        require(o.keys().asSequence().all { it in setOf("class", "method", "type", "value", "block") })
        val result = requireNotNull(targets["$owner.$method"]) { "Метод не входит в список UI-хуков" }
        val block = o.opt("block") ?: false
        require(block is Boolean && !(block && (type == "after" || o.has("value")))) {
            "block разрешён только для before и replace без value"
        }
        val raw = if (block) "" else o.text("value", 1024)
        val payload = raw.substringAfter(':', "")
        val v: Any = when (result) {
            Boolean::class.javaPrimitiveType -> if (block) false else {
                require(raw.startsWith("boolean:"))
                payload.toBooleanStrict()
            }
            Int::class.javaPrimitiveType -> if (block) 0 else {
                require(raw.startsWith("int:"))
                payload.toInt()
            }
            else -> if (block) "" else {
                require(raw.startsWith("string:"))
                payload
            }
        }
        return TphRule(owner, method, type, result, v)
    }

    fun parse(bytes: ByteArray): TphArchive {
        require(bytes.size in 1..MAX_BYTES)
        val files = mutableMapOf<String, ByteArray>()
        ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                val max = requireNotNull(limits[entry.name]) { "В .tph есть посторонний файл" }
                require(!entry.isDirectory && entry.name !in files && entry.size <= max) {
                    "Повтор или превышен лимит файла"
                }
                files[entry.name] = read(zip, max)
                zip.closeEntry()
            }
        }
        val manifest = json(requireNotNull(files["manifest.json"]) { "Нет manifest.json" }) as JSONObject
        val id = manifest.text("id", 64).also(::checkId)
        val target = manifest.text("target_version", 64)
        require(target == "*" || target.matches(Regex("[A-Za-z0-9_-]+(?:[.][A-Za-z0-9_-]+)*(?:[.][*])?"))) {
            "Некорректная версия приложения"
        }
        val dex = files["patch.dex"]
        if (dex != null) {
            require(dex.size >= 112 && dex.take(4).toByteArray().contentEquals("dex\n".toByteArray())) {
                "Повреждён заголовок patch.dex"
            }
        }
        val info = PluginInfo(
            id, manifest.text("name", 80), manifest.text("version", 40), manifest.text("author", 80),
            manifest.text("description", 800), target, dex != null, hash(bytes)
        )
        val hooks = json(requireNotNull(files["hooks.json"]) { "Нет hooks.json" }) as JSONArray
        require(hooks.length() in 1..32) { "Укажи от 1 до 32 правил" }
        val rules = List(hooks.length()) { rule(hooks.getJSONObject(it)) }
        require(rules.distinctBy { it.owner to it.method }.size == rules.size) { "Повтор метода" }
        if (dex != null) require(rules.any { it.owner == GREETING }) {
            "Для patch.dex нужно правило Greeting.text"
        }
        return TphArchive(info, rules, dex)
    }
}
