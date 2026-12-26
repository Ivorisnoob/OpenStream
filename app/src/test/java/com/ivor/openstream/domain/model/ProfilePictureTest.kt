package com.ivor.openstream.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ProfilePictureTest {
    private val face = StreamFace(3, 11, 6, 2, 12, true)

    @Test
    fun `a face and its photo come back as they were saved`() {
        listOf(ProfilePicture(face), ProfilePicture(face.copy(blush = false), "0a1b-2c.jpg")).forEach {
            assertEquals(it, ProfilePicture.decode(it.encode()))
        }
    }

    @Test
    fun `the icons profiles used to have become characters`() {
        assertEquals(StreamFace.Characters[0], ProfilePicture.decode("fox").face)
        assertEquals(StreamFace.Characters[3], ProfilePicture.decode("face").face)
        assertEquals(StreamFace.Characters[8], ProfilePicture.decode("sparkle").face)
    }

    @Test
    fun `anything unreadable is still somebody`() {
        listOf(null, "", "nonsense", "face:1.2.3", "face:a.b.c.d.e.f").forEach {
            assertEquals(ProfilePicture(StreamFace.Characters[0]), ProfilePicture.decode(it))
        }
    }

    @Test
    fun `a photo can only be a file name`() {
        val saved = ProfilePicture(face).encode()
        assertNull(ProfilePicture.decode("$saved;photo:../../databases/open_stream_db").photo)
        assertNull(ProfilePicture.decode("$saved;photo:../a.jpg").photo)
    }

    @Test
    fun `a photo stays on the device`() {
        assertEquals(ProfilePicture(face).encode(), ProfilePicture.withoutPhoto(ProfilePicture(face, "a.jpg").encode()))
        assertEquals("fox", ProfilePicture.withoutPhoto("fox"))
    }
}
