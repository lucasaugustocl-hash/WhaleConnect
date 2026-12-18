package app.whalerocket.connect

import android.app.Activity
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.core.view.WindowCompat

/**
 * Os 10 temas do Whale Rocket Suite (mesmos ids e cores sólidas de `THEME_SOLID_PALETTES`, no app do PC).
 * Valores em 0xRRGGBB; sem acrílico no Android.
 */
data class WcPalette(
    val id: String,
    val label: String,
    /** "pro" = Clássicos & Profissionais, "creative" = Criativos & Atmosféricos. */
    val group: String,
    val bg: Long,
    val surface: Long,
    val surfaceStrong: Long,
    val text: Long,
    val muted: Long,
    val accent: Long,
    val accentSecondary: Long,
    val accentText: Long,
    /** Cor da borda (RGB) e sua opacidade. */
    val border: Long,
    val borderAlpha: Float,
    val isLight: Boolean,
) {
    /** Cores de estado: mais escuras no tema claro para manter o contraste. */
    val warn: Long get() = if (isLight) 0xb45309L else 0xfbbf24L
    val danger: Long get() = if (isLight) 0xe11d48L else 0xf43f5eL
    val info: Long get() = if (isLight) 0x0369a1L else 0x38bdf8L

    /** Destaque usado no celular: no tema claro, o tom escuro (o verde do PC dá só 2,96:1 sobre o cartão). */
    val accentUi: Long get() = if (isLight) accentText else accent
}

/** Tamanho do texto do app (multiplica a escala de fonte do sistema). */
object TextScales {
    val options: List<Pair<String, Float>> = listOf("Pequeno" to 0.9f, "Normal" to 1.0f, "Grande" to 1.15f, "Muito grande" to 1.3f)
    fun clamp(v: Float): Float = if (v.isNaN()) 1.0f else v.coerceIn(0.85f, 1.3f)
}

object WcThemes {
    /** Valor guardado quando o usuário escolhe acompanhar o tema do PC. */
    const val FOLLOW_PC = "pc"
    const val DEFAULT_ID = "dark"

    val all: List<WcPalette> = listOf(
        WcPalette("dark", "Preto Fosco", "pro", 0x111118, 0x1a1a24, 0x262636, 0xf8fafc, 0x94a3b8, 0x22c55e, 0xa855f7, 0x4ade80, 0xffffff, 0.09f, false),
        WcPalette("professional", "Profissional", "pro", 0x13171e, 0x1d232f, 0x2a3342, 0xf1f5f9, 0x94a3b8, 0x38bdf8, 0x22c55e, 0xcbd5e1, 0xffffff, 0.10f, false),
        WcPalette("carbon", "Carbono & Ouro", "pro", 0x13110e, 0x201c16, 0x2e2820, 0xfaf7f2, 0xb3a796, 0xf59e0b, 0x22c55e, 0xfbbf24, 0xf59e0b, 0.18f, false),
        WcPalette("emerald", "Esmeralda Noturno", "pro", 0x051b16, 0x0a2e26, 0x114237, 0xecfdf5, 0x84cbb3, 0x10b981, 0x2dd4bf, 0x34d399, 0x34d399, 0.18f, false),
        WcPalette("light", "Claro Gelo", "pro", 0xdfe6f0, 0xeef3fa, 0xccd8e8, 0x0f172a, 0x475569, 0x16a34a, 0x7c3aed, 0x15803d, 0x0f172a, 0.12f, true),
        WcPalette("purple", "Roxo Oficial", "creative", 0x190c2b, 0x261440, 0x361d58, 0xfaf5ff, 0xbfa8db, 0x22c55e, 0xc084fc, 0xd8b4fe, 0xd8b4fe, 0.16f, false),
        WcPalette("ocean", "Azul Ocean", "creative", 0x04132a, 0x092147, 0x103163, 0xeff6ff, 0x93b9e6, 0x38bdf8, 0x34d399, 0x38bdf8, 0x60a5fa, 0.18f, false),
        WcPalette("futuristic", "Holográfico HUD", "creative", 0x0e131b, 0x18202d, 0x232e40, 0xffffff, 0x9eb0c7, 0x22d3ee, 0xa855f7, 0x67e8f9, 0x22d3ee, 0.22f, false),
        WcPalette("sunset", "Cyber Sunset", "creative", 0x1a0c24, 0x291438, 0x3c1d52, 0xfff1f5, 0xd09dba, 0xf43f5e, 0x38bdf8, 0xfb7185, 0xf472b6, 0.18f, false),
        WcPalette("aurora", "Aurora Boreal", "creative", 0x071825, 0x0e283c, 0x163a56, 0xf0fdfa, 0x85c0cf, 0x2dd4bf, 0x38bdf8, 0x5eead4, 0x2dd4bf, 0.18f, false),
    )

