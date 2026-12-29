// SPDX-License-Identifier: GPL-3.0-only
package dev.terra.installer

import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.util.AtomicFile
import android.util.Base64
import android.util.Log
import org.bouncycastle.asn1.x500.X500Name
import org.bouncycastle.cert.jcajce.JcaX509CertificateConverter
import org.bouncycastle.cert.jcajce.JcaX509v3CertificateBuilder
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder
import org.lsposed.lspatch.share.Constants
import org.lsposed.patch.LSPatch
import org.lsposed.patch.util.Logger
import java.io.File
import java.math.BigInteger
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Date
import java.util.zip.ZipFile

/** The installer signs only local, user-selected packages. No master signing key is distributed. */
object Assembler {
    private const val ALIAS = "local"
    private const val MODULE = "TerraT-lspatch.apk"
    private const val MAX_BYTES = 800L * 1024 * 1024
    private val targets = setOf("com.zhiliaoapp.musically", "com.ss.android.ugc.trill")

    private fun save(file: File, data: ByteArray) {
        val atomic = AtomicFile(file)
        val out = atomic.startWrite()
        try {
            out.write(data)
            atomic.finishWrite(out)
        } catch (e: Throwable) {
            atomic.failWrite(out)
            throw e
        }
    }

    private fun localSigning(ctx: Context): Pair<File, String> {
        val store = File(ctx.noBackupFilesDir, "local.bks")
        val secret = File(ctx.noBackupFilesDir, "local.pass")
        if (store.exists()) {
            check(secret.isFile)
            return store to secret.readText()
        }
        val random = SecureRandom()
        val password = Base64.encodeToString(ByteArray(32).also(random::nextBytes), Base64.NO_WRAP)
        val keys = KeyPairGenerator.getInstance("RSA").apply { initialize(2048, random) }.generateKeyPair()
        val issuer = X500Name("CN=TerraT Local")
        val now = System.currentTimeMillis()
        val builder = JcaX509v3CertificateBuilder(issuer, BigInteger(128, random).add(BigInteger.ONE),
            Date(now - 86400000L), Date(now + 30L * 365 * 86400000L), issuer, keys.public)
        val signer = JcaContentSignerBuilder("SHA256withRSA").build(keys.private)
        val cert = JcaX509CertificateConverter().getCertificate(builder.build(signer))
        val data = java.io.ByteArrayOutputStream()
        KeyStore.getInstance(KeyStore.getDefaultType()).apply {
            load(null, null)
            setKeyEntry(ALIAS, keys.private, password.toCharArray(), arrayOf(cert))
            store(data, password.toCharArray())
        }
        save(secret, password.toByteArray())
        save(store, data.toByteArray())
        return store to password
    }

    private fun digest(stream: java.io.InputStream) = stream.use {
        val md = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(128 * 1024)
        while (true) {
            val n = it.read(buffer)
            if (n < 0) break
            md.update(buffer, 0, n)
        }
        md.digest()
    }

    @Suppress("DEPRECATION")
    @Synchronized fun build(context: Context, input: Uri, output: Uri, progress: (String) -> Unit): String {
        require(input != output) { "Выбери другое имя для результата." }
        val dir = File(context.cacheDir, "assemble")
        if (dir.exists()) check(dir.deleteRecursively())
        check(dir.mkdirs())
        val source = File(dir, "source.apk")
        val module = File(dir, "module.apk")
        val result = File(dir, "output.apk")
        try {
            progress("Проверяю APK")
            context.contentResolver.openInputStream(input)!!.use { src ->
                source.outputStream().use { out ->
                    val buf = ByteArray(256 * 1024)
                    var size = 0L
                    while (true) {
                        val n = src.read(buf)
                        if (n == -1) break
                        size += n
                        require(size <= MAX_BYTES) { "Размер APK превышает 800 МиБ." }
                        out.write(buf, 0, n)
                    }
                }
            }
            // Android 9 and 10 only collect archive certificates when GET_SIGNATURES is also set.
            val flags = PackageManager.GET_SIGNATURES or PackageManager.GET_SIGNING_CERTIFICATES or PackageManager.GET_META_DATA
            val pm = context.packageManager
            val pkg = pm.getPackageArchiveInfo(source.path, flags)
            require(pkg != null && pkg.packageName in targets && pkg.signingInfo != null) {
                "Выбери целый подписанный APK TikTok, без XAPK, APKS и ZIP."
            }
            require(pkg.splitNames.isNullOrEmpty() &&
                pkg.applicationInfo?.metaData?.getBoolean("com.android.vending.splits.required", false) != true) {
                "Для этой сборки нужны split-файлы. Выбери единый APK TikTok."
            }
            ZipFile(source).use { zip ->
                require(zip.getEntry("classes.dex") != null && zip.getEntry("AndroidManifest.xml") != null) {
                    "Проверь, что выбран основной APK."
                }
                require(zip.getEntry(Constants.ORIGINAL_APK_ASSET_PATH) == null) {
                    "Этот APK уже обработан LSPatch. Выбери оригинал."
                }
            }
            require(dir.usableSpace > 2 * source.length() + 64L * 1024 * 1024) {
                "Недостаточно места для сборки. Освободи место и повтори."
            }
            progress("Готовлю подпись на устройстве")
            val (key, secret) = localSigning(context)
            context.assets.open(MODULE).use { src -> module.outputStream().use { src.copyTo(it) } }
            progress("Встраиваю TerraT в TikTok")
            val logger = object : Logger() {
                override fun d(msg: String?) {}
                override fun i(msg: String?) {}
                override fun e(msg: String?) { Log.w("TerraT", "LSPatch reported an error") }
            }
            // Portable mode. The host keeps its package, permissions and version code.
            LSPatch(logger, source.path, "-m", module.path, "-k", key.path, secret, ALIAS, secret)
                .patch(source, result)
            progress("Проверяю результат")
            ZipFile(result).use { zip ->
                val embedded = zip.getEntry(Constants.EMBEDDED_MODULES_ASSET_PATH + "dev.terra.t.apk")
                check(embedded != null && digest(zip.getInputStream(embedded)).contentEquals(digest(module.inputStream())))
                check(zip.getEntry(Constants.ORIGINAL_APK_ASSET_PATH)?.size == source.length())
                check(zip.getEntry(Constants.LOADER_DEX_ASSET_PATH) != null)
            }
            val outInfo = pm.getPackageArchiveInfo(result.path, flags)
            check(outInfo?.packageName == pkg.packageName && outInfo.longVersionCode == pkg.longVersionCode &&
                outInfo.signingInfo != null)
            progress("Сохраняю TikTok-TerraT.apk")
            result.inputStream().use { from ->
                checkNotNull(context.contentResolver.openOutputStream(output, "wt")).use { to ->
                    check(from.copyTo(to, 256 * 1024) == result.length())
                }
            }
            return pkg.versionName ?: pkg.longVersionCode.toString()
        } catch (e: Throwable) {
            Log.e("TerraT", "Assembly failed: " + e.javaClass.name + " " + e.stackTrace.firstOrNull())
            if (e is IllegalArgumentException && e.message?.firstOrNull()?.let { it in 'А'..'Я' } == true) throw e
            throw IllegalArgumentException("Сборка не удалась. Проверь свободное место и совместимость APK. Код ${e.javaClass.simpleName}.", e)
        } finally { dir.deleteRecursively() }
    }
}
