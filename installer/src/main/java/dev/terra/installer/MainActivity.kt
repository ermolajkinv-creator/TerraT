package dev.terra.installer

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.SpannableString
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.widget.Button
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import kotlin.math.roundToInt

private const val PICK = 5401
private const val SAVE = 5402
private const val APK = "TikTok-TerraT.apk"
private const val FULL = LinearLayout.LayoutParams.MATCH_PARENT
private const val WRAP = LinearLayout.LayoutParams.WRAP_CONTENT

private enum class Step { READY, PICKING, SAVING, BUILDING, DONE, ERROR }

/** One job per activity task. Only the application context reaches the worker thread. */
private class Session {
    var step = Step.READY
    var source: Uri? = null
    var message = ""
    var render: (() -> Unit)? = null

    fun update(next: Step, text: String = "") {
        step = next
        message = text
        if (next != Step.SAVING) source = null
        render?.invoke()
    }

    fun build(app: Context, input: Uri, output: Uri) {
        update(Step.BUILDING, "Подготовка APK…")
        val ui = Handler(Looper.getMainLooper())
        Thread({
            try {
                val version = Assembler.build(app, input, output) { status ->
                    ui.post { if (step == Step.BUILDING) update(Step.BUILDING, status) }
                }
                ui.post { update(Step.DONE, version) }
            } catch (e: Throwable) {
                val reason = when (e) {
                    is IllegalArgumentException -> e.message?.take(400)
                    is SecurityException -> "Нет доступа к файлу. Выбери его заново."
                    is java.io.IOException -> "Проверь доступ к папке и свободное место на устройстве."
                    else -> null
                }
                ui.post { update(Step.ERROR, reason ?: "Проверь исходный APK и попробуй ещё раз.") }
            }
        }, "TerraT-Assembler").start()
    }

    // A worker survives rotation. Process death requires a new build, never a false success.
    fun restore(state: Bundle?) {
        if (state == null) return
        val saved = Step.values().firstOrNull { it.name == state.getString("step") } ?: return
        source = state.getString("source")?.let(Uri::parse)
        if (saved == Step.BUILDING) update(Step.ERROR, "Сборка прервалась. Выбери исходный файл ещё раз.")
        else update(saved, state.getString("message").orEmpty())
    }
}

