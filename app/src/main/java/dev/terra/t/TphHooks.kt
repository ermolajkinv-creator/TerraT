package dev.terra.t

import android.content.Context
import dalvik.system.DexClassLoader
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import java.io.File
import java.io.FileOutputStream
import java.lang.reflect.Modifier

/** Loaded only inside the Xposed host process, never by the standalone importer. */
internal object TphHooks {
    fun install(ctx: Context, loader: ClassLoader, archive: TphArchive, dir: File) {
        val id = archive.info.id
        val greeting = try {
            archive.dex?.let { code ->
                val rule = archive.rules.first { it.owner == Tph.GREETING }
                decorate(code, dir, rule.value as String)
            }
        } catch (e: Throwable) {
            Logbook.error(ctx, "TPH/$id/dex", e)
            return
        }
        archive.rules.forEach { rule ->
            try {
                val cls = if (rule.owner == Tph.GREETING) Greeting::class.java
                    else Class.forName(rule.owner, false, loader)
                val m = cls.getDeclaredMethod(rule.method)
                require(m.returnType == rule.result && !Modifier.isAbstract(m.modifiers))
                val result = if (rule.owner == Tph.GREETING && greeting != null) greeting else rule.value
                XposedBridge.hookMethod(m, object : XC_MethodHook() {
                    override fun beforeHookedMethod(param: MethodHookParam) {
                        try {
                            if (rule.type == "before" || rule.type == "replace") param.result = result
                        } catch (e: Throwable) {
                            Logbook.error(ctx, "TPH/$id/before", e)
                        }
                    }
                    override fun afterHookedMethod(param: MethodHookParam) {
                        try {
                            if (rule.type == "after" && !param.hasThrowable()) param.result = result
                        } catch (e: Throwable) {
                            Logbook.error(ctx, "TPH/$id/after", e)
                        }
                    }
                })
                Logbook.info(ctx, "TPH $id • " + rule.method)
            } catch (e: Throwable) {
                Logbook.error(ctx, "TPH/$id/" + rule.method, e)
            }
        }
    }

    /**
     * Trusted local code runs once at startup. No application context, feed contents or
     * account data are passed to it. A class loader is not a security sandbox.
     */
    private fun decorate(bytes: ByteArray, dir: File, text: String): String {
        val f = File.createTempFile("tph-", ".dex", dir)
        try {
            FileOutputStream(f).use { writer ->
                // Android 14 requires dynamically loaded files to be read-only before writing.
                check(f.setReadOnly())
                writer.write(bytes)
                writer.fd.sync()
            }
            check(Tph.hash(f.readBytes()) == Tph.hash(bytes))
            val classLoader = DexClassLoader(f.path, dir.path, null, Context::class.java.classLoader)
            val cls = Class.forName("terrat.plugin.Patch", false, classLoader)
            check(cls.classLoader === classLoader)
            val method = cls.getDeclaredMethod("transform", String::class.java)
            require(Modifier.isStatic(method.modifiers) && method.returnType == String::class.java)
            return (method.invoke(null, text) as String).take(1024)
        } finally {
            f.delete()
        }
    }
}
