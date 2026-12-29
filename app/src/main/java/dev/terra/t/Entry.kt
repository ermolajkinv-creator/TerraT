package dev.terra.t

import android.app.Activity
import android.app.Application
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.KeyEvent
import de.robv.android.xposed.IXposedHookLoadPackage
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.callbacks.XC_LoadPackage
import java.lang.reflect.Member
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import java.util.concurrent.atomic.AtomicBoolean

internal typealias Call = XC_MethodHook.MethodHookParam

internal object Hooks {
    fun on(ctx: Context?, m: Member, before: Boolean = false, callback: (Call) -> Unit) {
        val tag = m.declaringClass.simpleName + "." + m.name
        safely(ctx, "install/$tag") {
            XposedBridge.hookMethod(m, object : XC_MethodHook() {
                override fun beforeHookedMethod(param: MethodHookParam) {
                    if (before) safely(ctx, tag) { callback(param) }
                }
                override fun afterHookedMethod(param: MethodHookParam) {
                    if (!before) safely(ctx, tag) { if (!param.hasThrowable()) callback(param) }
                }
            })
        }
    }

    fun methods(ctx: Context, loader: ClassLoader, owner: String, filter: (Method) -> Boolean): List<Method> =
        safely(ctx, "discover/$owner") {
            Class.forName(owner, false, loader).declaredMethods.filter {
                !Modifier.isAbstract(it.modifiers) && !it.isBridge && filter(it)
            }
        }.orEmpty()
}

class Entry : IXposedHookLoadPackage {
    private val started = AtomicBoolean()

    override fun handleLoadPackage(lp: XC_LoadPackage.LoadPackageParam) {
        safely(null, "Entry") {
            if (lp.packageName !in setOf("com.zhiliaoapp.musically", "com.ss.android.ugc.trill") ||
                lp.processName != lp.packageName) return
            val attach = Application::class.java.getDeclaredMethod("attach", Context::class.java)
            Hooks.on(null, attach) { call ->
                val app = call.thisObject as? Application ?: return@on
                if (app.packageName != lp.packageName || !started.compareAndSet(false, true)) return@on
                val loader = app.classLoader
                Logbook.info(app, "TerraT · " + app.packageName)
                safely(app, "lifecycle") { app.registerActivityLifecycleCallbacks(Lifecycle()) }
                safely(app, "documents") { documents(app, loader) }
                safely(app, "shortcuts") { shortcuts(app) }
                safely(app, "feed") { Feed.install(app, loader) }
                safely(app, "privacy") { Privacy.install(app, loader) }
                safely(app, "media") { MediaHooks.install(app, loader) }
                safely(app, "TPH") { Plugins.load(app, loader) }
            }
        }
    }

    private fun documents(app: Application, loader: ClassLoader) {
        val methods = Hooks.methods(app, loader, Activity::class.java.name) {
            val types = it.parameterTypes
            it.name == "dispatchActivityResult" && types.size >= 4 &&
                types[0] == String::class.java && types[1] == Int::class.javaPrimitiveType &&
                types[2] == Int::class.javaPrimitiveType && types[3] == Intent::class.java
        }
        // Android may dispatch via a subclass without calling Activity.onActivityResult.
        // Observe the system dispatch first. Unrelated result codes pass through unchanged.
        for (m in methods) Hooks.on(app, m, true) { p ->
            if (p.args[0] == null) Actions.result(p.thisObject as Activity, p.args[1] as Int,
                p.args[2] as Int, p.args[3] as? Intent)
        }
        val fallback = Activity::class.java.getDeclaredMethod("onActivityResult",
            Int::class.javaPrimitiveType, Int::class.javaPrimitiveType, Intent::class.java)
        Hooks.on(app, fallback, true) { p ->
            Actions.result(p.thisObject as Activity, p.args[0] as Int, p.args[1] as Int, p.args[2] as? Intent)
        }
    }

    private fun shortcuts(app: Application) {
        var last = 0L
        var n = 0
        Hooks.on(app, Activity::class.java.getDeclaredMethod("dispatchKeyEvent", KeyEvent::class.java), true) { p ->
            val event = p.args[0] as? KeyEvent ?: return@on
            if (event.action != KeyEvent.ACTION_DOWN || event.repeatCount != 0 ||
                event.keyCode != KeyEvent.KEYCODE_VOLUME_UP) return@on
            n = if (event.eventTime - last in 1..500) n + 1 else 1
            last = event.eventTime
            if (n == 3) {
                n = 0
                Badge.recover(p.thisObject as Activity)
            }
        }
    }

    private class Lifecycle : Application.ActivityLifecycleCallbacks {
        override fun onActivityResumed(a: Activity) {
            safely(a, "attach badge") { Badge.attach(a) }
            safely(a, "attach feed") { Feed.attach(a) }
            safely(a, "attach menu") { HostMenu.attach(a) }
        }
        override fun onActivityPaused(a: Activity) {
            safely(a, "detach badge") { Badge.detach(a) }
            safely(a, "detach feed") { Feed.detach(a) }
            safely(a, "detach menu") { HostMenu.detach(a) }
        }
        override fun onActivityDestroyed(a: Activity) {
            onActivityPaused(a)
            safely(a, "close menu") { Panel.dismiss(a) }
        }
        override fun onActivityCreated(a: Activity, state: Bundle?) {}
        override fun onActivityStarted(a: Activity) {}
        override fun onActivityStopped(a: Activity) {}
        override fun onActivitySaveInstanceState(a: Activity, state: Bundle) {}
    }
}
