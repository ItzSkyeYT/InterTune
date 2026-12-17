/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.ui.screens.settings.fragments

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.dd3boh.outertune.R
import com.dd3boh.outertune.constants.LyricsTranslateAddressKey
import com.dd3boh.outertune.constants.LyricsTranslateButtonKey
import com.dd3boh.outertune.constants.LyricsTranslateLanguageKey
import com.dd3boh.outertune.constants.LyricsTranslateModelKey
import com.dd3boh.outertune.constants.LyricsTranslateOnKey
import com.dd3boh.outertune.constants.LyricsTranslateProviderKey
import com.dd3boh.outertune.lyrics.translate.LyricsTranslate
import com.dd3boh.outertune.lyrics.translate.LyricsTranslation
import com.dd3boh.outertune.lyrics.translate.TranslateClient
import com.dd3boh.outertune.lyrics.translate.TranslateFailure
import com.dd3boh.outertune.lyrics.translate.TranslateProviders
import com.dd3boh.outertune.ui.component.ExplainedSwitchPreference
import com.dd3boh.outertune.ui.component.ListPreference
import com.dd3boh.outertune.ui.component.PreferenceEntry
import com.dd3boh.outertune.ui.component.SwitchPreference
import com.dd3boh.outertune.ui.component.rememberAppTranslateLanguage
import com.dd3boh.outertune.ui.dialog.DefaultDialog
import com.dd3boh.outertune.ui.screens.settings.settingRow
import com.dd3boh.outertune.utils.AppLanguage
import com.dd3boh.outertune.utils.rememberPreference
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Translate lyrics in Settings > Lyrics, under Show in Latin letters (Unreleased.LYRICS_TRANSLATE): the switch, off by
 * default, and while it is on, the provider and the language to translate to. Turned on with no key kept, it opens AI
 * provider, and Cancel there leaves it off. The lyrics get their Translate button only once it's switched on in their
 * three-dot menu (LyricsTranslateMenuRows, his ask of 17 Dec 2026), so turning this on lights nothing there. AI
 * provider stays while a key is kept, the switch off too, so Remove can always take the key off the phone. The rows say
 * whether a key is kept, never the key. The lyrics menu's Settings shows them too, through LyricFormatFrag.
 */
@Composable
fun ColumnScope.LyricsTranslateRows() {
    val context = LocalContext.current
    val key = remember { LyricsTranslate.key(context) }
    val keySet by key.set.collectAsState()
    val (on, onOnChange) = rememberPreference(LyricsTranslateOnKey, defaultValue = false)
    val model by rememberPreference(LyricsTranslateModelKey, defaultValue = "")
    var asking by rememberSaveable { mutableStateOf(false) }
    // AI provider opened by the switch: it turns the switch on once a key is saved, and Cancel leaves it off.
    var turningOn by rememberSaveable { mutableStateOf(false) }

    fun turnOn() {
        onOnChange(true)
    }

    ExplainedSwitchPreference(
        modifier = Modifier.settingRow(R.string.lyrics_translate),
        title = stringResource(R.string.lyrics_translate),
        explanation = stringResource(R.string.lyrics_translate_explain),
        icon = { Icon(Icons.Rounded.Translate, null) },
        checked = on,
        onCheckedChange = { wanted ->
            if (wanted && !(keySet && model.isNotBlank())) {
                turningOn = true
                asking = true
            } else if (wanted) {
                turnOn()
            } else {
                onOnChange(false)
            }
        },
    )
    if (on || keySet) {
        LyricsTranslateProviderRow(
            inSettings = true,
            onClick = {
                turningOn = false
                asking = true
            },
        )
    }
    if (on) {
        LyricsTranslateLanguageRow(inSettings = true)
    }

    if (asking) {
        LyricsTranslateProviderDialog(
            onDismiss = {
                asking = false
                turningOn = false
            },
            onSaved = { if (turningOn) turnOn() },
        )
    }
}

/**
 * Translate lyrics in the lyrics' three-dot menu, under its entries (LyricsMenu, only while the switch in Settings is
 * on), as on the mock he picked on 17 Dec 2026 ("Build it like that"): under a thin line, as the menu's own Hidden
 * heading has one, Translate button, which puts the Translate button on the lyrics (off by default: they have none
 * until it's switched on here), then Settings' own Translate to and AI provider rows, the language first: it's the one
 * changed between songs. [onProvider] opens AI provider, which the menu shows.
 */
