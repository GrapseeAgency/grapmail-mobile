package com.grapsee.grapmail.data

/**
 * Whether an attachment can be drawn in the app's own preview.
 *
 * An allowlist of the raster image types the platform decoder is expected to
 * read, not every image subtype: SVG is an image but is active content when
 * rendered as a document, and the app has no business opening a sender's SVG in
 * a WebView from a tap on a mail row. Unknown or exotic types fall through to
 * the system viewer, which owns its own sandbox.
 */
private val PREVIEWABLE_IMAGE_TYPES = setOf(
    "image/png", "image/jpeg", "image/gif", "image/webp",
)

fun isPreviewableImage(mimeType: String?): Boolean =
    mimeType?.trim()?.lowercase() in PREVIEWABLE_IMAGE_TYPES
