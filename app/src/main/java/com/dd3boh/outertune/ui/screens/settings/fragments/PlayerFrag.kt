package com.dd3boh.outertune.ui.screens.settings.fragments

import androidx.compose.material.icons.rounded.EventRepeat
import androidx.compose.material.icons.rounded.Schedule
import com.dd3boh.outertune.utils.BuiltInKeys
import com.dd3boh.outertune.constants.SleepScheduleKey
import com.dd3boh.outertune.constants.SleepScheduleLengthKey
import com.dd3boh.outertune.constants.SleepScheduleStartKey
import com.dd3boh.outertune.playback.ScheduledSleep
import com.dd3boh.outertune.ui.dialog.TimeOfDayDialog
import com.dd3boh.outertune.ui.dialog.formatTimeOfDay
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.statusBars
import androidx.compose.material3.CardDefaults
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.zIndex
import kotlin.math.max
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.HighQuality
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Autorenew
import androidx.compose.material.icons.rounded.ClearAll
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.Headphones
import android.os.Build
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Hearing
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SlowMotionVideo
import androidx.compose.material.icons.rounded.SurroundSound
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.BluetoothAudio
import androidx.compose.material.icons.rounded.Gradient
import androidx.compose.material.icons.rounded.JoinInner
import androidx.compose.material.icons.rounded.Merge
import androidx.compose.material.icons.rounded.Timer
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.collectAsState
import com.dd3boh.outertune.LocalDatabase
import com.dd3boh.outertune.LocalPlayerConnection
import com.dd3boh.outertune.LocalLoudnessRepair
import com.dd3boh.outertune.utils.LoudnessRepair
import com.dd3boh.outertune.utils.NotificationAsk
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import com.dd3boh.outertune.R
import com.dd3boh.outertune.constants.AudioNormalizationKey
import com.dd3boh.outertune.constants.AudioQuality
import com.dd3boh.outertune.constants.AudioQualityKey
import com.dd3boh.outertune.constants.HighPrecisionAudioKey
import com.dd3boh.outertune.constants.HeadTracking3dKey
import com.dd3boh.outertune.constants.HeadTrackingCalibrateKey
import com.dd3boh.outertune.constants.HeadTrackingDriftKey
import com.dd3boh.outertune.constants.HeadTrackingKey
import com.dd3boh.outertune.constants.HeadTrackingResponse
import com.dd3boh.outertune.constants.HeadTrackingResponseKey
import com.dd3boh.outertune.constants.ProximityVolumeKey
import com.dd3boh.outertune.constants.SpatialAudioKey
import com.dd3boh.outertune.constants.SpatialAudioMode
import androidx.compose.material.icons.rounded.AutoAwesome
import com.dd3boh.outertune.constants.AdaptiveQueueModeKey
import com.dd3boh.outertune.constants.SmartShuffleKey
import com.dd3boh.outertune.constants.isOn
import com.dd3boh.outertune.constants.AdaptiveQueueMode
import androidx.compose.material.icons.rounded.AccountCircle
import com.dd3boh.outertune.constants.PlaybackAuthModeKey
import com.dd3boh.outertune.constants.PlaybackAuthMode
import com.dd3boh.outertune.constants.AutoLoadMoreKey
import com.dd3boh.outertune.constants.KeepAliveKey
import com.dd3boh.outertune.constants.SeekIncrement
import com.dd3boh.outertune.constants.SeekIncrementKey
import com.dd3boh.outertune.constants.SkipOnErrorKey
import com.dd3boh.outertune.constants.SkipSilenceKey
import com.dd3boh.outertune.constants.VarispeedKey
import com.dd3boh.outertune.constants.ResumeOnBluetoothKey
import com.dd3boh.outertune.constants.StopMusicOnTaskClearKey
import com.dd3boh.outertune.constants.SleepTimerDefaults
import com.dd3boh.outertune.constants.SleepTimerFadeDurationKey
import com.dd3boh.outertune.constants.ShareAudioFocusKey
import com.dd3boh.outertune.constants.SleepTimerFadeKey
import com.dd3boh.outertune.constants.AutomixKey
import com.dd3boh.outertune.constants.CrossfadeKey
import com.dd3boh.outertune.constants.CrossfadeSecondsKey
import com.dd3boh.outertune.constants.TransitionFadeKey
import com.dd3boh.outertune.constants.TransitionFadeSecondsKey
import com.dd3boh.outertune.playback.automix.Crossfade
import androidx.compose.runtime.LaunchedEffect
import kotlinx.coroutines.delay
import com.dd3boh.outertune.ui.component.ExplainLink
import com.dd3boh.outertune.ui.screens.walkthrough.Tour
import com.dd3boh.outertune.ui.screens.walkthrough.tourTarget
import com.dd3boh.outertune.ui.component.ExplainedPreference
import androidx.compose.material3.Slider
import com.dd3boh.outertune.constants.StageWidthKey
import com.dd3boh.outertune.constants.Unreleased
import com.dd3boh.outertune.constants.SpatialAmbienceKey
import com.dd3boh.outertune.constants.SpatialBassDirectKey
import com.dd3boh.outertune.constants.SpatialStrengthKey
import com.dd3boh.outertune.constants.SpatialRoomKey
import com.dd3boh.outertune.constants.HeadTrackingLeadKey
import com.dd3boh.outertune.playback.BinauralAudioProcessor
import com.dd3boh.outertune.playback.ProximityProbe
import com.dd3boh.outertune.playback.TransitionFadeEnvelope
import com.dd3boh.outertune.ui.component.EnumListPreference
import com.dd3boh.outertune.ui.component.ListPreference
import com.dd3boh.outertune.ui.component.ExplainButton
import com.dd3boh.outertune.ui.component.ExplainPicture
import com.dd3boh.outertune.ui.component.ExplainPicturePanel
import com.dd3boh.outertune.ui.component.SoundStage
import com.dd3boh.outertune.ui.component.ExplainedSwitchPreference
import com.dd3boh.outertune.ui.dialog.InfoLabel
import com.dd3boh.outertune.ui.component.PreferenceEntry
import com.dd3boh.outertune.ui.component.SwitchPreference
import com.dd3boh.outertune.ui.dialog.CounterDialog
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import com.dd3boh.outertune.utils.rememberEnumPreference
import com.dd3boh.outertune.ui.screens.settings.settingRow
import com.dd3boh.outertune.ui.screens.settings.MeaningLine
import com.dd3boh.outertune.utils.rememberPreference
import androidx.compose.material.icons.rounded.Battery5Bar
import androidx.compose.material.icons.rounded.BatterySaver
import com.dd3boh.outertune.constants.FollowPhoneSaverKey
import com.dd3boh.outertune.playback.PhoneBatterySaver
import com.dd3boh.outertune.LocalBatteryMode
import com.dd3boh.outertune.LocalDownloadUtil
import com.dd3boh.outertune.constants.BatteryMode
import com.dd3boh.outertune.constants.BatteryModeKey
import com.dd3boh.outertune.constants.DownloadOnWifiOnlyKey
import com.dd3boh.outertune.playback.BatteryUse

@Composable
fun ColumnScope.PlayerGeneralFrag() {
    val (autoLoadMore, onAutoLoadMoreChange) = rememberPreference(AutoLoadMoreKey, defaultValue = true)

    val context = LocalContext.current
    val (seekIncrement, onSeekIncrementChange) = rememberEnumPreference(
        key = SeekIncrementKey,
        defaultValue = SeekIncrement.OFF
    )

    SwitchPreference(
        modifier = Modifier.tourTarget(Tour.SETTING_AUTO_LOAD_MORE).settingRow(R.string.auto_load_more),
        title = { Text(stringResource(R.string.auto_load_more)) },
        icon = { Icon(Icons.Rounded.Autorenew, null) },
        checked = autoLoadMore,
        onCheckedChange = onAutoLoadMoreChange
    )
    EnumListPreference(
        modifier = Modifier.settingRow(R.string.seek_increment),
        title = { Text(stringResource(R.string.seek_increment))},
        icon = { Icon(Icons.Rounded.FastForward, null) },
        selectedValue = seekIncrement,
        onValueSelected = onSeekIncrementChange,
        valueText = {
            seekIncrement -> SeekIncrement.getString(context, seekIncrement)
        }
    )
}

