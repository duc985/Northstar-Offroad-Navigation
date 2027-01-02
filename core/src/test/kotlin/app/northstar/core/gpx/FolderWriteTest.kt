package app.northstar.core.gpx

import app.northstar.core.gpx.FolderWrite.Next
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class FolderWriteTest {
    private val write = FolderWrite("tracks/Day 1/Pass.gpx", "Pass 2.gpx", "Pass 2.gpx", "old")

    private fun FolderWrite.next(found: String?, whole: Boolean) = next(found, "new") { whole }

    @Test
    fun `a write that broke off is finished, anything else in the folder wins`() {
        assertEquals(Next.DONE, write.next("new", whole = true))
        assertEquals(Next.WRITE, write.next("old", whole = true), "not begun, or the old content was put back")
        assertEquals(Next.WRITE, write.next("half", whole = false))
        assertEquals(Next.LEAVE, write.next("from the cloud", whole = true))
        assertEquals(Next.LEAVE, write.next(null, whole = false), "deleted there")
        assertEquals(Next.WRITE, write.copy(before = FolderWrite.NEW).next(null, whole = false), "never got there")
        assertEquals(Next.LEAVE, write.copy(before = FolderWrite.UNKNOWN).next("old", whole = true))
    }

    @Test
    fun `remembered as a line`() {
        assertEquals(write, FolderWrite.decode(write.encode()))
        for (bad in listOf("", "a\tb\tc", "a\tb\t\td", "a\tb\tc\td\te")) assertNull(FolderWrite.decode(bad))
    }
}
