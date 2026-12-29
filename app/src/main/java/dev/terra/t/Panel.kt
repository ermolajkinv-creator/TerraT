// TerraT — host-independent settings. All dimensions below are in dp, text sizes in sp.
package dev.terra.t

import android.app.Activity
import android.app.AlertDialog
import android.app.Dialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Outline
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.os.Build
import android.text.InputFilter
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewOutlineProvider
import android.view.Window
import android.view.WindowManager
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import java.lang.ref.WeakReference
import java.util.Locale
import java.util.WeakHashMap
import java.util.concurrent.Executors
import kotlin.math.min
import kotlin.math.roundToInt

object Panel {
    // All map access and rendering happen on the activity's main thread.
    private val open = WeakHashMap<Activity, WeakReference<Sheet>>()
    internal val worker = Executors.newSingleThreadExecutor()

    fun show(a: Activity, preview: Boolean) = a.runOnUiThread {
        try {
            if (!a.isFinishing && !a.isDestroyed && open[a]?.get()?.dialog?.isShowing != true) {
                val sheet = Sheet(a, preview)
                sheet.dialog.setOnDismissListener {
                    sheet.closePrompt()
                    if (open[a]?.get() === sheet) open.remove(a)
                }
                sheet.start()
                open[a] = WeakReference(sheet)
            }
        } catch (e: Throwable) {
            Logbook.error(a, "Panel.show", e)
        }
    }

    fun reload(a: Activity) = a.runOnUiThread {
        open[a]?.get()?.let { it.safe { it.draw(true) } }
    }

    fun dismiss(a: Activity) = a.runOnUiThread {
        // Finishing/destroyed activities also need their dialogs dismissed.
        val sheet = open.remove(a)?.get() ?: return@runOnUiThread
        sheet.closePrompt()
        try {
            sheet.dialog.dismiss()
        } catch (e: Throwable) {
            Logbook.error(a, "Panel.dismiss", e)
        }
    }
}