/**
 * Whether playback may ask YouTube as the signed-in account.
 *
 * Under the audio settings rather than beside the login, because what it changes is how a song is
 * fetched, and the only time anybody goes looking for it is when a song refuses to play.
 */
/**
 * Whether walking away from the phone turns the music down.
 *
 * Needs the scan permission, asked for here rather than at install, because a music player having
 * Bluetooth scanning in its manifest is a thing people are right to be suspicious of. Nothing
 * here wants to know where anyone is, only how strong a signal from headphones already connected
 * happens to be, which is why the permission is declared as never for location.
 */
@Composable
fun ColumnScope.ProximityVolumeFrag() {
    // Android 12 and up. Below that a scan needs permissions the manifest does not ask for, so the
    // switch did nothing and the probe under it threw on reading the adapter.
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
    val (enabled, onEnabledChange) = rememberPreference(ProximityVolumeKey, defaultValue = false)
    val scanPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted -> if (granted) onEnabledChange(true) }
    // Off while Battery use is on Saver: its scan runs for as long as music plays. The switch keeps
    // what was set and has it back when the mode changes.
    val held = saverHolds()

    ExplainedSwitchPreference(
        modifier = Modifier.settingRow(R.string.proximity_volume),
        title = stringResource(R.string.proximity_volume),
        explanation = stringResource(R.string.proximity_volume_explain),
        picture = ExplainPicture.PROXIMITY,
        checked = enabled && !held,
        isEnabled = !held,
        onCheckedChange = { want ->
            if (want && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                scanPermission.launch(android.Manifest.permission.BLUETOOTH_SCAN)
            } else {
                onEnabledChange(want)
            }
        },
    )
    if (held) SaverHoldsLabel()

    if (!enabled) return

    // The signal log is a measurement, not a feature: it writes down every Bluetooth device it
    // hears, so only a debug build shows it.
    if (!Unreleased.SIGNAL_LOG) return

    // Under the setting it belongs to, rather than on the recommendations developer screen where
    // it started. It is a distance measurement for this feature, and nobody would think to look
    // for it beside the engine's tuning constants.
    val context = LocalContext.current
    val probe = remember { ProximityProbe(context) }
    var probeRunning by remember { mutableStateOf(false) }
    var probeStatus by remember { mutableStateOf<String?>(null) }

    val protocol = listOf(
        ProximityProbe.Step(stringResource(R.string.proximity_step_still), 20),
        ProximityProbe.Step(stringResource(R.string.proximity_step_turn), 20),
        ProximityProbe.Step(stringResource(R.string.proximity_step_away), 20),
        ProximityProbe.Step(stringResource(R.string.proximity_step_far), 20),
        ProximityProbe.Step(stringResource(R.string.proximity_step_back), 20),
    )
    val finishedMessage = stringResource(R.string.proximity_step_done)

    DisposableEffect(Unit) { onDispose { probe.stop(); probe.release() } }

    LaunchedEffect(probeRunning) {
        while (probeRunning) {
            probe.tick { probeRunning = false }
            val step = probe.currentStep()
            probeStatus = if (step == null) null
            else context.getString(R.string.proximity_probe_step, step.first.spoken, step.second, probe.status().second)
            delay(400)
        }
    }

    ExplainedPreference(
        title = stringResource(
            if (probeRunning) R.string.proximity_probe_stop else R.string.proximity_probe
        ),
        explanation = stringResource(R.string.proximity_probe_explain),
        description = probeStatus ?: stringResource(R.string.proximity_probe_description),
        onClick = {
            if (probeRunning) {
                probe.stop()
                probeRunning = false
            } else {
                probe.start(protocol, finishedMessage)
                probeRunning = probe.isRunning
            }
        },
    )
}

/**
 * How far apart the binaural renderer's two virtual speakers stand.
 *
 * A knob rather than a choice, so it lives in Advanced, and only where it does anything.
 */
@Composable
fun ColumnScope.StageWidthFrag() {
    val (spatial) = rememberEnumPreference(key = SpatialAudioKey, defaultValue = SpatialAudioMode.OFF)
    if (BatteryUse.spatialAudio(spatial, LocalBatteryMode.current) != SpatialAudioMode.HEADPHONES) return

    val (width, onWidthChange) = rememberPreference(
        StageWidthKey,
        defaultValue = BinauralAudioProcessor.DEFAULT_STAGE_WIDTH.toInt(),
    )
    val (strength, onStrengthChange) = rememberPreference(SpatialStrengthKey, defaultValue = 100)
    val (room, onRoomChange) = rememberPreference(SpatialRoomKey, defaultValue = 0)
    val (bassDirect, onBassDirectChange) = rememberPreference(SpatialBassDirectKey, defaultValue = false)
    val (ambience, onAmbienceChange) = rememberPreference(SpatialAmbienceKey, defaultValue = 0)

    // Where the sound sits round the listener, as these sliders have it, and moving as any of
    // them is dragged: the two speakers where Stage width puts them, as far out of the
    // headphones as Strength has the effect, the walls of the Room, the low notes at the ears
    // where they are left alone, and the room sound of the recording as far to the sides as
    // Ambience moves it. A control that is not offered in this build shows as it is without it.
    val pictured = Unreleased.EXPLAIN_PICTURES
    val foot = remember { mutableFloatStateOf(Float.MAX_VALUE) }
    if (pictured) {
        val tuning = Unreleased.SPATIAL_TUNING
        PinnedStagePicture(
            stage = SoundStage(
                width = width.toFloat(),
                strength = if (tuning) strength / 100f else 1f,
                room = if (tuning) room / 100f else 0f,
                ambience = if (tuning && Unreleased.DIRECT_AMBIENT) ambience / 100f else 0f,
                bassAtEars = tuning && bassDirect,
            ),
            foot = { foot.floatValue },
            // With Stage width alone there is no slider further down to keep it in view for.
            held = tuning,
        )
    }

    Column(Modifier.onGloballyPositioned { foot.floatValue = it.positionInWindow().y + it.size.height }) {
        StageSliderRow(
            modifier = Modifier.settingRow(R.string.stage_width),
            title = stringResource(R.string.stage_width),
            explanation = stringResource(R.string.stage_width_explain),
            description = stringResource(R.string.stage_width_value, width),
            pictured = pictured,
        )
        Slider(
            value = width.toFloat(),
            onValueChange = { onWidthChange(it.toInt()) },
            valueRange = BinauralAudioProcessor.MIN_STAGE_WIDTH..BinauralAudioProcessor.MAX_STAGE_WIDTH,
            modifier = Modifier.padding(horizontal = 16.dp),
        )

        if (!Unreleased.SPATIAL_TUNING) return@Column
        StageSliderRow(
            modifier = Modifier.settingRow(R.string.spatial_strength),
            title = stringResource(R.string.spatial_strength),
            description = stringResource(R.string.spatial_strength_value, strength),
            pictured = pictured,
        )
        Slider(
            value = strength.toFloat(),
            onValueChange = { onStrengthChange(it.toInt()) },
            valueRange = 0f..100f,
            modifier = Modifier.padding(horizontal = 16.dp),
        )
        StageSliderRow(
            modifier = Modifier.settingRow(R.string.spatial_room),
            title = stringResource(R.string.spatial_room),
            description = stringResource(R.string.spatial_room_value, room),
            pictured = pictured,
        )
        Slider(
            value = room.toFloat(),
            onValueChange = { onRoomChange(it.toInt()) },
            valueRange = 0f..100f,
            modifier = Modifier.padding(horizontal = 16.dp),
        )
        SwitchPreference(
            modifier = Modifier.settingRow(R.string.spatial_bass),
            title = { Text(stringResource(R.string.spatial_bass)) },
            checked = bassDirect,
            onCheckedChange = onBassDirectChange,
        )

        if (!Unreleased.DIRECT_AMBIENT) return@Column
        StageSliderRow(
            modifier = Modifier.settingRow(R.string.spatial_ambience),
            title = stringResource(R.string.spatial_ambience),
            description = stringResource(R.string.spatial_ambience_value, ambience),
            pictured = pictured,
        )
        Slider(
            value = ambience.toFloat(),
            onValueChange = { onAmbienceChange(it.toInt()) },
            valueRange = 0f..100f,
            modifier = Modifier.padding(horizontal = 16.dp),
        )
    }
}