@Suppress("DEPRECATION")
class MainActivity : Activity() {
    private val page = 0xff101015.toInt()
    private val ink = 0xfff6f3ff.toInt()
    private val muted = 0xffc1bdce.toInt()
    private val lilac = 0xffc9b5ff.toInt()
    private val lime = 0xffb0ef91.toInt()
    private val amber = 0xffffce89.toInt()
    private lateinit var session: Session
    private lateinit var status: TextView
    private lateinit var detail: TextView
    private lateinit var action: Button
    private lateinit var progress: ProgressBar

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        session = lastNonConfigurationInstance as? Session ?: Session().apply { restore(savedInstanceState) }
        window.statusBarColor = page
        window.navigationBarColor = page
        val root = FrameLayout(this).apply { setBackgroundColor(page) }
        if (Build.VERSION.SDK_INT >= 30) {
            window.setDecorFitsSystemWindows(false)
            root.setOnApplyWindowInsetsListener { view, insets ->
                val bars = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
                view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
                insets
            }
        }
        val scroll = ScrollView(this).apply {
            isFillViewport = true
            isVerticalScrollBarEnabled = false
            addView(content())
        }
        val maxWidth = dp(620)
        root.addView(scroll, FrameLayout.LayoutParams(FULL, FULL, Gravity.CENTER_HORIZONTAL))
        root.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            val w = root.width - root.paddingLeft - root.paddingRight
            val target = if (w > maxWidth) maxWidth else FULL
            if (scroll.layoutParams.width != target) {
                scroll.layoutParams = scroll.layoutParams.apply { width = target }
            }
        }
        setContentView(root)
        render()
    }

    override fun onStart() {
        super.onStart()
        session.render = ::render
        render()
    }

    override fun onStop() {
        session.render = null
        super.onStop()
    }

    override fun onRetainNonConfigurationInstance(): Any = session

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putString("step", session.step.name)
        outState.putString("message", session.message.take(1024))
        outState.putString("source", session.source?.toString())
        super.onSaveInstanceState(outState)
    }

    private fun picker(code: Int) {
        val pick = code == PICK
        val intent = Intent(if (pick) Intent.ACTION_OPEN_DOCUMENT else Intent.ACTION_CREATE_DOCUMENT)
            .addCategory(Intent.CATEGORY_OPENABLE)
            .putExtra(Intent.EXTRA_LOCAL_ONLY, true)
        // Some Android file managers label APKs as ZIP or application/octet-stream.
        intent.type = if (pick) "*/*" else "application/vnd.android.package-archive"
        if (!pick) intent.putExtra(Intent.EXTRA_TITLE, APK)
        session.update(if (pick) Step.PICKING else Step.SAVING)
        try {
            startActivityForResult(intent, code)
        } catch (_: Exception) {
            session.update(Step.ERROR, "Не удалось открыть системный выбор файлов.")
        }
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        val expected = when (session.step) {
            Step.PICKING -> PICK
            Step.SAVING -> SAVE
            else -> null
        }
        if (requestCode != expected) {
            super.onActivityResult(requestCode, resultCode, data)
            return
        }
        if (resultCode != RESULT_OK) return session.update(Step.READY)
        val file = data?.data
        if (file == null || file.scheme != "content" || file.authority.isNullOrBlank()) {
            return session.update(Step.ERROR, "Выбери локальный файл через системное меню.")
        }
        if (requestCode == PICK) {
            session.source = file
            picker(SAVE)
        } else {
            val source = session.source
            if (source == null || source == file) {
                return session.update(Step.ERROR, "Для результата нужен отдельный файл.")
            }
            session.build(applicationContext, source, file)
        }
    }

    private fun render() {
        val state = session.step
        val busy = state == Step.BUILDING
        val success = state == Step.DONE
        val failed = state == Step.ERROR
        status.setTextColor(if (failed) amber else if (success) lime else ink)
        status.text = when (state) {
            Step.READY -> "Сборка APK"
            Step.PICKING -> "Выбор исходного файла"
            Step.SAVING -> "Куда сохранить APK?"
            Step.BUILDING -> "Идёт сборка"
            Step.DONE -> "Сборка готова"
            Step.ERROR -> "Не удалось собрать APK"
        }
        detail.text = when (state) {
            Step.READY -> "Выбери оригинальный универсальный APK TikTok, затем папку для результата."
            Step.PICKING -> "Подойдёт один APK без дополнительных частей."
            Step.SAVING -> "Предлагаемое имя файла — $APK"
            Step.DONE -> listOf(session.message, "APK сохранён в выбранной папке. Открой его вручную для установки.")
                .filter { it.isNotBlank() }.joinToString("\n")
            else -> session.message
        }
        progress.visibility = if (busy) View.VISIBLE else View.GONE
        action.visibility = if (busy) View.GONE else View.VISIBLE
        action.isEnabled = success || failed || state == Step.READY
        action.text = if (success) "Собрать ещё раз" else if (failed) "Попробовать снова" else "Выбрать APK TikTok"
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).roundToInt()
    private fun box(radius: Int, color: Int) = GradientDrawable().apply {
        cornerRadius = dp(radius).toFloat()
        setColor(color)
    }
    private fun params(top: Int = 0, w: Int = FULL, h: Int = WRAP) =
        LinearLayout.LayoutParams(w, h).apply { topMargin = dp(top) }
    private fun label(value: String, sp: Int, color: Int, bold: Boolean = false) = TextView(this).apply {
        text = value
        textSize = sp.toFloat()
        setTextColor(color)
        setLineSpacing(dp(2).toFloat(), 1f)
        if (bold) typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    }
    private fun column(pad: Int) = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(pad), dp(pad), dp(pad), dp(pad))
    }

    private fun content(): View = column(20).apply {
        gravity = Gravity.CENTER_VERTICAL
        addView(LinearLayout(context).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(ImageView(context).apply {
                setImageResource(R.drawable.terrat)
            }, params(0, dp(44), dp(44)))
            addView(label("TerraT", 21, ink, true), params(0, 0).apply {
                weight = 1f
                marginStart = dp(10)
            })
            addView(label("●  Локально", 13, lime, true).apply {
                setPadding(dp(13), dp(7), dp(13), dp(7))
                background = box(24, 0xff203022.toInt())
            })
        }, params(4))
        addView(label("", 33, ink, true).apply {
            text = SpannableString("TikTok с TerraT").apply {
                setSpan(ForegroundColorSpan(lilac), 9, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
        }, params(26))
        addView(label("Встрой модуль без root и без отправки файлов в сеть.", 16, muted), params(5))
        addView(column(20).apply {
            background = GradientDrawable(GradientDrawable.Orientation.TL_BR,
                intArrayOf(0xff302944.toInt(), 0xff211e2c.toInt())).apply {
                cornerRadius = dp(26).toFloat()
                setStroke(dp(1), 0xff433957.toInt())
            }
            status = label("", 21, ink, true)
            addView(status, params())
            detail = label("", 15, 0xffd9d2ec.toInt()).apply {
                accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
            }
            addView(detail, params(6))
            progress = ProgressBar(context, null, android.R.attr.progressBarStyleHorizontal).apply {
                isIndeterminate = true
                indeterminateTintList = ColorStateList.valueOf(lilac)
            }
            addView(progress, params(18, FULL, dp(10)))
            action = Button(context).apply {
                isAllCaps = false
                textSize = 16f
                typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                minimumHeight = dp(54)
                setTextColor(0xff23163c.toInt())
                setPadding(dp(14), dp(12), dp(14), dp(12))
                background = RippleDrawable(ColorStateList.valueOf(0x33231442), box(28, lilac), null)
                setOnClickListener { picker(PICK) }
            }
            addView(action, params(18))
        }, params(22))
        addView(column(18).apply {
            background = box(22, 0xff29231e.toInt())
            addView(label("Перед установкой", 17, amber, true))
            addView(label("Split APK, XAPK и APKS не поддерживаются. Подпись изменится, поэтому установка поверх оригинала может не пройти. Заранее сохрани черновики.",
                15, 0xffeadac6.toInt()), params(6))
            addView(label("Для обновлений сохрани эту установку TerraT и её данные. Здесь хранится ключ подписи.",
                15, 0xffeadac6.toInt()), params(8))
        }, params(14))
        addView(label("Где найти TerraT", 16, ink, true), params(22))
        addView(label("В TikTok нажми плавающую кнопку TerraT или открой «Настройки и конфиденциальность» → TerraT.",
            15, muted), params(5))
    }
}
