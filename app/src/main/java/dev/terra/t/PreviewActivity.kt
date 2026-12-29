package dev.terra.t

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import kotlin.math.roundToInt

/** Runs in TerraT's own sandbox. No Xposed bridge is needed for this activity. */
class PreviewActivity : Activity() {
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        val accent = if (Build.VERSION.SDK_INT >= 31) getColor(android.R.color.system_accent1_600)
            else 0xff6352bd.toInt()
        fun dp(n: Int) = (resources.displayMetrics.density * n).roundToInt()
        val body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(32), dp(48), dp(32), dp(48))
        }
        body.addView(TextView(this).apply {
            text = "TerraT"
            textSize = 34f
            setTextColor(Color.WHITE)
            setTypeface(typeface, Typeface.BOLD)
        })
        body.addView(TextView(this).apply {
            text = "Здесь можно примерить оформление и подготовить настройки. " +
                "Чтобы применить их в TikTok, экспортируй JSON и импортируй его через кнопку TerraT внутри TikTok."
            textSize = 16f
            gravity = Gravity.CENTER
            setTextColor(0xffc7c4d2.toInt())
            setPadding(0, dp(12), 0, dp(24))
            maxWidth = dp(448)
        })
        body.addView(Button(this).apply {
            text = "Открыть настройки"
            isAllCaps = false
            textSize = 16f
            setTextColor(Color.WHITE)
            minHeight = dp(52)
            background = GradientDrawable().apply {
                cornerRadius = dp(26).toFloat()
                setColor(accent)
            }
            setPadding(dp(24), 0, dp(24), 0)
            setOnClickListener { Panel.show(this@PreviewActivity, true) }
        })
        setContentView(ScrollView(this).apply {
            isFillViewport = true
            setBackgroundColor(Color.BLACK)
            addView(body)
        })
        Panel.show(this, true)
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        if (!Actions.result(this, requestCode, resultCode, data)) {
            super.onActivityResult(requestCode, resultCode, data)
        }
    }

    override fun onDestroy() {
        Panel.dismiss(this)
        super.onDestroy()
    }
}