/**
 * The row over one of the sliders that set where the sound sits. With the picture over the
 * group it is the name and what is set and no more: the picture shows what the slider does, as
 * it is dragged, and an (i) beside every one of them was four buttons saying less than it does.
 * Without the picture Stage width has its explanation behind an (i), as it was. The others have
 * none to give: they are only offered in builds that have the picture.
 */
@Composable
private fun StageSliderRow(title: String, description: String, pictured: Boolean, explanation: String? = null, modifier: Modifier = Modifier) {
    if (pictured || explanation == null) {
        PreferenceEntry(modifier = modifier, title = { Text(title) }, description = description, onClick = null)
    } else {
        ExplainedPreference(modifier = modifier, title = title, explanation = explanation, description = description)
    }
}

/**
 * The picture of where the sound sits, at the head of the sliders that set it, and held in view
 * under the page's title for as long as any of them is on screen. Left where it stands, it was
 * scrolled off the top by the time a slider further down the group was under a finger, and a
 * picture that moves with a slider has to be seen while the slider is dragged.
 *
 * @param foot where the group of sliders ends, down the window: the picture goes no lower
 * @param held false where the group is one slider: held there, the picture slid down over the
 * slider it is to be seen beside, so it stays where it stands and scrolls with the page
 */
@Composable
private fun PinnedStagePicture(stage: SoundStage, foot: () -> Float, held: Boolean) {
    PinnedPicture(foot = foot, held = held, ground = CardDefaults.elevatedCardColors().containerColor) {
        ExplainPicturePanel(picture = ExplainPicture.SOUND_STAGE, stage = stage)
    }
}

/**
 * A picture at the head of the controls that move it, held in view as [PinnedStagePicture] says.
 * The Recommendations page holds the picture of its row the same way.
 *
 * @param ground the colour of what the controls stand on, drawn behind the picture so that the
 * rows going under it are gone and not showing round its corners
 */
@Composable
internal fun PinnedPicture(foot: () -> Float, held: Boolean, ground: Color, content: @Composable () -> Unit) {
    // Under the status bar and the page's own title, which floats over what scrolls.
    val ceiling = with(LocalDensity.current) { WindowInsets.statusBars.getTop(this) + 64.dp.toPx() }
    val stands = remember { mutableFloatStateOf(0f) }
    val tall = remember { mutableFloatStateOf(0f) }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            // Over the rows that scroll under it while it is held.
            .zIndex(1f)
            // Where it stands in the column, read before it is moved and only where it is
            // drawn, so that scrolling composes nothing.
            .onGloballyPositioned {
                stands.floatValue = it.positionInWindow().y
                tall.floatValue = it.size.height.toFloat()
            }
            .graphicsLayer {
                translationY = stageShift(ceiling, stands.floatValue, tall.floatValue, foot(), held)
            }
            .background(ground)
            // And the touches that fall on it stop here: without this they went through to
            // whatever row was under it, and a tap on the picture moved a slider nobody could
            // see. A drag on it still scrolls the page, which hears of it on the way down.
            .pointerInput(Unit) { }
            .padding(horizontal = 16.dp, vertical = 8.dp)
    ) {
        content()
    }
}

/**
 * How far down from where it stands the stage picture is drawn, to stay under the page's title
 * ([ceiling]) while the page scrolls: no further than the end of its sliders ([foot]), and not at
 * all where it is not [held]. [stands] and [tall] are its own place and height in the window.
 */
internal fun stageShift(ceiling: Float, stands: Float, tall: Float, foot: Float, held: Boolean): Float =
    if (!held) 0f else (ceiling - stands).coerceIn(0f, max(0f, foot - stands - tall))

/** What the audio chain does to the stereo it is given. */
@Composable
fun ColumnScope.SpatialAudioModeFrag() {
    val (mode, onModeChange) = rememberEnumPreference(
        key = SpatialAudioKey,
        defaultValue = SpatialAudioMode.OFF
    )
    val title = stringResource(R.string.spatial_audio)
    // Off while Battery use is on Saver, which keeps the choice for when the mode changes.
    val held = saverHolds()

    EnumListPreference(
        modifier = Modifier.tourTarget(Tour.SETTING_SPATIAL_AUDIO).settingRow(R.string.spatial_audio),
        title = { Text(title) },
        icon = { Icon(Icons.Rounded.SurroundSound, null) },
        trailingContent = {
            ExplainButton(title = title, body = stringResource(R.string.spatial_audio_explain))
        },
        selectedValue = if (held) SpatialAudioMode.OFF else mode,
        isEnabled = !held,
        onValueSelected = onModeChange,
        valueText = {
            when (it) {
                SpatialAudioMode.OFF -> stringResource(R.string.spatial_audio_off)
                SpatialAudioMode.HEADPHONES -> stringResource(R.string.spatial_audio_headphones)
                SpatialAudioMode.SURROUND -> stringResource(R.string.spatial_audio_surround)
            }
        }
    )

    if (held) SaverHoldsLabel() else InfoLabel(stringResource(R.string.spatial_audio_description))
}

/**
 * The dynamic head tracker sensor, if the platform is publishing one right now.
 *
 * Dynamic sensors come and go with the headphones, so a value read once and cached for the life
 * of the composition goes stale the moment they connect or disconnect while this screen is
 * already open. A SensorManager.DynamicSensorCallback is the only way to be told when that
 * happens; the initial value still comes from getDynamicSensorList so a tracker already connected
 * before the screen opened is not missed. HeadTrackingFrag and SpatialAudioFrag's summary both use
 * it, so neither keeps an answer of its own.
 */
@Composable
private fun rememberHeadTrackerSensor(): androidx.compose.runtime.State<android.hardware.Sensor?> {
    val context = LocalContext.current
    val sensorManager = remember(context) {
        context.getSystemService(android.hardware.SensorManager::class.java)
    }
    val tracker = remember {
        mutableStateOf(
            runCatching {
                sensorManager
                    ?.getDynamicSensorList(android.hardware.Sensor.TYPE_HEAD_TRACKER)
                    ?.firstOrNull()
            }.getOrNull()
        )
    }
    DisposableEffect(sensorManager) {
        if (sensorManager == null) return@DisposableEffect onDispose {}
        val callback = object : android.hardware.SensorManager.DynamicSensorCallback() {
            override fun onDynamicSensorConnected(sensor: android.hardware.Sensor) {
                if (sensor.type == android.hardware.Sensor.TYPE_HEAD_TRACKER) tracker.value = sensor
            }

            override fun onDynamicSensorDisconnected(sensor: android.hardware.Sensor) {
                if (sensor.type == android.hardware.Sensor.TYPE_HEAD_TRACKER) tracker.value = null
            }
        }
        sensorManager.registerDynamicSensorCallback(callback)
        onDispose { sensorManager.unregisterDynamicSensorCallback(callback) }
    }
    return tracker
}

