/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package dev.skye.intertune.wearlink

import java.util.UUID

/** Where a watch finds the phone app: over Bluetooth by a service id, on a shared Wi-Fi by a service type. */
object ServiceIds {
    /**
     * The phone apps a watch can talk to, the release first. Each listens under an id of its own,
     * so a phone with the release, a preview and a debug build installed can serve all three.
     */
    val PHONE_APPS = listOf("dev.skye.intertune", "dev.skye.intertune.preview", "dev.skye.intertune.debug")

    /**
     * The Bluetooth (RFCOMM) service id the phone app [applicationId] listens under. Made from the
     * app's id rather than chosen at random, so it never changes and never needs to be sent.
     */
    fun rfcomm(applicationId: String): UUID = UUID.nameUUIDFromBytes("$applicationId/watch-link".toByteArray(Charsets.UTF_8))

    /** The service type the phone advertises on a Wi-Fi network both are on. */
    const val NSD_TYPE = "_intertune-link._tcp"
}
