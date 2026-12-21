package app.northstar.core.gpx

import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.test.Test

class GpxFoldersTest {

    @Test
    fun `folder comes from the path below tracks or poi`() {
        assertEquals("", GpxFolders.folderOf("tracks/Alps.gpx"))
        assertEquals("Day 1", GpxFolders.folderOf("tracks/Day 1/Alps.gpx"))
        assertEquals("Day 1", GpxFolders.folderOf("poi/Day 1/Camps.gpx"))
    }

    @Test
    fun `only files in subfolders get a folder`() {
        val synced = listOf(
            FolderSyncPlan.Synced("tracks/Top.gpx", "1:1", "Top.gpx"),
            FolderSyncPlan.Synced("tracks/Day 2/Pass.gpx", "1:1", "Pass.gpx"),
            FolderSyncPlan.Synced("poi/Day 2/Pass.gpx", "1:1", "Pass (2).gpx"),
        )
        assertEquals(mapOf("Pass.gpx" to "Day 2", "Pass (2).gpx" to "Day 2"), GpxFolders.byLocalName(synced))
    }

    @Test
    fun `loose files first, then folders in natural order`() {
        val files = listOf("a" to "Day 10", "b" to "", "c" to "Day 2", "d" to "Day 10", "e" to "")
        val groups = GpxFolders.group(files) { it.second }
        assertEquals(listOf("", "Day 2", "Day 10"), groups.map { it.first })
        assertEquals(listOf("b", "e"), groups[0].second.map { it.first })
        assertEquals(listOf("a", "d"), groups[2].second.map { it.first })
    }

    @Test
    fun `no empty group without loose files`() {
        assertEquals(listOf("Day 1"), GpxFolders.group(listOf("x")) { "Day 1" }.map { it.first })
        assertTrue(GpxFolders.group(emptyList<String>()) { "" }.isEmpty())
    }

    @Test
    fun `names that would break a stored path are not used`() {
        assertTrue(GpxFolders.usableName("Day 1"))
        assertFalse(GpxFolders.usableName("a/b"))
        assertFalse(GpxFolders.usableName("a\tb"))
        assertFalse(GpxFolders.usableName(".."))
        assertFalse(GpxFolders.usableName(" "))
    }
}