/**
 * Whether the soundstage stays put when the listener turns their head.
 *
 * Unless a tracker is published right now it is a row that says there is none, rather than a
 * switch shown greyed out: on nearly every phone this is not a thing that can be turned on, and a
 * permanently dead switch reads as a bug. Only meaningful alongside the headphone renderer, so it
 * follows that setting too.
 */
@Composable
fun ColumnScope.HeadTrackingFrag() {
    val (spatial) = rememberEnumPreference(key = SpatialAudioKey, defaultValue = SpatialAudioMode.OFF)
    val (enabled, onEnabledChange) = rememberPreference(HeadTrackingKey, defaultValue = false)

    val tracker by rememberHeadTrackerSensor()
    val available = tracker != null

    // Spatial audio as it plays: off while Battery use is on Saver.
    if (BatteryUse.spatialAudio(spatial, LocalBatteryMode.current) != SpatialAudioMode.HEADPHONES) return

    // Somewhere to go when the answer is "your phone will not". Most phones will not, and being
    // told that is only half of it: the other half is being able to say so when your headphones
    // do have it and this still says they do not.
    val reportLinks = listOfNotNull(
        ExplainLink(stringResource(R.string.link_wiki), HEAD_TRACKING_WIKI),
        // InterTune's tracker, not a fork's (FORKS.md).
        ExplainLink(stringResource(R.string.link_report), HEAD_TRACKING_ISSUE).takeIf { BuiltInKeys.official },
    )

    // One mark for the tour, on whichever of the two rows is there: it is the same setting
    // whether or not this phone can switch it on.
    val tourMark = Modifier.tourTarget(Tour.SETTING_HEAD_TRACKING)
    if (!available) {
        // A row rather than a dead switch. A switch that cannot be moved invites people to keep
        // trying it, and greying the whole row would fade the one thing they need to tap.
        ExplainedPreference(
            modifier = tourMark.settingRow(R.string.head_tracking),
            title = stringResource(R.string.head_tracking),
            description = stringResource(R.string.head_tracking_none),
            explanation = stringResource(R.string.head_tracking_explain),
            picture = ExplainPicture.HEAD_TRACKING,
            footer = stringResource(R.string.head_tracking_report_prompt),
            links = reportLinks,
        )
        return
    }

    ExplainedSwitchPreference(
        modifier = tourMark.settingRow(R.string.head_tracking),
        title = stringResource(R.string.head_tracking),
        explanation = stringResource(R.string.head_tracking_explain),
        picture = ExplainPicture.HEAD_TRACKING,
        footer = stringResource(R.string.head_tracking_report_prompt),
        links = reportLinks,
        checked = enabled,
        onCheckedChange = onEnabledChange,
    )

    if (!enabled || !available) return

    val (response, onResponseChange) = rememberEnumPreference(
        key = HeadTrackingResponseKey,
        defaultValue = HeadTrackingResponse.BALANCED,
    )
    val responseTitle = stringResource(R.string.head_tracking_response)

    EnumListPreference(
        modifier = Modifier.settingRow(R.string.head_tracking_response),
        title = { Text(responseTitle) },
        icon = { Icon(Icons.Rounded.Speed, null) },
        trailingContent = {
            ExplainButton(
                title = responseTitle,
                body = stringResource(R.string.head_tracking_response_explain),
            )
        },
        selectedValue = response,
        onValueSelected = onResponseChange,
        valueText = {
            when (it) {
                HeadTrackingResponse.SMOOTH -> stringResource(R.string.head_tracking_response_smooth)
                HeadTrackingResponse.BALANCED -> stringResource(R.string.head_tracking_response_balanced)
                HeadTrackingResponse.QUICK -> stringResource(R.string.head_tracking_response_quick)
                HeadTrackingResponse.INSTANT -> stringResource(R.string.head_tracking_response_instant)
            }
        },
    )

    InfoLabel(stringResource(R.string.head_tracking_response_description))

    val (threeD, onThreeDChange) = rememberPreference(HeadTracking3dKey, defaultValue = false)
    ExplainedSwitchPreference(
        modifier = Modifier.settingRow(R.string.head_tracking_3d),
        title = stringResource(R.string.head_tracking_3d),
        description = stringResource(R.string.head_tracking_3d_description),
        explanation = stringResource(R.string.head_tracking_3d_explain),
        checked = threeD,
        onCheckedChange = onThreeDChange,
    )

    // The delay between rendering a sample and hearing it is mostly whichever Bluetooth codec got
    // negotiated, and the platform reports no latency for that route, so it cannot be measured
    // from inside the app. Tuned by ear, once, against the hardware in use.
    val (lead, onLeadChange) = rememberPreference(HeadTrackingLeadKey, defaultValue = 260)
    ExplainedPreference(
        modifier = Modifier.settingRow(R.string.head_tracking_lead),
        title = stringResource(R.string.head_tracking_lead),
        explanation = stringResource(R.string.head_tracking_lead_full_explain),
        description = stringResource(R.string.head_tracking_lead_value, lead),
    )
    Slider(
        value = lead.toFloat(),
        onValueChange = { onLeadChange(it.toInt()) },
        valueRange = 0f..500f,
        modifier = Modifier.padding(horizontal = 16.dp),
    )

    // Measured once rather than guessed or bled away continuously. Thirty seconds of a head that
    // is not moving is, by definition, thirty seconds of drift, and a slope can be subtracted
    // forever after without ever following a real turn.
    val (calibratedAt, onCalibrate) = rememberPreference(HeadTrackingCalibrateKey, defaultValue = 0L)
    val (drift) = rememberPreference(HeadTrackingDriftKey, defaultValue = 0f)
    var elapsed by remember { mutableStateOf(0L) }

    LaunchedEffect(calibratedAt) {
        if (calibratedAt == 0L) return@LaunchedEffect
        while (true) {
            elapsed = System.currentTimeMillis() - calibratedAt
            if (elapsed > CALIBRATION_MS) break
            delay(250)
        }
    }

    val running = calibratedAt != 0L && elapsed in 0..CALIBRATION_MS
    ExplainedPreference(
        modifier = Modifier.settingRow(R.string.head_tracking_calibrate),
        title = stringResource(R.string.head_tracking_calibrate),
        explanation = stringResource(R.string.head_tracking_calibrate_explain),
        description = when {
            running -> pluralStringResource(
                R.plurals.head_tracking_calibrate_running,
                ((CALIBRATION_MS - elapsed) / 1000).toInt(),
                ((CALIBRATION_MS - elapsed) / 1000).toInt(),
            )
            drift != 0f -> stringResource(R.string.head_tracking_calibrate_done, drift)
            else -> stringResource(R.string.head_tracking_calibrate_never)
        },
        onClick = { if (!running) onCalibrate(System.currentTimeMillis()) },
    )
}

private val HEAD_TRACKING_WIKI: String get() = com.dd3boh.outertune.constants.WikiLinks.HEAD_TRACKING

/**
 * Pre-filled so a report arrives with the one thing that actually identifies the problem. On the tracker the
 * address book names (Links.ISSUES).
 */
private val HEAD_TRACKING_ISSUE: String
    get() = "${com.dd3boh.outertune.constants.Links.ISSUES}/new?labels=head+tracking&title=Head+tracking+not+detected&body=" +
        "Headphones%3A%20%0APhone%3A%20%0AAndroid%20version%3A%20%0A%0A" +
        "Output%20of%20%60adb%20shell%20dumpsys%20sensorservice%20%7C%20grep%20head_tracker%60%3A%0A"

