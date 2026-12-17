package app.northstar.core.gpx

import app.northstar.core.gpx.FolderSyncPlan.Action
import app.northstar.core.gpx.FolderSyncPlan.RemoteFile
import app.northstar.core.gpx.FolderSyncPlan.Synced
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class FolderSyncPlanTest {

    private val a = RemoteFile("tracks/A.gpx", 100, 1)
    private val b = RemoteFile("poi/B.gpx", 200, 2)

    @Test
    fun `first sync adds everything`() {
        val actions = FolderSyncPlan.plan(listOf(a, b), emptyList()) { true }
        assertEquals(listOf(Action.Add(a), Action.Add(b)), actions)
    }

    @Test
    fun `unchanged files do nothing`() {
        val synced = listOf(Synced(a.path, a.stamp, "A.gpx"))
        assertTrue(FolderSyncPlan.plan(listOf(a), synced) { true }.isEmpty())
    }

    @Test
    fun `changed file replaces its copy`() {
        val synced = listOf(Synced(a.path, "100:0", "A.gpx"))
        assertEquals(listOf(Action.Update(a, "A.gpx")), FolderSyncPlan.plan(listOf(a), synced) { true })
    }

    @Test
    fun `file gone from the folder is removed`() {
        val s = Synced(a.path, a.stamp, "A.gpx")
        assertEquals(listOf(Action.Remove(s)), FolderSyncPlan.plan(emptyList(), listOf(s)) { true })
    }

    @Test
    fun `deleted in the app stays deleted until it changes`() {
        val synced = listOf(Synced(a.path, a.stamp, "A.gpx"))
        assertTrue(FolderSyncPlan.plan(listOf(a), synced) { false }.isEmpty())
        val changed = a.copy(modifiedMs = 5)
        assertEquals(listOf(Action.Add(changed)), FolderSyncPlan.plan(listOf(changed), synced) { false })
    }

    @Test
    fun `recordings are uploaded once per version`() {
        val local = mapOf("Ride_1.gpx" to "10:1", "Ride_2.gpx" to "20:2")
        assertEquals(listOf("Ride_1.gpx", "Ride_2.gpx"), FolderSyncPlan.toUpload(local, emptyMap()))
        assertEquals(listOf("Ride_2.gpx"), FolderSyncPlan.toUpload(local, mapOf("Ride_1.gpx" to "10:1", "Ride_2.gpx" to "5:0")))
    }

    @Test
    fun `entries survive encoding`() {
        val s = Synced("tracks/Alps (1).gpx", "1:2", "Alps (1).gpx")
        assertEquals(s, FolderSyncPlan.decode(FolderSyncPlan.encode(s)))
        assertNull(FolderSyncPlan.decode("broken"))
    }
}