@Composable
fun LyricsTranslateMenuRows(onProvider: () -> Unit) {
    val (button, onButtonChange) = rememberPreference(LyricsTranslateButtonKey, defaultValue = false)
    Column {
        HorizontalDivider(Modifier.padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 8.dp))
        SwitchPreference(
            title = { Text(stringResource(R.string.lyrics_translate_button)) },
            icon = { Icon(Icons.Rounded.Translate, null) },
            checked = button,
            onCheckedChange = onButtonChange,
        )
        LyricsTranslateLanguageRow(inSettings = false)
        LyricsTranslateProviderRow(inSettings = false, onClick = onProvider)
    }
}

/**
 * AI provider's row: the provider and the model, or Not set while no key or model is kept. [onClick] opens AI provider.
 * [inSettings]: Settings' own row, marked for its search and tours (settingRow); the lyrics menu's is not.
 */
@Composable
private fun LyricsTranslateProviderRow(inSettings: Boolean, onClick: () -> Unit) {
    val context = LocalContext.current
    val key = remember { LyricsTranslate.key(context) }
    val keySet by key.set.collectAsState()
    val provider by rememberPreference(LyricsTranslateProviderKey, defaultValue = "")
    val address by rememberPreference(LyricsTranslateAddressKey, defaultValue = "")
    val model by rememberPreference(LyricsTranslateModelKey, defaultValue = "")
    PreferenceEntry(
        modifier = if (inSettings) Modifier.settingRow(R.string.lyrics_translate_provider) else Modifier,
        title = { Text(stringResource(R.string.lyrics_translate_provider)) },
        description = if (keySet && model.isNotBlank()) TranslateProviders.line(provider, address, model)
        else stringResource(R.string.lyrics_translate_not_set),
        icon = { Icon(Icons.Rounded.Key, null) },
        onClick = onClick,
    )
}

/** Translate to's row: the language, the app's own by default, picked from App language's list. [inSettings] as above. */
@Composable
private fun LyricsTranslateLanguageRow(inSettings: Boolean) {
    val (language, onLanguageChange) = rememberPreference(LyricsTranslateLanguageKey, defaultValue = "")
    val appLanguage = rememberAppTranslateLanguage()
    ListPreference(
        modifier = if (inSettings) Modifier.settingRow(R.string.lyrics_translate_to) else Modifier,
        title = { Text(stringResource(R.string.lyrics_translate_to)) },
        icon = { Icon(Icons.Rounded.Language, null) },
        selectedValue = language,
        // The app's own language first, then App language's list, each in its own words.
        values = listOf("") + LyricsTranslation.choices(AppLanguage.TAGS),
        valueText = { tag ->
            if (tag.isEmpty()) stringResource(R.string.lyrics_translate_like_app, AppLanguage.nameOf(appLanguage))
            else AppLanguage.nameOf(tag)
        },
        onValueSelected = onLanguageChange,
    )
}

/**
 * AI provider: the provider, from the presets or an address of the listener's, and a key from their account, which
 * Connect checks by asking for the provider's models, as ListenBrainz's Connect checks its token: a key or an address
 * that does not work is said here and nothing is kept. Then the model, picked from the provider's list with a search,
 * or typed where the provider gives no list, and Save, which seals the key on the phone. Get a key opens the
 * provider's page for keys. With a key kept for the same provider, the key can be left empty to keep it; Remove takes
 * it off the phone and turns Translate lyrics off.
 *
 * The typed key lives only in this dialog's memory, never in saved state, and is never shown again once saved.
 */
