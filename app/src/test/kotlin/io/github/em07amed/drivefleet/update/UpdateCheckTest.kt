package io.github.em07amed.drivefleet.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateCheckTest {
    @Test fun buildNumberFromTag() {
        assertEquals(42, UpdateCheck.buildOf("build-42"))
        assertNull(UpdateCheck.buildOf("preview-5"))
        assertNull(UpdateCheck.buildOf(null))
    }

    @Test fun newerOnlyWhenHigher() {
        assertTrue(UpdateCheck.isNewer(10, 9))
        assertFalse(UpdateCheck.isNewer(9, 9))
        assertFalse(UpdateCheck.isNewer(10, null))
    }

    @Test fun parsesReleaseAndApk() {
        val r = UpdateCheck.parse("""{"tag_name":"build-7","html_url":"https://x/r","assets":[{"name":"n.txt","browser_download_url":"a"},{"name":"Drive-Fleet.apk","browser_download_url":"https://x/apk"}]}""")!!
        assertEquals(7, r.build)
        assertEquals("https://x/apk", r.apk)
    }
}