    fun byId(id: String?): WcPalette? = all.firstOrNull { it.id == id }

    /** Aceita um id de tema ou "pc"; qualquer outra coisa vira inválida. */
    fun isValidChoice(choice: String?): Boolean = choice == FOLLOW_PC || byId(choice) != null

    /**
     * Tema que vale agora. Seguindo o PC, usa o tema que ele informou; sem informação
     * (ou tema desconhecido, de um PC mais novo), cai no padrão.
     */
    fun resolve(choice: String?, pcTheme: String?): WcPalette = when {
        choice == FOLLOW_PC -> byId(pcTheme) ?: byId(DEFAULT_ID)!!
        else -> byId(choice) ?: byId(DEFAULT_ID)!!
    }
}

/** Plus Jakarta Sans (fonte variável embutida, licença OFL) nos pesos que o app usa. */
@OptIn(ExperimentalTextApi::class)
val WcFont: FontFamily = FontFamily(
    listOf(400, 500, 600, 700, 800).map { w ->
        Font(R.font.plus_jakarta_sans, FontWeight(w), variationSettings = FontVariation.Settings(FontVariation.weight(w)))
    },
)

/** Aplica a paleta, a fonte e a cor dos ícones da barra de status ao conteúdo. */
@Composable
fun WcTheme(palette: WcPalette, content: @Composable () -> Unit) {
    WcColors.apply(palette)
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            val controller = WindowCompat.getInsetsController(window, view)
            controller.isAppearanceLightStatusBars = palette.isLight
            controller.isAppearanceLightNavigationBars = palette.isLight
        }
    }
    val scheme = if (palette.isLight) {
        lightColorScheme(
            background = WcColors.Bg, surface = WcColors.Card, primary = WcColors.Purple, onPrimary = Color.White,
            onBackground = WcColors.Text, onSurface = WcColors.Text,
        )
    } else {
        darkColorScheme(
            background = WcColors.Bg, surface = WcColors.Card, primary = WcColors.Purple, onPrimary = Color.White,
            onBackground = WcColors.Text, onSurface = WcColors.Text,
        )
    }
    MaterialTheme(colorScheme = scheme) {
        CompositionLocalProvider(LocalTextStyle provides LocalTextStyle.current.copy(fontFamily = WcFont)) {
            content()
        }
    }
}

private fun Long.c(alpha: Float = 1f) = Color(((this shr 16) and 0xFF).toInt(), ((this shr 8) and 0xFF).toInt(), (this and 0xFF).toInt(), (alpha * 255).toInt())

/**
 * Cores em uso. Cada leitura passa por um estado do Compose, então trocar o tema
 * redesenha a tela na hora, sem reiniciar.
 */
object WcColors {
    private var palette by mutableStateOf(WcThemes.byId(WcThemes.DEFAULT_ID)!!)

    fun apply(p: WcPalette) {
        if (p != palette) palette = p
    }

    val current: WcPalette get() = palette
    val isLight: Boolean get() = palette.isLight

    val Bg: Color get() = palette.bg.c()
    val Card: Color get() = palette.surface.c()
    val Stroke: Color get() = palette.border.c(palette.borderAlpha)
    val Subtle: Color get() = palette.surfaceStrong.c()
    val Text: Color get() = palette.text.c()
    val Secondary: Color get() = lerp(palette.text, palette.muted, 0.45f)
    val Muted: Color get() = palette.muted.c()

    /** Destaque principal (verde na maioria dos temas) e secundário (roxo no padrão). */
    val Green: Color get() = palette.accentUi.c()
    val Purple: Color get() = palette.accentSecondary.c()
    val AccentText: Color get() = palette.accentText.c()

    /** Estados: no tema claro usam tons mais escuros para manter o contraste. */
    val Amber: Color get() = palette.warn.c()
    val Rose: Color get() = palette.danger.c()
    val Sky: Color get() = palette.info.c()

    private fun lerp(a: Long, b: Long, t: Float): Color {
        fun ch(shift: Int) = (((a shr shift) and 0xFF) * (1 - t) + ((b shr shift) and 0xFF) * t).toInt()
        return Color(ch(16), ch(8), ch(0))
    }
}
