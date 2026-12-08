package com.grapsee.grapmail.logic.notifications

/**
 * What this build can render, reported to the server at push registration so a
 * campaign can target devices that understand it (migration 0062, column
 * push_devices.notification_caps). Names are stable and versioned: a future
 * renderer adds a name, it never renames one.
 */
object NotificationCapabilities {
    const val SCHEMA_V1 = "schema.v1"
    const val REMOTE_VIEWS = "remote_views"
    const val RICH_MEDIA = "rich_media"
    const val BIG_PICTURE = "big_picture"
    const val INBOX_STYLE = "inbox_style"
    const val ACTIONS = "actions"
    const val LOCALISATION = "localisation"
    const val SIGNATURE_ECDSA_P256 = "signature.ecdsa_p256"

    val ALL = listOf(
        SCHEMA_V1, REMOTE_VIEWS, RICH_MEDIA, BIG_PICTURE, INBOX_STYLE,
        ACTIONS, LOCALISATION, SIGNATURE_ECDSA_P256,
    )
}
