/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.discord

import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.PatternMatcher
import android.provider.Settings
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import com.dd3boh.outertune.utils.BuiltInKeys
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged

/** Where InterTune for Discord stands on this phone. */
enum class AddonStanding {
    /** Not installed. */
    MISSING,

    /** An app of its name that somebody else signed: nothing is ever sent to it. */
    NOT_OURS,

    /**
     * Installed, and ours, but the phone switched it off until it is opened again, as Samsung's do with an app left alone
     * for a while. Nobody opens this one once it is set up, so it is one of them.
     */
    ASLEEP,

    /** Installed, and ours. */
    READY;

    /** Whether it may be handed a song: the real one, awake or not. */
    val ours: Boolean get() = this == READY || this == ASLEEP
}

/**
 * InterTune for Discord, the add-on that shows what plays through the Discord app on the phone (DiscordWay.APP): its own
 * small app, since it holds Discord's library, which is closed and so can't be in InterTune (GPL) or on F-Droid.
 *
 * It is handed a song only once it is known to be ours: its package's name, which anyone can take while it isn't
 * installed, and the certificate it is signed with, which nobody else can. The add-on checks InterTune the same way before
 * it takes anything (its Callers.kt).
 */
object DiscordAddon {
    const val PACKAGE = "dev.skye.intertune.discord"

    /** Its service, the only part of it InterTune talks to. */
    const val SERVICE = "dev.skye.intertune.discord.PresenceService"

    /** Its one screen, which is opened to wake it ([open]). */
    const val SCREEN = "dev.skye.intertune.discord.MainActivity"

    /**
     * The certificates InterTune for Discord may be signed with, SHA-256 in small letters. Signed by anything else, it
     * isn't ours. Before the add-on is published, the certificate it is published with goes here, in place of this one.
     */
    val CERTIFICATES = setOf(
        // The debug key of the PC InterTune is made on, which signs both apps while the add-on is only built at home.
        "446b8dc45bb3880002fe987479d78bc1abd02991a59289a6db74b1d0729aa6e3",
    )

    val component: ComponentName get() = ComponentName(PACKAGE, SERVICE)

    /** The standing of an app of [PACKAGE]'s name signed with [certificates]; null for no such app. */
    fun standing(certificates: Set<String>?, asleep: Boolean = false): AddonStanding = when {
        certificates == null -> AddonStanding.MISSING
        certificates.none { it in CERTIFICATES } -> AddonStanding.NOT_OURS
        asleep -> AddonStanding.ASLEEP
        else -> AddonStanding.READY
    }

    /** Where it stands now. One that can't be read is as good as missing: nothing is sent to it. */
    fun standing(context: Context): AddonStanding =
        standing(runCatching { BuiltInKeys.signingCerts(context, PACKAGE) }.getOrNull(), asleep(context))

    /** Whether the phone has it switched off until it is opened. Android answers with an error for an app that isn't there. */
    private fun asleep(context: Context): Boolean =
        runCatching { context.packageManager.getApplicationEnabledSetting(PACKAGE) }.getOrNull() == PackageManager.COMPONENT_ENABLED_STATE_DISABLED_UNTIL_USED

    /**
     * Opens it, which wakes it where the phone lets an app be opened out of its sleep; its page in Android's settings where
     * it doesn't, as plain Android. Either in a task of its own, so that coming back to InterTune is InterTune.
     */
    fun open(context: Context) {
        val screen = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setClassName(PACKAGE, SCREEN)
        val page = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, "package:$PACKAGE".toUri())
        listOf(screen, page).any { runCatching { context.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess }
    }

    /**
     * Where it stands, now and each time it is installed, updated, removed, or switched off and on by the phone, for as long
     * as someone listens. Not every phone may say the last, so nothing counts on it alone: the card reads it again each time
     * it is seen, and the service at each bind.
     */
    fun standings(context: Context): Flow<AddonStanding> = callbackFlow {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                trySend(standing(context))
            }
        }
        val changes = IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED)
            addAction(Intent.ACTION_PACKAGE_REPLACED)
            addAction(Intent.ACTION_PACKAGE_REMOVED)
            addAction(Intent.ACTION_PACKAGE_CHANGED)
            addDataScheme("package")
            addDataSchemeSpecificPart(PACKAGE, PatternMatcher.PATTERN_LITERAL)
        }
        // A system broadcast still reaches a receiver that is not exported.
        ContextCompat.registerReceiver(context, receiver, changes, ContextCompat.RECEIVER_NOT_EXPORTED)
        trySend(standing(context))
        awaitClose { context.unregisterReceiver(receiver) }
    }.conflate().distinctUntilChanged()
}
