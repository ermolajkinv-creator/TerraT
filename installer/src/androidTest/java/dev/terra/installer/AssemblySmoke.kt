package dev.terra.installer

import android.app.Activity
import android.app.Instrumentation
import android.net.Uri
import android.os.Bundle
import android.util.Log
import java.io.File

/** Device-only smoke test. Supply a local, offline fixture in the test application's files folder. */
class AssemblySmoke : Instrumentation() {
    override fun onCreate(arguments: Bundle?) {
        super.onCreate(arguments)
        start()
    }
    override fun onStart() {
        val dir = targetContext.filesDir
        val report = Bundle()
        val code = try {
            val src = Uri.fromFile(File(dir, "fixture.apk"))
            val result = Uri.fromFile(File(dir, "fixture-result.apk"))
            val version = Assembler.build(targetContext, src, result) { Log.i("TerraTest", it) }
            report.putString("result", "Assembled $version")
            Activity.RESULT_OK
        } catch (e: Throwable) {
            report.putString("failure", Log.getStackTraceString(e).take(4500))
            Activity.RESULT_CANCELED
        }
        finish(code, report)
    }
}