internal data class Palette(val dark: Boolean, val oled: Boolean, val surface: Int,
                           val card: Int, val ink: Int, val hint: Int, val primary: Int,
                           val accent: Int, val tone: Int, val border: Int, val error: Int) {
    companion object {
        fun create(a: Activity): Palette {
            val oled = prefs(a).getBoolean("amoled", false)
            val dark = oled || (a.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
                Configuration.UI_MODE_NIGHT_YES
            fun system(id: Int, fallback: String): Int {
                if (Build.VERSION.SDK_INT >= 31) {
                    try {
                        return a.getColor(id)
                    } catch (e: Throwable) {
                        Logbook.error(a, "Panel.colors", e)
                    }
                }
                return Color.parseColor("#" + fallback)
            }
            val primary = system(android.R.color.system_accent1_600, "6352BD")
            val neutral = system(android.R.color.system_neutral1_10, "FCFAFF")
            val deep = system(android.R.color.system_neutral1_900, "1C1B22")
            val soft = system(android.R.color.system_accent1_100, "E9E3FF")
            val bright = system(android.R.color.system_accent1_200, "CBBFFF")
            return Palette(
                dark, oled,
                if (oled) Color.BLACK else if (dark) mix(deep, Color.BLACK, .35f) else mix(neutral, soft, .34f),
                if (oled) Color.BLACK else if (dark) deep else Color.WHITE,
                if (dark) neutral else deep,
                if (dark) mix(neutral, deep, .26f) else mix(deep, neutral, .29f),
                primary, if (dark) bright else primary,
                if (dark) mix(deep, bright, .16f) else soft,
                if (oled) 0xff1c1c1e.toInt() else mix(deep, neutral, if (dark) .15f else .88f),
                if (dark) 0xffffb4ab.toInt() else 0xffb3261e.toInt()
            )
        }

        private fun mix(a: Int, b: Int, ratio: Float): Int {
            fun blend(x: Int, y: Int) = (x + (y - x) * ratio).roundToInt()
            return Color.rgb(blend(Color.red(a), Color.red(b)), blend(Color.green(a), Color.green(b)),
                             blend(Color.blue(a), Color.blue(b)))
        }
    }
}

private const val FULL = LinearLayout.LayoutParams.MATCH_PARENT
private const val WRAP = LinearLayout.LayoutParams.WRAP_CONTENT

private class Sheet(private val a: Activity, private val preview: Boolean) {
    val dialog = Dialog(a, android.R.style.Theme_Material_Light_Dialog_NoActionBar)
    private var color = Palette.create(a)
    private val store = prefs(a)
    private val root = column()
    private val scroll = ScrollView(a).apply { isVerticalScrollBarEnabled = false }
    private var tab = 0
    private var generation = 0
    private fun dp(value: Int) = (value * a.resources.displayMetrics.density).roundToInt()
    private fun params(w: Int = FULL, h: Int = WRAP, weight: Float = 0f, top: Int = 0) =
        LinearLayout.LayoutParams(w, h, weight).apply { topMargin = dp(top) }
    private fun line() = LinearLayout(a).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        isBaselineAligned = false
    }
    private fun column() = LinearLayout(a).apply { orientation = LinearLayout.VERTICAL }
    private fun View.pad(horizontal: Int, vertical: Int) =
        setPadding(dp(horizontal), dp(vertical), dp(horizontal), dp(vertical))

    private fun shape(fill: Int, radius: Int = 24, stroke: Boolean = false) =
        GradientDrawable().apply {
            cornerRadius = dp(radius).toFloat()
            setColor(fill)
            if (stroke) setStroke(dp(1).coerceAtLeast(1), this@Sheet.color.border)
        }

    private fun label(str: String, size: Int = 15, fg: Int = color.ink, bold: Boolean = false) =
        TextView(a).apply {
            text = str
            setTextColor(fg)
            textSize = size.toFloat()
            setTypeface(Typeface.create(if (bold) "sans-serif-medium" else "sans-serif", Typeface.NORMAL))
            includeFontPadding = false
            setLineSpacing(0f, 1.12f)
        }

    private fun pill(str: String, filled: Boolean = false, small: Boolean = false,
                     action: () -> Unit): TextView {
        val bg = if (filled) color.primary else color.tone
        return label(str, if (small) 13 else 14, if (filled) Color.WHITE else color.accent, true).apply {
            gravity = Gravity.CENTER
            minHeight = dp(if (small) 42 else 48)
            background = RippleDrawable(ColorStateList.valueOf(0x24000000), shape(bg, 26), null)
            pad(if (small) 5 else 12, 8)
            isFocusable = true
            accessibilityDelegate = object : View.AccessibilityDelegate() {
                override fun onInitializeAccessibilityNodeInfo(v: View, n: android.view.accessibility.AccessibilityNodeInfo) {
                    super.onInitializeAccessibilityNodeInfo(v, n)
                    n.className = Button::class.java.name
                }
            }
            setOnClickListener { safe(action) }
        }
    }

    private fun LinearLayout.buttons(first: TextView, second: TextView) {
        addView(line().apply {
            addView(first, params(0, WRAP, 1f))
            addView(second, params(0, WRAP, 1f).apply { marginStart = dp(8) })
        }, params(top = 12))
    }

    private fun LinearLayout.card(title: String, body: LinearLayout.() -> Unit) {
        val card = column().apply {
            pad(16, 16)
            background = shape(color.card, 24, color.oled)
            addView(label(title, 19, color.accent, true), params())
            body()
        }
        addView(card, params(top = 12))
    }

    private fun LinearLayout.note(text: String) {
        addView(label(text, 14, color.hint), params(top = 8))
    }

    private fun LinearLayout.setting(title: String, key: String, detail: String = "") {
        val copy = column().apply {
            addView(label(title, 16, color.ink, true))
            if (detail.isNotEmpty()) addView(label(detail, 13, color.hint), params(top = 3))
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        }
        val sw = Switch(a).apply {
            contentDescription = if (detail.isEmpty()) title else "$title. $detail"
            isChecked = store.getBoolean(key, false)
            minHeight = dp(48)
            val states = arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf())
            thumbTintList = ColorStateList(states, intArrayOf(color.accent, color.hint))
            trackTintList = ColorStateList(states, intArrayOf((color.accent and 0xffffff) or 0x66000000, color.border))
            setOnCheckedChangeListener { _, enabled ->
                safe {
                    store.edit().putBoolean(key, enabled).apply()
                    Actions.run(a, "changed")
                    if (key == "amoled") draw(true)
                }
            }
        }
        addView(line().apply {
            minimumHeight = dp(52)
            addView(copy, params(0, WRAP, 1f).apply { marginEnd = dp(12) })
            addView(sw, params(WRAP))
            setOnClickListener { safe { sw.performClick() } }
        }, params(top = 5))
    }

    fun safe(block: () -> Unit) {
        try {
            if (!a.isFinishing && !a.isDestroyed) block()
        } catch (e: Throwable) {
            Logbook.error(a, "Panel", e)
            Toast.makeText(a, "Не получилось. Подробности в журнале TerraT.", Toast.LENGTH_SHORT).show()
        }
    }

    fun start() {
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        dialog.setContentView(root)
        dialog.setCanceledOnTouchOutside(true)
        dialog.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            setDimAmount(.53f)
            setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        }
        dialog.show()
        val config = a.resources.configuration
        val w = min(600, config.screenWidthDp - if (config.screenWidthDp > 400) 32 else 16)
        val h = min(850, config.screenHeightDp - 36)
        dialog.window?.setLayout(dp(w.coerceAtLeast(200)), dp(h.coerceAtLeast(150)))
        draw(false)
    }

    fun draw(remember: Boolean) {
        val y = if (remember) scroll.scrollY else 0
        val ticket = ++generation
        color = Palette.create(a)
        root.removeAllViews()
        root.background = shape(color.surface, 30, color.oled)
        root.outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(v: View, outline: Outline) {
                outline.setRoundRect(0, 0, v.width, v.height, dp(30).toFloat())
            }
        }
        root.clipToOutline = true
        val top = line().apply {
            setPadding(dp(18), dp(14), dp(14), dp(10))
            addView(TerraLogo(a, color.primary), params(dp(44), dp(44)))
            addView(column().apply {
                addView(label("TerraT", 23, color.ink, true))
                addView(label(if (preview) "Предпросмотр" else "Модуль TikTok", 13, color.hint))
            }, params(0, WRAP, 1f).apply { marginStart = dp(12) })
            addView(pill("×") { dialog.dismiss() }.apply {
                textSize = 23f
                contentDescription = "Закрыть TerraT"
            }, params(dp(48), dp(48)))
        }
        root.addView(top, params())
        root.addView(line().apply {
            pad(12, 0)
            listOf("Настройки", "Плагины", "Журнал").forEachIndexed { index, text ->
                addView(pill(text, tab == index, true) {
                    if (index != tab) {
                        tab = index
                        draw(false)
                    }
                }.apply {
                    isSelected = tab == index
                    if (index == 1) contentDescription = "Плагины (.tph)"
                }, params(0, WRAP, if (index == 0) 1.2f else 1f).apply {
                    if (index > 0) marginStart = dp(5)
                })
            }
        }, params())
        scroll.removeAllViews()
        val body = column().apply {
            setPadding(dp(12), 0, dp(12), dp(18))
            when (tab) {
                0 -> options()
                1 -> plugins()
                else -> logs()
            }
        }
        scroll.addView(body, android.widget.FrameLayout.LayoutParams(FULL, WRAP))
        root.addView(scroll, params(FULL, 0, 1f, 3))
        scroll.post { if (generation == ticket) scroll.scrollTo(0, y) }
    }

    private fun LinearLayout.options() {
        if (preview) {
            addView(label("Это отдельная копия настроек. Меняй параметры TikTok через кнопку TerraT внутри приложения.",
                13, color.hint).apply { pad(9, 0) }, params(top = 12))
        }
        card("Оформление") {
            setting("AMOLED Black", "amoled", "Чёрный фон меню TerraT")
            setting("Чёрный фон TikTok", "blackTik", "Комментарии, профиль, настройки и сообщения")
            setting("Чистый экран", "clear", "Скрыть элементы поверх ролика")
            if (!preview) addView(pill("Скрыть кнопку TerraT") {
                Actions.run(a, "hide")
            }, params(top = 10))
        }
        card("Лента") {
            setting("Скрывать рекламу", "ads", "Рекламные посты и промобаннеры")
            setting("Скрывать LIVE", "live", "Пропускать эфиры в рекомендациях")
            val words = store.getString("words", "").orEmpty()
            val n = words.split(',', '\n').count { it.isNotBlank() }
            addView(pill("Слова и хештеги · $n") { edit(false) }, params(top = 10))
        }
        card("Плеер") {
            val speed = store.getString("speed", "1.0")
            note("Скорость воспроизведения")
            listOf(listOf("0.5", "1.0", "1.25"), listOf("1.5", "2.0", "3.0")).forEach { choices ->
                addView(line().apply {
                    choices.forEachIndexed { index, value ->
                        addView(pill(value.replace('.', ',') + "×", speed == value, true) {
                            updateText("speed", value)
                        }.apply { isSelected = speed == value }, params(0, WRAP, 1f).apply {
                            if (index > 0) marginStart = dp(6)
                        })
                    }
                }, params(top = 8))
            }
            setting("Перемотка", "seek", "Шкала времени и на коротких роликах")
            setting("Удержание для 2×", "hold")
            setting("Автопрокрутка", "auto", "Следующий ролик после окончания текущего")
        }
        card("Загрузки") {
            setting("Разрешить сохранение", "save")
            note(if (preview) "Доступно при просмотре ролика в TikTok."
                else "Текущий ролик сохраняется в Downloads/TerraT. Используй материалы, на которые у тебя есть права.")
            if (!preview) buttons(
                pill("Видео") { Actions.run(a, "video") },
                pill("Аудио") { Actions.run(a, "audio") }
            )
        }
        card("Приватность") {
            setting("Сообщения без отметки", "ghostDm", "Не отправлять статус «Просмотрено»")
            setting("История просмотров", "ghostViews", "Не отмечать просмотры профилей и роликов")
            setting("Чистые ссылки", "cleanLink", "Убирать метки отслеживания при копировании")
            setting("Копирование текста", "copy", "Удерживай описание или комментарий")
            note("Поддержка зависит от версии TikTok. Скрытие активности не гарантируется.")
        }
        card("Регион") {
            val iso = store.getString("region", "").orEmpty()
            note("Выбранный регион · " + if (iso.isBlank()) "Системный" else
                Locale("", iso).getDisplayCountry(Locale("ru")) + " ($iso)")
            addView(pill("Выбрать страну") { chooseCountry(iso) }, params(top = 12))
        }
        card("Настройки в JSON") {
            note("Сохрани параметры TerraT и список слов или восстанови их из файла.")
            buttons(pill("Экспорт") { Actions.run(a, "backup") },
                    pill("Импорт") { Actions.run(a, "restore") })
        }
    }

    private fun updateText(key: String, value: String) {
        store.edit().putString(key, value).apply()
        Actions.run(a, "changed")
        draw(true)
    }

    private var child: AlertDialog? = null

    fun closePrompt() {
        try {
            child?.dismiss()
        } catch (e: Throwable) {
            Logbook.error(a, "Panel.prompt", e)
        } finally {
            child = null
        }
    }

    private fun AlertDialog.Builder.openPrompt() = show().also { child = it }

    private fun prompt() = AlertDialog.Builder(a,
        if (color.dark) android.R.style.Theme_Material_Dialog_Alert else android.R.style.Theme_Material_Light_Dialog_Alert)

    private fun chooseCountry(current: String) {
        val codes = listOf("", "US", "DE", "JP", "KR", "GB")
        val labels = arrayOf("Системный", "США", "Германия", "Япония", "Южная Корея", "Великобритания", "Другой код ISO")
        prompt().setTitle("Регион")
            .setSingleChoiceItems(labels, codes.indexOf(current).let { if (it < 0) codes.size else it }) { d, i ->
                safe {
                    d.dismiss()
                    if (i == codes.size) edit(true) else updateText("region", codes[i])
                }
            }.setNegativeButton("Отмена", null).openPrompt()
    }

    private fun edit(iso: Boolean) {
        val key = if (iso) "region" else "words"
        val input = EditText(a).apply {
            setTextColor(color.ink)
            setHintTextColor(color.hint)
            setTextSize(16f)
            inputType = InputType.TYPE_CLASS_TEXT or if (iso) InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS
                else InputType.TYPE_TEXT_FLAG_MULTI_LINE
            hint = if (iso) "Например, FR" else "Каждое слово с новой строки"
            gravity = Gravity.TOP or Gravity.START
            minLines = if (iso) 1 else 4
            maxLines = if (iso) 1 else 8
            setText(store.getString(key, ""))
            filters = arrayOf(InputFilter.LengthFilter(if (iso) 2 else 8192))
            background = shape(color.surface, 12, true)
            pad(12, 12)
        }
        val outer = column().apply { pad(20, 12); addView(input, params()) }
        val d = prompt().setTitle(if (iso) "Двухбуквенный код ISO" else "Слова и хештеги")
            .setView(outer).setPositiveButton("Сохранить", null).setNegativeButton("Отмена", null).openPrompt()
        d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            safe {
                val value = input.text.toString().trim().let { if (iso) it.uppercase(Locale.ROOT) else it }
                if (iso && value !in Locale.getISOCountries()) {
                    input.error = "Укажи существующий код страны"
                } else {
                    d.dismiss()
                    updateText(key, value)
                }
            }
        }
    }

    private fun LinearLayout.plugins() {
        val greeting = label(Greeting.text(), 14, color.hint)
        card("Плагины (.tph)") {
            addView(greeting, params(top = 8))
            addView(pill("Импортировать .tph", true) { Actions.run(a, "plugin") }, params(top = 14))
            note(if (preview) "Здесь можно проверить импорт. Для запуска импортируй архив в меню TerraT внутри TikTok."
                else "После изменения плагинов полностью перезапусти TikTok.")
        }
        val list = column()
        addView(list, params())
        list.note("Проверяем плагины…")
        val ticket = generation
        Panel.worker.execute {
            try {
                val entries = Plugins.list(a)
                val demo = if (preview) Plugins.previewText(a, Greeting.text()) else null
                a.runOnUiThread {
                    safe {
                        if (ticket != generation || !dialog.isShowing) return@safe
                        if (demo != null) greeting.text = demo
                        list.removeAllViews()
                        if (entries.isEmpty()) list.card("Пока нет плагинов") {
                            note("Выбери файл hello_terrat.tph, чтобы попробовать импорт.")
                        }
                        entries.forEach { list.pluginCard(it) }
                    }
                }
            } catch (e: Throwable) {
                Logbook.error(a, "Panel.plugins", e)
                a.runOnUiThread {
                    safe {
                        if (ticket == generation && dialog.isShowing) {
                            list.removeAllViews()
                            list.note("Не удалось открыть список. Проверь журнал.")
                        }
                    }
                }
            }
        }
    }

    private fun LinearLayout.pluginCard(p: PluginInfo) {
        card(p.name) {
            note("Версия " + p.version + " · " + p.author)
            if (p.description.isNotBlank()) note(p.description)
            note(p.id + " · TikTok " + p.target + if (p.hasDex) " · DEX" else "")
            val toggle = Switch(a).apply {
                contentDescription = p.name
                isChecked = p.enabled
                minHeight = dp(48)
                val states = arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf())
                thumbTintList = ColorStateList(states, intArrayOf(color.accent, color.hint))
                trackTintList = ColorStateList(states, intArrayOf((color.accent and 0xffffff) or 0x66000000, color.border))
                setOnCheckedChangeListener { _, selected ->
                    if (selected == p.enabled) return@setOnCheckedChangeListener
                    // A drag needs the same approval as a tap. Reflect actual state until confirmed.
                    isChecked = p.enabled
                    safe {
                        if (selected && p.hasDex) {
                            prompt().setTitle("Разрешить код плагина?")
                                .setMessage("Код .dex выполняется с правами TikTok. Разрешай только свой проверенный код.\n\nSHA‑256\n" + p.sha256)
                                .setNegativeButton("Отмена", null)
                                .setPositiveButton("Разрешить") { _, _ ->
                                    safe {
                                        Plugins.allowDex(a, p.id, p.sha256)
                                        Plugins.setEnabled(a, p.id, true)
                                        draw(true)
                                    }
                                }.openPrompt()
                        } else {
                            Plugins.setEnabled(a, p.id, selected)
                            draw(true)
                        }
                    }
                }
            }
            addView(line().apply {
                addView(label(if (p.enabled) "Включён" else "Выключен", 16, color.ink, true), params(0, WRAP, 1f))
                addView(toggle, params(WRAP))
            }, params(top = 8))
            addView(pill("Удалить плагин") {
                prompt().setTitle("Удалить «" + p.name + "»?")
                    .setPositiveButton("Удалить") { _, _ -> safe { Plugins.delete(a, p.id); draw(true) } }
                    .setNegativeButton("Отмена", null).openPrompt()
            }.apply { setTextColor(color.error) }, params(top = 8))
        }
    }

    private fun LinearLayout.logs() {
        val log = Logbook.read(a)
        card("Журнал TerraT") {
            buttons(pill("Копировать") {
                val clipboard = a.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                clipboard.setPrimaryClip(ClipData.newPlainText("TerraT", log))
                Toast.makeText(a, "Журнал скопирован", Toast.LENGTH_SHORT).show()
            }, pill("Экспорт") { Actions.run(a, "logs") })
            buttons(pill("Обновить") { draw(false) }, pill("Очистить") {
                prompt().setTitle("Очистить журнал?")
                    .setPositiveButton("Очистить") { _, _ -> safe { Logbook.clear(a); draw(false) } }
                    .setNegativeButton("Отмена", null).openPrompt()
            }.apply { setTextColor(color.error) })
            addView(label(log.ifBlank { "Записей пока нет" }, 13).apply {
                typeface = Typeface.MONOSPACE
                setTextIsSelectable(true)
            }, params(top = 16))
        }
    }
}

private class TerraLogo(context: Context, primary: Int) : View(context) {
    private val ink = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
    }
    private val glyph = android.graphics.Path().apply {
        moveTo(10f, 13f); lineTo(31f, 10f); lineTo(30f, 15f); lineTo(22f, 16f)
        lineTo(19f, 33f); lineTo(13.5f, 34f); lineTo(16.5f, 17f); lineTo(9f, 18f)
        close()
        moveTo(26f, 20f); lineTo(31f, 19f); lineTo(29f, 31f); lineTo(24f, 32f); close()
    }
    init {
        background = GradientDrawable().apply {
            cornerRadius = 14f * resources.displayMetrics.density
            setColor(primary)
        }
    }

    override fun onDraw(canvas: android.graphics.Canvas) {
        canvas.save()
        canvas.scale(width / 44f, height / 44f)
        canvas.drawPath(glyph, ink)
        canvas.restore()
    }
}