/** Thirty seconds, matching HeadTracking.CALIBRATION_NANOS. */
private const val CALIBRATION_MS = 30_000L

/** 32 bit float through the audio chain, at the cost of the low power offload path. */
@Composable
fun ColumnScope.HighPrecisionAudioFrag() {
    val (enabled, onEnabledChange) = rememberPreference(HighPrecisionAudioKey, defaultValue = false)

    ExplainedSwitchPreference(
        title = stringResource(R.string.high_precision_audio),
        description = stringResource(R.string.high_precision_audio_description),
        explanation = stringResource(R.string.high_precision_audio_explain),
        checked = enabled,
        onCheckedChange = onEnabledChange,
    )
}

/**
 * Whether radios keep up to date: songs further down a radio make way for fresh picks as the
 * listener skips, finishes and likes (AdaptivePass). A switch since 0.12: only radios and mixes
 * ever change, so of the three stored values two mean on, and turning it on stores the default.
 */
@Composable
fun ColumnScope.AdaptiveQueueFrag() {
    val (mode, onModeChange) = rememberEnumPreference(
        key = AdaptiveQueueModeKey,
        defaultValue = AdaptiveQueueMode.AUTOPLAY_ONLY
    )

    ExplainedSwitchPreference(
        title = stringResource(R.string.adaptive_queue),
        modifier = Modifier.tourTarget(Tour.SETTING_ADAPTIVE_QUEUE).settingRow(R.string.adaptive_queue),
        explanation = stringResource(R.string.adaptive_queue_explain),
        icon = { Icon(Icons.Rounded.AutoAwesome, null) },
        checked = mode.isOn,
        onCheckedChange = { onModeChange(if (it) AdaptiveQueueMode.AUTOPLAY_ONLY else AdaptiveQueueMode.OFF) },
    )
}

/**
 * Smart Shuffle's switch (Unreleased.SMART_SHUFFLE), under Keep radios up to date: on, the shuffle button has a third
 * step while a playlist or an album plays, which mixes songs that fit into the queue (playback/SmartShuffle.kt). Off
 * until it is turned on, unlike Spotify's: a playlist is what the person put in it (his rule of 5 Dec 2026). Composed
 * only with the flag on. Turned off, its songs leave every queue, and shuffle stays as it is.
 */
@Composable
fun ColumnScope.SmartShuffleFrag() {
    val (enabled, onEnabledChange) = rememberPreference(SmartShuffleKey, defaultValue = false)

    ExplainedSwitchPreference(
        title = stringResource(R.string.smart_shuffle),
        modifier = Modifier.settingRow(R.string.smart_shuffle),
        explanation = stringResource(R.string.smart_shuffle_explain),
        icon = { Icon(painterResource(R.drawable.shuffle_smart), null) },
        checked = enabled,
        onCheckedChange = onEnabledChange,
    )
}

/**
 * Whether songs fade into one another, and over how long.
 *
 * Named for what it does rather than for what people ask for. The songs play one after the other
 * and never overlap, so it is not a crossfade, and the description says as much rather than
 * letting the name promise one. The length only matters once it is on, so it only appears then.
 */
@Composable
fun ColumnScope.TransitionFadeFrag() {
    val (enabled, onEnabledChange) = rememberPreference(TransitionFadeKey, defaultValue = false)
    // AutoMix carries each song into the next by itself, so while it is on the fade has nothing
    // to do, and the row says so rather than offering a switch that changes nothing. With Mix it
    // is on only in the playlists whose switch is on, and the fade stays for everything else.
    val automixOn = if (Unreleased.AUTOMIX && !Unreleased.AUTOMIX_EDITOR) rememberPreference(AutomixKey, defaultValue = false).value else false
    // Crossfade carries each song into the next as well, wherever it is on, so the same holds.
    val crossfadeOn = if (Unreleased.CROSSFADE) rememberPreference(CrossfadeKey, defaultValue = false).value else false
    // Off while Battery use is on Saver, which keeps the switch's setting for when the mode changes.
    val held = saverHolds()

    ExplainedSwitchPreference(
        modifier = Modifier.tourTarget(Tour.SETTING_TRANSITION_FADE).settingRow(R.string.transition_fade),
        title = stringResource(R.string.transition_fade),
        description = stringResource(
            when {
                automixOn -> R.string.transition_fade_automix_on
                crossfadeOn -> R.string.transition_fade_crossfade_on
                else -> R.string.transition_fade_description
            },
        ),
        explanation = stringResource(R.string.transition_fade_explain),
        picture = ExplainPicture.FADE,
        icon = { Icon(Icons.Rounded.Gradient, null) },
        checked = enabled && !held,
        isEnabled = !held && !automixOn && !crossfadeOn,
        onCheckedChange = onEnabledChange,
    )
    if (held) SaverHoldsLabel()

    if (!enabled || held || automixOn || crossfadeOn) return

    val (seconds, onSecondsChange) = rememberPreference(
        TransitionFadeSecondsKey,
        defaultValue = TransitionFadeEnvelope.DEFAULT_SECONDS,
    )
    ListPreference(
        modifier = Modifier.settingRow(R.string.transition_fade_length),
        title = { Text(stringResource(R.string.transition_fade_length)) },
        icon = { Icon(Icons.Rounded.Timer, null) },
        selectedValue = seconds,
        values = TransitionFadeEnvelope.SECONDS_CHOICES,
        valueText = { pluralStringResource(R.plurals.transition_fade_length_value, it, it) },
        onValueSelected = onSecondsChange,
    )
}

/**
 * Crossfade: a song that ends by itself fades out while the next one fades in, on AutoMix's stage.
 * Composed only while Unreleased.CROSSFADE is on, under the fade it stands in for, and off until it
 * is switched on. Its length only matters once it is on, so it only appears then, as the fade's does.
 */
@Composable
fun ColumnScope.CrossfadeFrag() {
    val (enabled, onEnabledChange) = rememberPreference(CrossfadeKey, defaultValue = false)

    ExplainedSwitchPreference(
        modifier = Modifier.settingRow(R.string.crossfade),
        title = stringResource(R.string.crossfade),
        explanation = stringResource(R.string.crossfade_note),
        icon = { Icon(Icons.Rounded.Merge, null) },
        checked = enabled,
        onCheckedChange = onEnabledChange,
    )

    if (!enabled) return

    val (seconds, onSecondsChange) = rememberPreference(CrossfadeSecondsKey, defaultValue = Crossfade.DEFAULT_SECONDS)
    ListPreference(
        modifier = Modifier.settingRow(R.string.crossfade_length),
        title = { Text(stringResource(R.string.crossfade_length)) },
        icon = { Icon(Icons.Rounded.Timer, null) },
        selectedValue = seconds,
        values = Crossfade.SECONDS_CHOICES,
        valueText = { pluralStringResource(R.plurals.transition_fade_length_value, it, it) },
        onValueSelected = onSecondsChange,
    )
}

/**
 * AutoMix: a song that ends by itself blends into the next one. Composed only while
 * Unreleased.AUTOMIX is on, under the fade it stands in for, and off until it is switched on.
 */
@Composable
fun ColumnScope.AutomixFrag() {
    val (enabled, onEnabledChange) = rememberPreference(AutomixKey, defaultValue = false)

    ExplainedSwitchPreference(
        title = stringResource(R.string.automix),
        explanation = stringResource(R.string.automix_explain),
        icon = { Icon(Icons.Rounded.JoinInner, null) },
        checked = enabled,
        onCheckedChange = onEnabledChange,
    )
}