@Composable
internal fun LyricsTranslateProviderDialog(onDismiss: () -> Unit, onSaved: () -> Unit = {}) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val uriHandler = LocalUriHandler.current
    val key = remember { LyricsTranslate.key(context) }
    val keySet by key.set.collectAsState()
    val (savedProvider, onProviderChange) = rememberPreference(LyricsTranslateProviderKey, defaultValue = "")
    val (savedAddress, onAddressChange) = rememberPreference(LyricsTranslateAddressKey, defaultValue = "")
    val (savedModel, onModelChange) = rememberPreference(LyricsTranslateModelKey, defaultValue = "")
    val (_, onOnChange) = rememberPreference(LyricsTranslateOnKey, defaultValue = false)

    var provider by rememberSaveable { mutableStateOf(savedProvider.ifBlank { TranslateProviders.PRESETS.first().id }) }
    var address by rememberSaveable { mutableStateOf(savedAddress) }
    var typedKey by remember { mutableStateOf("") }
    var checking by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    // What went wrong, as the text that says so; null while nothing has.
    var problem by remember { mutableStateOf<Int?>(null) }
    // After Connect: the provider's models (empty when it lists none), the address they came from, the key it took.
    var models by remember { mutableStateOf<List<String>?>(null) }
    var connectedTo by remember { mutableStateOf("") }
    var keyToSave by remember { mutableStateOf<String?>(null) }
    var search by remember { mutableStateOf("") }
    var model by remember { mutableStateOf(savedModel) }
    // The model picked when Connect answered, at the head of the list so it is seen picked among hundreds; a tap on
    // another does not move the list.
    var headed by remember { mutableStateOf("") }

    val preset = TranslateProviders.byId(provider)
    val keyless = preset?.keyless == true
    // The key kept is used when none is typed, for the provider and address it was saved with.
    val keptApplies = keySet && provider == savedProvider &&
        (provider != TranslateProviders.OTHER || TranslateProviders.addressOf(provider, address) == savedAddress)

    fun connect() {
        if (checking) return
        val target = if (preset != null) preset.address else when (val tidy = TranslateProviders.tidy(address)) {
            is TranslateProviders.Address.Ok -> tidy.url
            TranslateProviders.Address.NotHttps -> {
                problem = R.string.lyrics_translate_https
                return
            }
            TranslateProviders.Address.Invalid -> {
                problem = R.string.lyrics_translate_unreachable_address
                return
            }
        }
        val typed = if (keyless) TranslateProviders.NO_KEY else typedKey.trim().takeIf { it.isNotEmpty() }
        if (typed == null && !keptApplies) return
        checking = true
        problem = null
        scope.launch {
            val secret = typed ?: withContext(Dispatchers.IO) { key.open() }
            val answer = if (secret == null) {
                TranslateClient.Answer.Failed(TranslateFailure.KEY, null)
            } else {
                LyricsTranslate.client.models(target, secret, preset)
            }
            when (answer) {
                is TranslateClient.Answer.Ok -> {
                    val listed = answer.value
                    models = listed.orEmpty()
                    connectedTo = target
                    keyToSave = typed
                    // The model kept stays picked while the provider lists it; else a quick, cheap one it lists is
                    // picked, so Save is one tap (no question where there is a safe answer).
                    if (listed != null && model !in listed) model = TranslateProviders.suggestedModel(preset, listed).orEmpty()
                    headed = model
                }
                is TranslateClient.Answer.Failed -> problem = when {
                    answer.failure == TranslateFailure.KEY -> R.string.lyrics_translate_key_refused
                    // Only an address of the listener's is theirs to check.
                    preset == null -> R.string.lyrics_translate_unreachable_address
                    else -> R.string.lyrics_translate_unreachable
                }
            }
            checking = false
        }
    }

    fun save() {
        val picked = model.trim()
        if (picked.isEmpty() || saving) return
        saving = true
        problem = null
        scope.launch {
            val kept = keyToSave?.let { withContext(Dispatchers.IO) { key.put(it) } } ?: true
            if (!kept) {
                problem = R.string.lyrics_translate_cant_keep
                saving = false
                return@launch
            }
            onProviderChange(provider)
            onAddressChange(if (preset == null) connectedTo else "")
            onModelChange(picked)
            // Every Save lifts the stop of a key or a model turned down, the same key and model saved again too.
            LyricsTranslate.saved()
            onSaved()
            onDismiss()
        }
    }

    fun remove() {
        scope.launch {
            withContext(Dispatchers.IO) { key.clear() }
            onOnChange(false)
            onDismiss()
        }
    }

    val listed = models
    val said = problem
    DefaultDialog(
        onDismiss = onDismiss,
        horizontalAlignment = Alignment.Start,
        scrollable = true,
        answersTogether = true,
        title = {
            Text(
                stringResource(R.string.lyrics_translate_provider),
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 4.dp),
            )
        },
        buttonsStart = if (listed == null && preset != null && !keyless) {
            // A phone with no browser has nothing to open it with: runCatching, as the app's other links.
            { TextButton(onClick = { runCatching { uriHandler.openUri(preset.keyPage) } }) { Text(stringResource(R.string.lyrics_translate_get_key)) } }
        } else null,
        buttons = {
            if (listed == null && keySet) {
                TextButton(onClick = ::remove) {
                    Text(stringResource(R.string.lyrics_translate_remove), color = MaterialTheme.colorScheme.error)
                }
            }
            TextButton(onClick = onDismiss) { Text(stringResource(android.R.string.cancel)) }
            if (listed == null) {
                TextButton(
                    onClick = ::connect,
                    enabled = !checking && (keyless || typedKey.isNotBlank() || keptApplies) &&
                        (preset != null || address.isNotBlank()),
                ) {
                    if (checking) CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
                    else Text(stringResource(R.string.lyrics_translate_connect))
                }
            } else {
                TextButton(onClick = ::save, enabled = model.isNotBlank() && !saving) { Text(stringResource(R.string.save)) }
            }
        },
    ) {
        if (listed == null) {
            Text(
                text = stringResource(R.string.lyrics_translate_dialog_body),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(horizontal = 16.dp),
            )
            Spacer(Modifier.height(8.dp))
            val choices = TranslateProviders.PRESETS.map { it.id to it.name } +
                (TranslateProviders.OTHER to stringResource(R.string.lyrics_translate_other))
            for ((id, name) in choices) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .selectable(
                            selected = provider == id,
                            enabled = !checking,
                            role = Role.RadioButton,
                            onClick = {
                                provider = id
                                problem = null
                            },
                        )
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                ) {
                    RadioButton(selected = provider == id, onClick = null, enabled = !checking)
                    Text(name, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(start = 12.dp))
                }
            }
            Spacer(Modifier.height(8.dp))
            if (preset == null) {
                OutlinedTextField(
                    value = address,
                    onValueChange = {
                        address = it
                        problem = null
                    },
                    label = { Text(stringResource(R.string.lyrics_translate_address)) },
                    placeholder = { Text("https://") },
                    singleLine = true,
                    enabled = !checking,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, autoCorrectEnabled = false),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                )
                Spacer(Modifier.height(8.dp))
            }
            if (keyless) {
                // No field, so what went wrong is said in its place.
                Text(
                    text = stringResource(said ?: R.string.lyrics_translate_no_key),
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (said != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
            } else OutlinedTextField(
                value = typedKey,
                onValueChange = {
                    typedKey = it
                    problem = null
                },
                label = { Text(stringResource(R.string.lyrics_translate_key)) },
                // A key kept for this provider is never shown: its dots say one is there, and an empty field keeps it.
                placeholder = if (keptApplies) ({ Text("••••••••••••") }) else null,
                singleLine = true,
                enabled = !checking,
                // A password field: hidden, and no keyboard learns or suggests it.
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false),
                isError = said != null,
                supportingText = if (said != null) ({ Text(stringResource(said)) }) else null,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
            )
        } else if (listed.isEmpty()) {
            // The provider lists no models: its name is typed.
            OutlinedTextField(
                value = model,
                onValueChange = {
                    model = it
                    problem = null
                },
                label = { Text(stringResource(R.string.lyrics_translate_type_model)) },
                singleLine = true,
                isError = said != null,
                supportingText = if (said != null) ({ Text(stringResource(said)) }) else null,
                keyboardOptions = KeyboardOptions(autoCorrectEnabled = false),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
            )
        } else {
            OutlinedTextField(
                value = search,
                onValueChange = { search = it },
                label = { Text(stringResource(R.string.lyrics_translate_model)) },
                leadingIcon = { Icon(Icons.Rounded.Search, null) },
                singleLine = true,
                isError = said != null,
                supportingText = if (said != null) ({ Text(stringResource(said)) }) else null,
                keyboardOptions = KeyboardOptions(autoCorrectEnabled = false),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
            )
            val found = remember(listed, search, headed) {
                val words = search.trim()
                val matching = listed.filter { words.isEmpty() || it.contains(words, ignoreCase = true) }
                (if (headed in matching) listOf(headed) + matching.filter { it != headed } else matching).take(MODELS_SHOWN)
            }
            Column {
                for (id in found) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .selectable(selected = model == id, role = Role.RadioButton, onClick = { model = id })
                            .padding(horizontal = 16.dp, vertical = 6.dp),
                    ) {
                        RadioButton(selected = model == id, onClick = null)
                        Text(id, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(start = 12.dp))
                    }
                }
            }
        }
    }
}

/** The models listed at once: a search finds the rest, and OpenRouter alone has hundreds. */
private const val MODELS_SHOWN = 60
