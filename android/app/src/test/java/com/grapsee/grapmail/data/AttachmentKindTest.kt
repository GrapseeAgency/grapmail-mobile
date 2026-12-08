package com.grapsee.grapmail.data

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AttachmentKindTest {
    @Test
    fun rasterImagesPreview() {
        for (type in listOf("image/png", "image/jpeg", "image/gif", "image/webp", "IMAGE/PNG", " image/jpeg ")) {
            assertTrue(type, isPreviewableImage(type))
        }
    }

    @Test
    fun everythingElseGoesToTheSystemViewer() {
        for (type in listOf(null, "", "application/pdf", "text/plain", "image/svg+xml", "image/heic", "image/")) {
            assertFalse(type ?: "null", isPreviewableImage(type))
        }
    }
}