@Composable
fun ColumnScope.PlaybackAuthFrag() {
    val (authMode, onAuthModeChange) = rememberEnumPreference(
        key = PlaybackAuthModeKey,
        defaultValue = PlaybackAuthMode.WHEN_REFUSED
    )

    EnumListPreference(
        modifier = Modifier.settingRow(R.string.playback_auth_mode),
        title = { Text(stringResource(R.string.playback_auth_mode)) },
        icon = { Icon(Icons.Rounded.AccountCircle, null) },
        selectedValue = authMode,
        onValueSelected = onAuthModeChange,
        valueText = {
            when (it) {
                PlaybackAuthMode.NEVER -> stringResource(R.string.playback_auth_never)
                PlaybackAuthMode.WHEN_REFUSED -> stringResource(R.string.playback_auth_when_refused)
                PlaybackAuthMode.ALWAYS -> stringResource(R.string.playback_auth_always)
            }
        }
    )

    InfoLabel(stringResource(R.string.playback_auth_mode_description))
}

@Composable
fun ColumnScope.AudioQualityFrag() {
    val (audioQuality, onAudioQualityChange) = rememberEnumPreference(
        key = AudioQualityKey,
        defaultValue = AudioQuality.AUTO
    )
    // Battery use on Saver streams at Low on mobile data where Audio quality is Auto. Said only there:
    // Low is Low already, and High and Highest are never lowered (BatteryUse.quality).
    val lowered = BatteryUse.lowersQuality(audioQuality, LocalBatteryMode.current)

    EnumListPreference(
        modifier = Modifier.tourTarget(Tour.SETTING_AUDIO_QUALITY).settingRow(R.string.audio_quality),
        title = { Text(stringResource(R.string.audio_quality)) },
        icon = { Icon(Icons.Rounded.HighQuality, null) },
        content = if (lowered) {
            @Composable { MeaningLine(stringResource(R.string.battery_saver_quality_note)) }
        } else null,
        selectedValue = audioQuality,
        onValueSelected = onAudioQualityChange,
        valueText = {
            when (it) {
                AudioQuality.MAX -> stringResource(R.string.audio_quality_max)
                AudioQuality.AUTO -> stringResource(R.string.audio_quality_auto)
                AudioQuality.HIGH -> stringResource(R.string.audio_quality_high)
                AudioQuality.LOW -> stringResource(R.string.audio_quality_low)
            }
        }
    )

    // What the control above actually produced. Bitrate and sample rate have always been recorded
    // for every track and have always been on display, but only in the details dialog three taps
    // into a menu and written as "48000 Hz", which is a developer's answer to a listener's
    // question. Under the tier that decides it, you can change the setting and watch the number
    // change, which is the only way to tell that any of this is doing anything.
    val database = LocalDatabase.current
    val playerConnection = LocalPlayerConnection.current
    val mediaMetadata by (playerConnection?.mediaMetadata ?: remember { MutableStateFlow(null) })
        .collectAsState()
    val currentId = mediaMetadata?.id
    val format by remember(currentId) {
        if (currentId == null) flowOf(null) else database.format(currentId)
    }.collectAsState(initial = null)

    val resolved = format?.let {
        listOfNotNull(
            readableCodec(it.codecs),
            it.bitrate.takeIf { rate -> rate > 0 }?.let { rate -> "${rate / 1000} kbps" },
            readableSampleRate(it.sampleRate),
        ).joinToString(", ").ifBlank { null }
    }

    // Value stacked under the label rather than set against it on the right. A trailing slot was
    // the first arrangement and it read badly: the note wraps to four lines beside a value that is
    // the actual answer, so the eye lands on the caveat first and the number gets squeezed into
    // the margin.
    val lossless = stringResource(R.string.audio_quality_no_lossless)
    val quality = resolved ?: stringResource(R.string.audio_quality_now_nothing)

    PreferenceEntry(
        title = { Text(stringResource(R.string.audio_quality_now)) },
        description = if (audioQuality == AudioQuality.MAX) "$quality\n$lossless" else quality,
        icon = { Icon(Icons.Rounded.Speed, null) },
        onClick = null,
    )
}

/**
 * Battery use: how much the app does while music plays (BatteryUse). Full is the app as it always
 * was, Balanced everyone's default, Saver the least, and the line under the choice says what it
 * turns down. On a page of its own (BatterySettings), since it changes the whole app.
 *
 * The rule for settings set by hand, as BatteryUse has it: a mode never writes one. It is applied
 * where each setting is used, so leaving Saver gives every effect, quality and style back as it was
 * set, and each row that Saver holds says so under it (SaverHoldsLabel). This row keeps its own
 * key and nothing else; it reads Download on Wi-Fi only to tell the downloads already queued at once.
 * Only offered where Unreleased.BATTERY_MODES is on, which the list and the route ask first.
 */
@Composable
fun ColumnScope.BatteryUseFrag() {
    val (mode, onModeChange) = rememberEnumPreference(BatteryModeKey, defaultValue = BatteryUse.DEFAULT)
    val (wifiOnly) = rememberPreference(DownloadOnWifiOnlyKey, defaultValue = false)
    // Saver while the phone's own battery saver is on, on for everyone (his ask of 25 Oct 2026):
    // nothing is written when the phone's saver turns on or off, so the mode picked here stands
    // for after (BatteryUse.effective, PhoneBatterySaver).
    val (followPhone, onFollowPhoneChange) = rememberPreference(FollowPhoneSaverKey, defaultValue = BatteryUse.FOLLOW_PHONE_DEFAULT)
    val phoneSaverOn by PhoneBatterySaver.on.collectAsState()
    val downloadUtil = LocalDownloadUtil.current
    val title = stringResource(R.string.battery_use)

    EnumListPreference(
        modifier = Modifier.settingRow(R.string.battery_use),
        title = { Text(title) },
        icon = { Icon(Icons.Rounded.Battery5Bar, null) },
        trailingContent = {
            ExplainButton(title = title, body = stringResource(R.string.battery_use_explain))
        },
        content = { MeaningLine(batteryUseLine(mode)) },
        selectedValue = mode,
        onValueSelected = {
            onModeChange(it)
            // Downloads queued or running follow at once, as they do for the switch itself.
            downloadUtil.setDownloadRequirements(BatteryUse.downloadsOnWifiOnly(wifiOnly, BatteryUse.effective(it, followPhone, phoneSaverOn)))
        },
        valueText = { batteryUseName(it) },
        valueDescription = { batteryUseLine(it) },
    )

    SwitchPreference(
        modifier = Modifier.settingRow(R.string.battery_follow_phone),
        title = { Text(stringResource(R.string.battery_follow_phone)) },
        description = stringResource(R.string.battery_follow_phone_description),
        icon = { Icon(Icons.Rounded.BatterySaver, null) },
        checked = followPhone,
        onCheckedChange = { want ->
            onFollowPhoneChange(want)
            downloadUtil.setDownloadRequirements(BatteryUse.downloadsOnWifiOnly(wifiOnly, BatteryUse.effective(mode, want, phoneSaverOn)))
        },
    )
    if (BatteryUse.saverFromPhone(mode, followPhone, phoneSaverOn)) InfoLabel(stringResource(R.string.battery_follow_phone_now))
}

@Composable
private fun batteryUseName(mode: BatteryMode): String = stringResource(
    when (mode) {
        BatteryMode.FULL -> R.string.battery_use_full
        BatteryMode.BALANCED -> R.string.battery_use_balanced
        BatteryMode.SAVER -> R.string.battery_use_saver
    }
)

@Composable
private fun batteryUseLine(mode: BatteryMode): String = stringResource(
    when (mode) {
        BatteryMode.FULL -> R.string.battery_use_full_description
        BatteryMode.BALANCED -> R.string.battery_use_balanced_description
        BatteryMode.SAVER -> R.string.battery_use_saver_description
    }
)

/** Whether Battery use is on Saver, which holds the sound effects off: for the rows it holds. */
@Composable
internal fun saverHolds(): Boolean = BatteryUse.holdsEffects(LocalBatteryMode.current)

