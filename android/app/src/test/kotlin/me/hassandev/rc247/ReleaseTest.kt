package me.hassandev.rc247

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReleaseTest {
    private fun release(tag: String, asset: String, digest: String = "\"sha256:AB12\"") = JSONObject(
        """{"tag_name": "$tag", "assets": [
            {"name": "notes.txt", "browser_download_url": "https://x/notes.txt", "size": 1, "digest": null},
            {"name": "$asset", "browser_download_url": "https://x/$asset", "size": 42, "digest": $digest}]}""",
    )

    @Test
    fun readsRelease() {
        assertEquals(Release("1.2.0", "https://x/rc247.apk", 42, "ab12"), parseRelease(release("v1.2.0", "rc247.apk")))
        assertNull(parseRelease(release("v1.2.0", "rc247.apk", "null"))?.sha256)
    }

    @Test
    fun skipsReleasesWithoutAnApkOrVersion() {
        assertNull(parseRelease(release("v1.2.0", "source.zip")))
        assertNull(parseRelease(release("nightly", "rc247.apk")))
    }

    @Test
    fun comparesVersions() {
        assertTrue(isNewer("1.10.0", "1.9.3"))
        assertTrue(isNewer("1.1.0", "1.0"))
        assertFalse(isNewer("1.1", "1.1.0"))
        assertFalse(isNewer("1.0.9", "1.1.0"))
        assertFalse(isNewer("junk", "1.0"))
    }
}
