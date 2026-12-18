package app.whalerocket.connect

import androidx.compose.ui.graphics.vector.VectorPath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LucideIconsTest {
    @Test
    fun todos_os_icones_montam_com_um_tracado_por_forma() {
        Lucide.values().forEach { icon ->
            val paths = icon.icon().root.filterIsInstance<VectorPath>()
            assertEquals(icon.name, icon.paths.size, paths.size)
            assertTrue(icon.name, paths.all { it.pathData.isNotEmpty() })
        }
    }

    @Test
    fun item_ativo_tem_o_traco_mais_grosso() {
        val thin = Lucide.Radar.icon().root.filterIsInstance<VectorPath>().first()
        val bold = Lucide.Radar.icon(strong = true).root.filterIsInstance<VectorPath>().first()
        assertTrue(bold.strokeLineWidth > thin.strokeLineWidth)
    }
}