/**
 * The note under a row that Battery use holds while it is on Saver. The row shows what plays now
 * and is greyed; the setting keeps what was set, and has it back as soon as the mode changes.
 */
@Composable
internal fun SaverHoldsLabel() = InfoLabel(stringResource(R.string.battery_saver_holds_note))

/** The codec string YouTube returns, as a name somebody would recognise. */
private fun readableCodec(codecs: String?): String? = when {
    codecs.isNullOrBlank() -> null
    codecs.startsWith("opus") -> "Opus"
    codecs.startsWith("mp4a") -> "AAC"
    codecs.startsWith("vorbis") -> "Vorbis"
    codecs.startsWith("flac") -> "FLAC"
    codecs.startsWith("ec-3") -> "E-AC-3"
    codecs.startsWith("ac-3") -> "AC-3"
    else -> codecs.substringBefore('.').uppercase()
}

/** 48000 reads as 48 kHz, 44100 as 44.1 kHz. Nobody thinks in hertz about a song. */
private fun readableSampleRate(sampleRate: Int?): String? {
    if (sampleRate == null || sampleRate <= 0) return null
    val kilohertz = sampleRate / 1000.0
    return if (kilohertz % 1.0 == 0.0) "${kilohertz.toInt()} kHz"
    else "%.1f kHz".format(kilohertz)
}

@Composable
fun ColumnScope.AudioEffectsFrag() {
    val (skipSilence, onSkipSilenceChange) = rememberPreference(key = SkipSilenceKey, defaultValue = false)

    val (audioNormalization, onAudioNormalizationChange) = rememberPreference(
        key = AudioNormalizationKey,
        defaultValue = true
    )

    SwitchPreference(
        modifier = Modifier.settingRow(R.string.audio_normalization),
        title = { Text(stringResource(R.string.audio_normalization)) },
        icon = { Icon(Icons.AutoMirrored.Rounded.VolumeUp, null) },
        checked = audioNormalization,
        onCheckedChange = onAudioNormalizationChange
    )
    SwitchPreference(
        modifier = Modifier.settingRow(R.string.skip_silence),
        title = { Text(stringResource(R.string.skip_silence)) },
        icon = { Icon(painterResource(R.drawable.skip_next), null) },
        checked = skipSilence,
        onCheckedChange = onSkipSilenceChange
    )
    // Varispeed (#225), where Metrolist keeps it, among the player's own settings: Tempo and Pitch then moves the
    // pitch with the speed. The icon is the one of the speed row it changes.
    if (Unreleased.VARISPEED) {
        val (varispeed, onVarispeedChange) = rememberPreference(key = VarispeedKey, defaultValue = false)
        SwitchPreference(
            modifier = Modifier.tourTarget(Tour.SETTING_VARISPEED).settingRow(R.string.varispeed),
            title = { Text(stringResource(R.string.varispeed)) },
            icon = { Icon(Icons.Rounded.SlowMotionVideo, null) },
            checked = varispeed,
            onCheckedChange = onVarispeedChange
        )
    }

    LoudnessRepairEntry()
}

/**
 * Looks up the real loudness for songs that are missing it.
 *
 * Sits under the normalisation switch because it only matters to someone who has normalisation on
 * and is still hearing uneven volumes. Deliberately NOT hidden when normalisation is off: the
 * person most likely to have switched it off is the person the uneven volumes drove away from it.
 */
@Composable
fun LoudnessRepairEntry() {
    val database = LocalDatabase.current
    val repair = LocalLoudnessRepair.current
    val state by repair.state.collectAsState()

    // The result lives on a singleton, so without this a finished run would still be reported the
    // next time the screen is opened, days later, alongside a count that has moved on since.
    DisposableEffect(Unit) {
        onDispose { repair.acknowledge() }
    }
    val missing by remember { database.countFormatsMissingLoudness() }.collectAsState(initial = 0)

    val description = when (val s = state) {
        is LoudnessRepair.State.Running ->
            stringResource(R.string.loudness_repair_running, s.done, s.total, s.repaired)

        is LoudnessRepair.State.Finished -> when {
            s.stoppedEarly -> stringResource(R.string.loudness_repair_stopped, s.repaired)
            s.unavailable > 0 ->
                stringResource(R.string.loudness_repair_done_partial, s.repaired, s.unavailable)

            else -> stringResource(R.string.loudness_repair_done, s.repaired)
        }

        is LoudnessRepair.State.Blocked -> stringResource(R.string.loudness_repair_blocked, s.repaired)
        LoudnessRepair.State.Offline -> stringResource(R.string.loudness_repair_offline)
        LoudnessRepair.State.NothingToDo -> stringResource(R.string.loudness_repair_none)
        LoudnessRepair.State.Idle ->
            if (missing > 0) stringResource(R.string.loudness_repair_available, missing)
            else stringResource(R.string.loudness_repair_none)
    }

    PreferenceEntry(
        modifier = Modifier.settingRow(R.string.loudness_repair),
        title = { Text(stringResource(R.string.loudness_repair)) },
        description = description,
        icon = { Icon(Icons.Rounded.AutoFixHigh, null) },
        // Nothing to do is not a failure, but it should not be a button either.
        isEnabled = state is LoudnessRepair.State.Running || missing > 0,
        onClick = {
            if (repair.isRunning) repair.cancel() else repair.start()
        }
    )
}

@Composable
fun ColumnScope.PlaybackBehaviourFrag() {
    val keepAlive by rememberPreference(key = KeepAliveKey, defaultValue = false)
    val (skipOnErrorKey, onSkipOnErrorChange) = rememberPreference(key = SkipOnErrorKey, defaultValue = false)
    val (stopMusicOnTaskClear, onStopMusicOnTaskClearChange) = rememberPreference(
        key = StopMusicOnTaskClearKey,
        defaultValue = true
    )

    val (shareAudioFocus, onShareAudioFocusChange) = rememberPreference(
        key = ShareAudioFocusKey,
        defaultValue = false
    )
    val (resumeOnBluetooth, onResumeOnBluetoothChange) = rememberPreference(
        key = ResumeOnBluetoothKey,
        defaultValue = false
    )
    val (sleepTimerFade, onSleepTimerFadeChange) = rememberPreference(
        key = SleepTimerFadeKey,
        defaultValue = SleepTimerDefaults.FADE_ENABLED
    )
    val (sleepTimerFadeDuration, onSleepTimerFadeDurationChange) = rememberPreference(
        key = SleepTimerFadeDurationKey,
        defaultValue = SleepTimerDefaults.FADE_DURATION_SECONDS
    )

    var showSleepTimerFadeDur by remember {
        mutableStateOf(false)
    }

    SwitchPreference(
        modifier = Modifier.settingRow(R.string.auto_skip_next_on_error),
        title = { Text(stringResource(R.string.auto_skip_next_on_error)) },
        icon = { Icon(Icons.Rounded.SkipNext, null) },
        checked = skipOnErrorKey,
        onCheckedChange = onSkipOnErrorChange
    )
    SwitchPreference(
        modifier = Modifier.settingRow(R.string.stop_music_on_task_clear),
        title = { Text(stringResource(R.string.stop_music_on_task_clear)) },
        icon = { Icon(Icons.Rounded.ClearAll, null) },
        isEnabled = !keepAlive,
        checked = stopMusicOnTaskClear,
        onCheckedChange = onStopMusicOnTaskClearChange,
    )
    // The caveats moved behind the i button. A row description is a label, not a paragraph.
    ExplainedSwitchPreference(
        modifier = Modifier.settingRow(R.string.share_audio_focus),
        title = stringResource(R.string.share_audio_focus),
        explanation = stringResource(R.string.share_audio_focus_explain),
        icon = { Icon(Icons.Rounded.Hearing, null) },
        checked = shareAudioFocus,
        onCheckedChange = onShareAudioFocusChange,
    )
    // Under the rows about what stops the music, since it is about what starts it again. No
    // permission to ask for: the audio manager says which outputs come and go to any app.
    SwitchPreference(
        modifier = Modifier.tourTarget(Tour.SETTING_RESUME_BLUETOOTH).settingRow(R.string.resume_on_bluetooth),
        title = { Text(stringResource(R.string.resume_on_bluetooth)) },
        icon = { Icon(Icons.Rounded.BluetoothAudio, null) },
        checked = resumeOnBluetooth,
        onCheckedChange = onResumeOnBluetoothChange,
    )
    // One row for the fade, its length or Off (Ti-Die's review, his answer of 19 Nov 2026): a length of 0
    // is no fade. The switch in the sleep timer's sheet still turns it on and off, with the length kept.
    PreferenceEntry(
        modifier = Modifier.settingRow(R.string.sleep_timer_fade),
        title = { Text(stringResource(R.string.sleep_timer_fade)) },
        description = if (sleepTimerFade) stringResource(R.string.sleep_timer_fade_duration_value, sleepTimerFadeDuration)
        else stringResource(R.string.sleep_timer_fade_off),
        icon = { Icon(Icons.Rounded.Bedtime, null) },
        onClick = { showSleepTimerFadeDur = true }
    )
    SleepScheduleFrag()

    /**
     * ---------------------------
     * Dialogs
     * ---------------------------
     */


    if (showSleepTimerFadeDur) {
        CounterDialog(
            title = stringResource(R.string.sleep_timer_fade_duration),
            initialValue = if (sleepTimerFade) sleepTimerFadeDuration else 0,
            upperBound = SleepTimerDefaults.FADE_DURATION_RANGE.last,
            lowerBound = 0,
            unitDisplay = " s",
            onDismiss = { showSleepTimerFadeDur = false },
            onConfirm = {
                showSleepTimerFadeDur = false
                SleepFadeChoice.of(it)?.let(onSleepTimerFadeDurationChange)
                onSleepTimerFadeChange(it > 0)
            },
            onCancel = {
                showSleepTimerFadeDur = false
            }
        )
    }
}

