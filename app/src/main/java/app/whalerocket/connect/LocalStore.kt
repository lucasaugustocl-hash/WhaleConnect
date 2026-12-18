package app.whalerocket.connect

import android.content.Context
import java.io.File

/**
 * Preferências e histórico guardados só neste aparelho (nunca enviados). Os arquivos de histórico
 * ficam na pasta privada do app e são apagados junto com o PC removido.
 */
class LocalStore(context: Context) {
    private val prefs = context.getSharedPreferences("whale_connect_local", Context.MODE_PRIVATE)
    private val dir = File(context.filesDir, "history").apply { mkdirs() }

    fun loadAlerts(): AlertSettings = AlertSettings.fromJson(prefs.getString(KEY_ALERTS, null))

    fun saveAlerts(s: AlertSettings) {
        prefs.edit().putString(KEY_ALERTS, s.toJson()).apply()
    }

    /** Tema escolhido: um id de tema ou "pc" (seguir o PC). Valor inválido volta ao padrão. */
    fun loadThemeChoice(): String =
        prefs.getString(KEY_THEME, null)?.takeIf { WcThemes.isValidChoice(it) } ?: WcThemes.DEFAULT_ID

    fun saveThemeChoice(choice: String) {
        if (WcThemes.isValidChoice(choice)) prefs.edit().putString(KEY_THEME, choice).apply()
    }

    /** Último tema informado pelo PC, para valer já na abertura (antes de conectar). */
    fun loadPcTheme(): String? = prefs.getString(KEY_PC_THEME, null)?.takeIf { WcThemes.byId(it) != null }

    fun savePcTheme(id: String) {
        if (WcThemes.byId(id) != null) prefs.edit().putString(KEY_PC_THEME, id).apply()
    }

    fun loadTextScale(): Float = TextScales.clamp(prefs.getFloat(KEY_TEXT_SCALE, 1.0f))

    fun saveTextScale(v: Float) {
        prefs.edit().putFloat(KEY_TEXT_SCALE, TextScales.clamp(v)).apply()
    }

    fun loadWidgetData(): WidgetData? = WidgetData.fromJson(prefs.getString(KEY_WIDGET_DATA, null))

    fun saveWidgetData(d: WidgetData) {
        prefs.edit().putString(KEY_WIDGET_DATA, d.toJson()).apply()
    }

    fun loadWidgetSettings(): WidgetSettings = WidgetSettings.fromJson(prefs.getString(KEY_WIDGET_SETTINGS, null))

    fun saveWidgetSettings(s: WidgetSettings) {
        prefs.edit().putString(KEY_WIDGET_SETTINGS, s.toJson()).apply()
    }

    /** PC em uso (o serviço em segundo plano conecta nele). */
    fun loadSelectedPc(): String? = prefs.getString(KEY_SELECTED, null)

    fun saveSelectedPc(id: String?) {
        prefs.edit().apply { if (id == null) remove(KEY_SELECTED) else putString(KEY_SELECTED, id) }.apply()
    }

    fun loadLayout(): LayoutConfig = LayoutConfig.fromJson(prefs.getString(KEY_LAYOUT, null))

    fun saveLayout(c: LayoutConfig) {
        prefs.edit().putString(KEY_LAYOUT, c.toJson()).apply()
    }

    fun loadProfiles(): List<LayoutProfile> = parseProfiles(prefs.getString(KEY_PROFILES, null))

    fun saveProfiles(list: List<LayoutProfile>) {
        prefs.edit().putString(KEY_PROFILES, list.take(MAX_PROFILES).toJson()).apply()
    }

    fun loadNotes(): String = prefs.getString(KEY_NOTES, "") ?: ""

    fun saveNotes(text: String) {
        prefs.edit().putString(KEY_NOTES, text.take(2000)).apply()
    }

    fun loadCountdown(): Countdown = Countdown.fromJson(prefs.getString(KEY_COUNTDOWN, null))

    fun saveCountdown(c: Countdown) {
        prefs.edit().putString(KEY_COUNTDOWN, c.toJson()).apply()
    }

    fun loadSessions(pcId: String): List<GameSummary> = parseSessions(prefs.getString(KEY_SESSIONS + safe(pcId), null))

    fun saveSessions(pcId: String, list: List<GameSummary>) {
        prefs.edit().putString(KEY_SESSIONS + safe(pcId), list.takeLast(10).toJson()).apply()
    }

    fun loadHistory(pcId: String, now: Long): History {
        val f = File(dir, safe(pcId) + ".json")
        val text = try { if (f.exists()) f.readText() else null } catch (_: Exception) { null }
        return History.fromJson(text, now)
    }

    fun saveHistory(pcId: String, h: History) {
        try {
            File(dir, safe(pcId) + ".json").writeText(h.toJson())
        } catch (_: Exception) {
            // Sem espaço ou sem permissão: o histórico simplesmente não persiste.
        }
    }

    fun forget(pcId: String) {
        try { File(dir, safe(pcId) + ".json").delete() } catch (_: Exception) {}
        prefs.edit().remove(KEY_SESSIONS + safe(pcId)).apply()
    }

    /** Só letras e números: o id do PC vira parte de nome de arquivo. */
    private fun safe(id: String) = id.filter { it.isLetterOrDigit() }.take(64).ifEmpty { "pc" }

    private companion object {
        const val KEY_ALERTS = "alerts"
        const val KEY_TEXT_SCALE = "text_scale"
        const val KEY_WIDGET_DATA = "widget_data"
        const val KEY_WIDGET_SETTINGS = "widget_settings"
        const val KEY_SELECTED = "selected_pc"
        const val KEY_LAYOUT = "layout"
        const val KEY_PROFILES = "layout_profiles"
        const val KEY_NOTES = "notes"
        const val KEY_COUNTDOWN = "countdown"
        const val KEY_THEME = "theme_choice"
        const val KEY_PC_THEME = "pc_theme"
        const val KEY_SESSIONS = "sessions_"
    }
}
