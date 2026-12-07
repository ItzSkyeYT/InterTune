/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.constants

import android.media.AudioDeviceInfo
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * What each play came out of (0.13.5's recorder, listen.output): Android's own numbers for an output, and the kind each
 * one is kept as. Codes are stored, so they never move.
 */
class OutputKindTest {
    @Test
    fun `the codes kept in the listen log never move`() {
        assertEquals(
            listOf(0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13),
            with(OutputKind) {
                listOf(UNKNOWN, PHONE_SPEAKER, EARPIECE, WIRED_HEADPHONES, BLUETOOTH, BLE_HEADSET, BLE_SPEAKER, USB, HDMI, LINE_OUT,
                    HEARING_AID, CAR, CAST, OTHER)
            },
        )
    }

    @Test
    fun `Android's numbers for an output, as the SDK has them`() {
        // Compile-time constants of the SDK the app is built against: a number written out wrong fails here.
        with(OutputKind) {
            assertEquals(AudioDeviceInfo.TYPE_BUILTIN_EARPIECE, TYPE_BUILTIN_EARPIECE)
            assertEquals(AudioDeviceInfo.TYPE_BUILTIN_SPEAKER, TYPE_BUILTIN_SPEAKER)
            assertEquals(AudioDeviceInfo.TYPE_WIRED_HEADSET, TYPE_WIRED_HEADSET)
            assertEquals(AudioDeviceInfo.TYPE_WIRED_HEADPHONES, TYPE_WIRED_HEADPHONES)
            assertEquals(AudioDeviceInfo.TYPE_LINE_ANALOG, TYPE_LINE_ANALOG)
            assertEquals(AudioDeviceInfo.TYPE_LINE_DIGITAL, TYPE_LINE_DIGITAL)
            assertEquals(AudioDeviceInfo.TYPE_BLUETOOTH_SCO, TYPE_BLUETOOTH_SCO)
            assertEquals(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, TYPE_BLUETOOTH_A2DP)
            assertEquals(AudioDeviceInfo.TYPE_HDMI, TYPE_HDMI)
            assertEquals(AudioDeviceInfo.TYPE_HDMI_ARC, TYPE_HDMI_ARC)
            assertEquals(AudioDeviceInfo.TYPE_USB_DEVICE, TYPE_USB_DEVICE)
            assertEquals(AudioDeviceInfo.TYPE_USB_ACCESSORY, TYPE_USB_ACCESSORY)
            assertEquals(AudioDeviceInfo.TYPE_DOCK, TYPE_DOCK)
            assertEquals(AudioDeviceInfo.TYPE_AUX_LINE, TYPE_AUX_LINE)
            assertEquals(AudioDeviceInfo.TYPE_BUS, TYPE_BUS)
            assertEquals(AudioDeviceInfo.TYPE_USB_HEADSET, TYPE_USB_HEADSET)
            assertEquals(AudioDeviceInfo.TYPE_HEARING_AID, TYPE_HEARING_AID)
            assertEquals(AudioDeviceInfo.TYPE_BUILTIN_SPEAKER_SAFE, TYPE_BUILTIN_SPEAKER_SAFE)
            assertEquals(AudioDeviceInfo.TYPE_BLE_HEADSET, TYPE_BLE_HEADSET)
            assertEquals(AudioDeviceInfo.TYPE_BLE_SPEAKER, TYPE_BLE_SPEAKER)
            assertEquals(AudioDeviceInfo.TYPE_HDMI_EARC, TYPE_HDMI_EARC)
            assertEquals(AudioDeviceInfo.TYPE_BLE_BROADCAST, TYPE_BLE_BROADCAST)
            assertEquals(AudioDeviceInfo.TYPE_DOCK_ANALOG, TYPE_DOCK_ANALOG)
        }
    }

    @Test
    fun `each output is kept as its kind`() {
        val k = OutputKind
        val cases = mapOf(
            AudioDeviceInfo.TYPE_BUILTIN_SPEAKER to k.PHONE_SPEAKER, AudioDeviceInfo.TYPE_BUILTIN_SPEAKER_SAFE to k.PHONE_SPEAKER,
            AudioDeviceInfo.TYPE_BUILTIN_EARPIECE to k.EARPIECE,
            AudioDeviceInfo.TYPE_WIRED_HEADSET to k.WIRED_HEADPHONES, AudioDeviceInfo.TYPE_WIRED_HEADPHONES to k.WIRED_HEADPHONES,
            AudioDeviceInfo.TYPE_BLUETOOTH_A2DP to k.BLUETOOTH, AudioDeviceInfo.TYPE_BLUETOOTH_SCO to k.BLUETOOTH,
            AudioDeviceInfo.TYPE_BLE_HEADSET to k.BLE_HEADSET, AudioDeviceInfo.TYPE_BLE_SPEAKER to k.BLE_SPEAKER,
            AudioDeviceInfo.TYPE_BLE_BROADCAST to k.BLE_SPEAKER,
            AudioDeviceInfo.TYPE_USB_HEADSET to k.USB, AudioDeviceInfo.TYPE_USB_DEVICE to k.USB, AudioDeviceInfo.TYPE_USB_ACCESSORY to k.USB,
            AudioDeviceInfo.TYPE_HDMI to k.HDMI, AudioDeviceInfo.TYPE_HDMI_ARC to k.HDMI, AudioDeviceInfo.TYPE_HDMI_EARC to k.HDMI,
            AudioDeviceInfo.TYPE_LINE_ANALOG to k.LINE_OUT, AudioDeviceInfo.TYPE_LINE_DIGITAL to k.LINE_OUT, AudioDeviceInfo.TYPE_AUX_LINE to k.LINE_OUT,
            AudioDeviceInfo.TYPE_DOCK to k.LINE_OUT, AudioDeviceInfo.TYPE_DOCK_ANALOG to k.LINE_OUT,
            AudioDeviceInfo.TYPE_HEARING_AID to k.HEARING_AID,
            AudioDeviceInfo.TYPE_BUS to k.CAR,
            AudioDeviceInfo.TYPE_REMOTE_SUBMIX to k.OTHER, AudioDeviceInfo.TYPE_UNKNOWN to k.OTHER,
        )
        for ((type, kind) in cases) assertEquals("type $type", kind, OutputKind.of(type, inCar = false, casting = false))
        assertEquals(k.UNKNOWN, OutputKind.of(null, inCar = false, casting = false))
    }

    @Test
    fun `a car and a cast say more than the output does`() {
        // Android Auto over Bluetooth or USB is the car; a cast is a cast whatever the phone's own output is.
        assertEquals(OutputKind.CAR, OutputKind.of(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, inCar = true, casting = false))
        assertEquals(OutputKind.CAR, OutputKind.of(null, inCar = true, casting = false))
        assertEquals(OutputKind.CAST, OutputKind.of(AudioDeviceInfo.TYPE_BUILTIN_SPEAKER, inCar = true, casting = true))
        assertEquals(OutputKind.CAST, OutputKind.of(null, inCar = false, casting = true))
    }
}
