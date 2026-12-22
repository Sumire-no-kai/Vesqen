package io.github.sumirenokai.vesqen.ui.theme

import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.VectorPath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VesqenIconsTest {
    /** Path data is only read when an icon is first shown, so a typing mistake would crash that page alone. */
    @Test
    fun `every icon can be built`() {
        val icons = VesqenIcons::class.java.methods.filter { it.returnType == ImageVector::class.java }
            .map { it.invoke(VesqenIcons) as ImageVector }

        assertTrue("found ${icons.size} icons", icons.size > 50)
        assertEquals(icons.size, icons.map { it.name }.toSet().size)
        icons.forEach { icon ->
            assertTrue(icon.name, icon.root.size > 0)
            icon.root.forEach { path -> assertTrue(icon.name, (path as VectorPath).pathData.size > 1) }
        }
    }
}