/**
 * The sleep timer on a schedule (ScheduledSleep), under the sleep timer's fade: a switch, and once
 * it is on, the time it starts at and how long it runs. The values shown are the ones the service
 * reads, kept to what they can be, so the row says what will happen.
 */
@Composable
fun ColumnScope.SleepScheduleFrag() {
    val context = LocalContext.current
    val (on, onOnChange) = rememberPreference(SleepScheduleKey, defaultValue = false)
    val (storedStart, onStartChange) = rememberPreference(SleepScheduleStartKey, defaultValue = ScheduledSleep.DEFAULT_START)
    val (storedLength, onLengthChange) = rememberPreference(SleepScheduleLengthKey, defaultValue = ScheduledSleep.DEFAULT_LENGTH)
    val start = ScheduledSleep.startOf(storedStart)
    val length = ScheduledSleep.lengthOf(storedLength)
    val time = formatTimeOfDay(context, start)
    var showStart by remember { mutableStateOf(false) }

    ExplainedSwitchPreference(
        title = stringResource(R.string.sleep_schedule),
        description = stringResource(R.string.sleep_schedule_description, time, pluralStringResource(R.plurals.minute, length, length)),
        explanation = stringResource(R.string.sleep_schedule_explain),
        icon = { Icon(Icons.Rounded.EventRepeat, null) },
        checked = on,
        // Its timer starts by itself at night, with no screen to ask on: turning it on is the use that asks (NotificationAsk).
        onCheckedChange = { onOnChange(it); if (it) NotificationAsk.atUse() },
        modifier = Modifier.tourTarget(Tour.SETTING_SLEEP_SCHEDULE).settingRow(R.string.sleep_schedule),
    )

    if (showStart) {
        TimeOfDayDialog(
            title = stringResource(R.string.sleep_schedule_start),
            minuteOfDay = start,
            onDismiss = { showStart = false },
            onConfirm = {
                showStart = false
                onStartChange(it)
            },
        )
    }

    if (!on) return

    PreferenceEntry(
        modifier = Modifier.settingRow(R.string.sleep_schedule_start),
        title = { Text(stringResource(R.string.sleep_schedule_start)) },
        description = time,
        icon = { Icon(Icons.Rounded.Schedule, null) },
        onClick = { showStart = true },
    )
    ListPreference(
        modifier = Modifier.settingRow(R.string.sleep_schedule_length),
        title = { Text(stringResource(R.string.sleep_schedule_length)) },
        icon = { Icon(Icons.Rounded.Timer, null) },
        selectedValue = length,
        values = ScheduledSleep.LENGTHS,
        valueText = { pluralStringResource(R.plurals.minute, it, it) },
        onValueSelected = onLengthChange,
    )
}

/**
 * What this device can do for spatial audio, read straight from the platform.
 *
 * Read-only for now. It exists so the answer to "would head-tracked spatial audio work on my
 * phone with my headphones" can be read off the settings screen rather than guessed at: the
 * spatialiser's level, whether it is on, whether a head tracker is present (the Sony XM5 exposes
 * the standard Android head tracker, so it should be), and whether plain stereo would be
 * spatialised or, as on most devices, only multichannel, which is what decides whether InterTune
 * has to upmix. Android 13 and later only; older devices see one line saying so.
 */
@Composable
fun ColumnScope.SpatialAudioFrag() {
    val context = LocalContext.current
    val tracker = rememberHeadTrackerSensor().value
    val summary = remember(tracker) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return@remember null
        runCatching {
            val sensors = context.getSystemService(android.hardware.SensorManager::class.java)
            // Whether the phone has the machinery for external sensors at all. This is the line
            // most devices fail, and it fails silently: without it the headphones stream
            // orientation into the kernel and nothing ever reads it.
            val canDiscover = sensors?.isDynamicSensorDiscoverySupported == true

            val head = when {
                tracker != null -> context.getString(
                    R.string.spatial_audio_status_tracking,
                    tracker.name,
                    tracker.maxDelay.takeIf { it > 0 }?.let { 1_000_000 / it } ?: 25,
                )
                !canDiscover -> context.getString(R.string.spatial_audio_status_no_discovery)
                else -> context.getString(R.string.spatial_audio_status_no_tracker)
            }

            // The platform's own spatialiser, which is a separate thing entirely and reports
            // nothing about whether InterTune can render. Worth showing because people looking at
            // this screen are usually trying to work out why the phone's own one does nothing.
            val sp = context.getSystemService(android.media.AudioManager::class.java).spatializer
            val platform = when {
                sp.immersiveAudioLevel == android.media.Spatializer.SPATIALIZER_IMMERSIVE_LEVEL_NONE ->
                    context.getString(R.string.spatial_audio_status_platform_none)
                !sp.isEnabled -> context.getString(R.string.spatial_audio_status_platform_off)
                else -> context.getString(R.string.spatial_audio_status_platform_on)
            }
            "$head $platform"
        }.getOrElse { context.getString(R.string.spatial_audio_status_unreadable, it.message ?: "") }
    }

    if (summary == null) {
        // Below Android 13 the row is one sentence, and the explanation speaks of the two it has above.
        PreferenceEntry(
            title = { Text(stringResource(R.string.spatial_audio_status)) },
            description = stringResource(R.string.spatial_audio_needs_13),
            onClick = null,
        )
        return
    }
    ExplainedPreference(
        title = stringResource(R.string.spatial_audio_status),
        explanation = stringResource(R.string.spatial_audio_status_explain),
        description = summary,
    )
}
