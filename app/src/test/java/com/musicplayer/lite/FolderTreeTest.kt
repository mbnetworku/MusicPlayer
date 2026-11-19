package com.musicplayer.lite

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class FolderTreeTest {

    @Test
    fun countsTracksPerSubtree() {
        val root = phone()
        assertEquals(5, root.total)
        assertEquals(3, node(root, "/storage/emulated/0/Music").total)
        assertEquals(2, node(root, "/storage/emulated/0/Music/Rock").total)
        assertEquals(4, FolderTree.countFolders(root))
    }

    @Test
    fun visibleRootSkipsEmptySingleChildPrefixes() {
        val vroot = FolderTree.visibleRoot(phone())
        assertEquals("/storage", vroot.path)
    }

    @Test
    fun volumesGetFriendlyNamesAndChainsCollapse() {
        val vroot = FolderTree.visibleRoot(phone())
        val entries = FolderTree.entries(vroot)
        assertEquals(2, entries.size)
        // sorted naturally by folder name: "1234-ABCD" before "emulated"
        assertEquals("SD card or USB (1234-ABCD) › Songs", entries[0].label)
        assertEquals("/storage/1234-ABCD/Songs", entries[0].node.path)
        assertEquals("Internal storage", entries[1].label)
        assertEquals("/storage/emulated/0", entries[1].node.path)
    }

    @Test
    fun twoUsbDrivesGetANumberEach() {
        // A car stereo with two USB drives showed "USB drive" twice.
        val root = FolderTree.build(
            listOf(
                at("/storage/emulated/0/Music/a.mp3"),
                at("/storage/usb0/b.mp3"),
                at("/storage/usb0/c.mp3"),
                at("/storage/usb1/d.mp3"),
            ),
        )
        val labels = FolderTree.entries(FolderTree.visibleRoot(root)).map { it.label }
        assertEquals(listOf("Internal storage › Music", "USB drive 1", "USB drive 2"), labels)
    }

    @Test
    fun differentNamesGetNoNumber() {
        val labels = FolderTree.entries(FolderTree.visibleRoot(phone())).map { it.label }
        assertTrue(labels.none { it.endsWith(" 1") })
    }

    @Test
    fun breadcrumbStartsAtTheVolume() {
        val root = phone()
        assertEquals(
            "Internal storage › Music › Rock",
            FolderTree.breadcrumb(node(root, "/storage/emulated/0/Music/Rock")),
        )
        assertEquals("Internal storage", FolderTree.breadcrumb(node(root, "/storage/emulated/0")))
    }

    @Test
    fun upSkipsCollapsedFolders() {
        val root = phone()
        val vroot = FolderTree.visibleRoot(root)
        val rock = node(root, "/storage/emulated/0/Music/Rock")
        val music = FolderTree.parentInView(rock, vroot)!!
        assertEquals("/storage/emulated/0/Music", music.path)
        val internal = FolderTree.parentInView(music, vroot)!!
        assertEquals("/storage/emulated/0", internal.path)
        assertSame(vroot, FolderTree.parentInView(internal, vroot))
        assertNull(FolderTree.parentInView(vroot, vroot))
        // "1234-ABCD" only contains "Songs", so Songs goes straight back to the top
        assertSame(vroot, FolderTree.parentInView(node(root, "/storage/1234-ABCD/Songs"), vroot))
    }

    @Test
    fun flattenListsFolderThenSubfolders() {
        val music = node(phone(), "/storage/emulated/0/Music")
        val tracks = FolderTree.flatten(music)
        assertEquals(3, tracks.size)
        assertEquals("c.mp3", tracks[0].fileName) // Pop comes before Rock
        assertEquals("a.mp3", tracks[1].fileName)
        assertEquals("b.mp3", tracks[2].fileName)
    }

    @Test
    fun findReturnsNullForUnknownPaths() {
        val root = phone()
        assertNull(FolderTree.find(root, "/nope"))
        assertNull(FolderTree.find(root, ""))
        assertNull(FolderTree.find(root, "/storage/emulated/0/Music/Jazz"))
    }

    @Test
    fun aSingleMusicFolderIsShownDirectly() {
        val root = FolderTree.build(listOf(at("/storage/emulated/0/Music/x.mp3"), at("/storage/emulated/0/Music/y.mp3")))
        val vroot = FolderTree.visibleRoot(root)
        assertEquals("/storage/emulated/0/Music", vroot.path)
        assertEquals("Internal storage › Music", FolderTree.breadcrumb(vroot))
        assertEquals(2, vroot.tracks.size)
    }

    @Test
    fun emptyLibraryHasAnEmptyRoot() {
        val root = FolderTree.build(ArrayList())
        assertEquals(0, root.total)
        assertSame(root, FolderTree.visibleRoot(root))
        assertTrue(FolderTree.entries(root).isEmpty())
    }

    @Test
    fun tracksInsideAFolderUseNaturalOrder() {
        val all = listOf(at("/m/Track 10.mp3"), at("/m/Track 2.mp3"), at("/m/Track 1.mp3"))
        val m = node(FolderTree.build(all), "/m")
        assertEquals("Track 1.mp3", m.tracks[0].fileName)
        assertEquals("Track 2.mp3", m.tracks[1].fileName)
        assertEquals("Track 10.mp3", m.tracks[2].fileName)
    }

    @Test
    fun friendlyVolumeNames() {
        assertEquals("Internal storage", FolderTree.friendly("/storage/emulated/0"))
        assertEquals("Internal storage", FolderTree.friendly("/sdcard"))
        assertEquals("SD card", FolderTree.friendly("/storage/extSdCard"))
        assertEquals("SD card or USB (AB12-CD34)", FolderTree.friendly("/storage/ab12-cd34"))
        assertEquals("SD card or USB (AB12-CD34)", FolderTree.friendly("/mnt/media_rw/AB12-CD34"))
        assertEquals("USB drive", FolderTree.friendly("/storage/usbotg"))
        assertEquals("USB drive", FolderTree.friendly("/storage/udisk"))
        assertEquals("USB drive", FolderTree.friendly("/mnt/usb_storage/USB_DISK2/udisk0"))
        assertNull(FolderTree.friendly("/storage/emulated/0/Music"))
        assertNull(FolderTree.friendly("/storage"))
    }

    @Test
    fun naturalOrderComparesNumbersByValue() {
        assertTrue(FolderTree.natural("Track 2", "Track 10") < 0)
        assertTrue(FolderTree.natural("Track 10", "Track 2") > 0)
        assertTrue(FolderTree.natural("a", "B") < 0)
        assertEquals(0, FolderTree.natural("same", "SAME"))
        assertTrue(FolderTree.natural("01 intro", "2 song") < 0)
        assertTrue(FolderTree.natural("song", "song 2") < 0)
    }

    private companion object {
        var nextId = 1L

        fun at(path: String): Track {
            val slash = path.lastIndexOf('/')
            return Track(nextId++, "t", "a", "b", 1, 1000, 0, path.substring(0, slash), path.substring(slash + 1))
        }

        /** A phone with internal storage and an SD card. */
        fun phone(): FolderTree.Node = FolderTree.build(
            listOf(
                at("/storage/emulated/0/Music/Rock/a.mp3"),
                at("/storage/emulated/0/Music/Rock/b.mp3"),
                at("/storage/emulated/0/Music/Pop/c.mp3"),
                at("/storage/emulated/0/Download/d.mp3"),
                at("/storage/1234-ABCD/Songs/e.mp3"),
            ),
        )

        fun node(root: FolderTree.Node, path: String): FolderTree.Node {
            val n = FolderTree.find(root, path)
            assertNotNull(path, n)
            return n!!
        }
    }
}
