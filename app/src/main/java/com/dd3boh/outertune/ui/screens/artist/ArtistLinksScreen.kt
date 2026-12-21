/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.ui.screens.artist

import android.net.Uri
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.ConfirmationNumber
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Storefront
import androidx.compose.material.icons.rounded.VolunteerActivism
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.max
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.navigation.NavController
import com.dd3boh.outertune.LocalNetworkConnected
import com.dd3boh.outertune.LocalPlayerAwareWindowInsets
import com.dd3boh.outertune.R
import com.dd3boh.outertune.artistlinks.ArtistLink
import com.dd3boh.outertune.artistlinks.ArtistLinks
import com.dd3boh.outertune.artistlinks.LinkPart
import com.dd3boh.outertune.artistlinks.LinkPlace
import com.dd3boh.outertune.artistlinks.MusicBrainz
import com.dd3boh.outertune.ui.component.FloatingTopBar
import com.dd3boh.outertune.ui.component.LoadFailed
import com.dd3boh.outertune.ui.component.NavigationTitle
import com.dd3boh.outertune.ui.component.TopBarTitleOnScroll
import com.dd3boh.outertune.ui.component.rememberHeaderGone
import com.dd3boh.outertune.ui.menu.ArtistPicture
import com.dd3boh.outertune.ui.utils.HeaderBesideList
import com.dd3boh.outertune.ui.utils.LocalHeaderRoom
import com.dd3boh.outertune.ui.utils.paneInsets
import com.dd3boh.outertune.ui.utils.rememberHeaderBeside
import com.dd3boh.outertune.viewmodels.ArtistLinksState
import com.dd3boh.outertune.viewmodels.ArtistLinksViewModel
import okhttp3.HttpUrl

/** The Socials and support screen (Unreleased.ARTIST_LINKS). Its name and picture come along, since many artists are in no table. */
const val ARTIST_LINKS_ROUTE = "artist/{artistId}/links?name={name}&picture={picture}&channel={channel}"

/**
 * The route to the Socials and support screen of the artist [artistId], called [name], with their [picture] and the
 * [channel] of their page's Subscribe button, which finds more of them on MusicBrainz (ArtistChannels).
 */
fun artistLinksRoute(artistId: String, name: String, picture: String?, channel: String?): String =
    "artist/${Uri.encode(artistId)}/links?name=${Uri.encode(name)}" +
        picture?.let { "&picture=${Uri.encode(it)}" }.orEmpty() + channel?.let { "&channel=${Uri.encode(it)}" }.orEmpty()

/** A search on Bandcamp for the artists called [name]: what the screen offers when no page of theirs is known. */
internal fun bandcampSearch(name: String): String = HttpUrl.Builder().scheme("https").host("bandcamp.com").addPathSegment("search")
    .addQueryParameter("q", name).addQueryParameter("item_type", "b").build().toString()

/**
 * On an artist's page, under what it says of them: the way to their own pages, to follow them or pay them directly
 * (Unreleased.ARTIST_LINKS). Between hairlines, as Mix's row is on a playlist's page. For an artist nobody can be asked
 * about ([canBeAsked] false: a file's, with no channel) the screen has a search on Bandcamp and nothing to follow, and
 * the row says so.
 */
@Composable
fun ArtistLinksRow(canBeAsked: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp)
    ) {
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 64.dp)
                .clickable(role = Role.Button, onClick = onClick)
                .padding(vertical = 8.dp),
        ) {
            Icon(Icons.Rounded.VolunteerActivism, contentDescription = null, modifier = Modifier.padding(horizontal = 4.dp))
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.artist_links), style = MaterialTheme.typography.titleMedium)
                Text(
                    text = stringResource(if (canBeAsked) R.string.artist_links_line else R.string.artist_links_search_bandcamp),
                    style = MaterialTheme.typography.bodyMedium.copy(lineBreak = LineBreak.Heading),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.width(12.dp))
            // The arrow of the titles under it, on the same line down the page.
            Icon(Icons.AutoMirrored.Rounded.ArrowForward, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    }
}

/**
 * An artist's own pages (Unreleased.ARTIST_LINKS): where to pay them directly, their networks and their concerts, each
 * opened outside the app. What a listener wants to give an artist goes on the artist's own pages, never through InterTune
 * or a label (after his post in #announcements, 21 Dec 2026).
 *
 * The links are MusicBrainz's, asked for as the screen opens (ArtistLinksViewModel). Whatever it answers, and before it
 * does, there is a way to pay: a search on Bandcamp, in place of the page of theirs nobody has told it of.
 */
@Composable
fun ArtistLinksScreen(
    navController: NavController,
    viewModel: ArtistLinksViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsState()
    val uriHandler = LocalUriHandler.current
    // Wrapped, since a phone with nothing that opens the address would otherwise throw on the tap.
    val open: (String) -> Unit = { address -> runCatching { uriHandler.openUri(address) } }

    val online = LocalNetworkConnected.current
    LaunchedEffect(online) {
        if (online) viewModel.backOnline()
    }

    val lazyListState = rememberLazyListState()
    val headGone by rememberHeaderGone(lazyListState)
    // On its side the artist stands beside the links, as on their own page (Landscape.kt).
    val twoPanes = rememberHeaderBeside()
    val parts: LazyListScope.() -> Unit = {
        artistLinksParts(
            name = viewModel.name,
            state = state,
            onOpen = open,
            onRetry = viewModel::ask,
            onAdd = { address ->
                viewModel.adding()
                open(address)
            },
        )
    }

    Box(Modifier.fillMaxSize()) {
        if (twoPanes) {
            HeaderBesideList(header = { ArtistLinksHead(viewModel.name, viewModel.picture) }, stacked = true) { half ->
                LazyColumn(
                    state = lazyListState,
                    contentPadding = paneInsets().asPaddingValues(),
                    modifier = half,
                    content = parts,
                )
            }
        } else {
            LazyColumn(
                state = lazyListState,
                contentPadding = artistListInsets(LocalPlayerAwareWindowInsets.current).asPaddingValues(),
            ) {
                item(key = "head") {
                    // Beside the back button and not under it: the picture is in the middle and the button at the edge.
                    ArtistLinksHead(
                        viewModel.name,
                        viewModel.picture,
                        Modifier.padding(top = WindowInsets.systemBars.asPaddingValues().calculateTopPadding() + 4.dp),
                    )
                }
                parts()
            }
        }

        FloatingTopBar(
            titleContent = { TopBarTitleOnScroll(viewModel.name, headGone && !twoPanes) },
            navController = navController,
        )
    }
}

/** Who the links are of: their picture in a round and their name. Larger in a tablet's half, which is theirs alone. */
@Composable
private fun ArtistLinksHead(name: String, picture: String?, modifier: Modifier = Modifier) {
    val side = if (LocalHeaderRoom.current != null) 224.dp else 112.dp
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .fillMaxWidth()
            .padding(12.dp),
    ) {
        // The very picture of their page, already on the phone: here at once, offline too.
        ArtistPicture(
            thumbnail = picture?.let(::artistPagePicture),
            modifier = Modifier.size(side),
            pixels = null,
            person = side / 2,
        )
        Spacer(Modifier.height(12.dp))
        Text(
            text = name,
            style = MaterialTheme.typography.headlineMedium.copy(lineBreak = LineBreak.Heading),
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * Each piece under the artist fades where it stands, what goes gone before what comes shows, and nothing slides: a note
 * that slid down to make room for the shop went over the shop's own words on its way.
 */
@Composable
private fun LazyItemScope.fading(): Modifier =
    Modifier.animateItem(fadeInSpec = tween(FADE_IN_MS, delayMillis = FADE_OUT_MS), placementSpec = null, fadeOutSpec = tween(FADE_OUT_MS))

private const val FADE_OUT_MS = 90
private const val FADE_IN_MS = 220

/** What is under the artist, by what is known so far ([fading]). */
private fun LazyListScope.artistLinksParts(
    name: String,
    state: ArtistLinksState,
    onOpen: (String) -> Unit,
    onRetry: () -> Unit,
    onAdd: (String) -> Unit,
) {
    // An instant, while the phone's own answer is read: a search for a page it has would only flash by.
    if (state == ArtistLinksState.Opening) return
    val links = (state as? ArtistLinksState.Known)?.links ?: ArtistLinks.NONE

    item(key = "support") { NavigationTitle(stringResource(R.string.artist_links_support), fading()) }
    val support = links.of(LinkPart.SUPPORT)
    if (!links.payable) {
        item(key = "search") {
            LinkRow(
                icon = rememberVectorPainter(Icons.Rounded.Search),
                title = stringResource(R.string.artist_links_search_bandcamp),
                line = stringResource(R.string.artist_links_no_page),
                onClick = { onOpen(bandcampSearch(name)) },
                modifier = fading(),
            )
        }
    }
    linkRows(support, onOpen, underAnother = !links.payable) { it.shown }
    // Another piece in another place, so that it fades there too and doesn't jump.
    item(key = "paid ${support.size}") {
        Note(
            text = stringResource(if (links.payable) R.string.artist_links_paid else R.string.artist_links_paid_bandcamp),
            modifier = fading(),
        )
    }

    val socials = links.of(LinkPart.SOCIALS)
    if (socials.isNotEmpty()) {
        item(key = "socials") { NavigationTitle(stringResource(R.string.artist_links_socials), fading()) }
        item(key = "networks") { Networks(socials, onOpen, fading()) }
    }

    val concerts = links.of(LinkPart.CONCERTS)
    if (concerts.isNotEmpty()) {
        item(key = "concerts") { NavigationTitle(stringResource(R.string.artist_links_concerts), fading()) }
        linkRows(concerts, onOpen) { stringResource(R.string.artist_links_dates) }
    }

    when (state) {
        ArtistLinksState.Asking -> item(key = "asking") { Asking(fading()) }
        is ArtistLinksState.Failed -> item(key = "failed") {
            LoadFailed(
                onRetry = onRetry,
                modifier = fading(),
                text = stringResource(
                    when (state.why) {
                        ArtistLinksState.Why.OFFLINE -> R.string.error_no_internet
                        ArtistLinksState.Why.BUSY -> R.string.artist_links_busy
                        ArtistLinksState.Why.SILENT -> R.string.artist_links_no_answer
                    }
                ),
            )
        }
        is ArtistLinksState.Known -> item(key = "source") {
            // Where a link is added: their page there, or a search for one MusicBrainz doesn't have by their channel.
            val page = links.artist?.let(MusicBrainz::page) ?: MusicBrainz.search(name)
            Source(none = links.links.isEmpty(), onClick = { onAdd(page) }, modifier = fading())
        }
        // Not asked, so there is nothing to say of what MusicBrainz has.
        ArtistLinksState.NoChannel, ArtistLinksState.Opening -> Unit
    }
}

private fun LazyListScope.linkRows(
    links: List<ArtistLink>,
    onOpen: (String) -> Unit,
    underAnother: Boolean = false,
    line: @Composable (ArtistLink) -> String,
) {
    itemsIndexed(links, key = { _, link -> link.place.name }) { index, link ->
        LinkRow(
            icon = link.place.icon(),
            title = link.place.title(),
            line = line(link),
            divided = underAnother || index > 0,
            onClick = { onOpen(link.address) },
            modifier = fading(),
        )
    }
}

/**
 * A place that is opened outside the app: its picture, its name and a [line] under it. [divided] from the row above by a
 * hairline from where the words start, its own and not that row's, so that the two come and go together.
 */
@Composable
private fun LinkRow(
    icon: Painter,
    title: String,
    line: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    divided: Boolean = false,
) {
    Column(modifier.fillMaxWidth()) {
        if (divided) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant, modifier = Modifier.padding(start = 60.dp, end = 12.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 60.dp)
                .clickable(role = Role.Button, onClick = onClick)
                .padding(horizontal = 12.dp, vertical = 8.dp),
        ) {
            Icon(icon, contentDescription = null, modifier = Modifier.padding(horizontal = 4.dp).size(24.dp))
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(
                    text = line,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(12.dp))
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 2.dp).size(20.dp),
            )
        }
    }
}

/** The small print under a part. */
@Composable
private fun Note(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall.copy(lineBreak = LineBreak.Heading),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp)
            .padding(top = 8.dp, bottom = 12.dp),
    )
}

/** Their networks, a round button each with its name under it, five to a line. */
@Composable
private fun Networks(links: List<ArtistLink>, onOpen: (String) -> Unit, modifier: Modifier = Modifier) {
    // Without the usual space between small letters, "SoundCloud" fits a fifth of a phone 360dp wide.
    val style = MaterialTheme.typography.bodySmall.copy(letterSpacing = 0.sp, textAlign = TextAlign.Center)
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val longest = remember(links, style, density) {
        with(density) { links.maxOf { measurer.measure(it.place.label.orEmpty(), style, maxLines = 1).size.width }.toDp() }
    }
    BoxWithConstraints(
        modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp)
            .padding(bottom = 12.dp)
    ) {
        val across = networksAcross(maxWidth, longest)
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            links.chunked(across).forEach { line ->
                Row(Modifier.fillMaxWidth()) {
                    line.forEach { link ->
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier
                                .weight(1f)
                                .clip(MaterialTheme.shapes.large)
                                .clickable(role = Role.Button) { onOpen(link.address) }
                                .padding(vertical = 4.dp),
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(NetworkSize)
                                    .background(MaterialTheme.colorScheme.surfaceContainerHigh, CircleShape),
                            ) {
                                Icon(link.place.icon(), contentDescription = null, modifier = Modifier.size(24.dp))
                            }
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = link.place.title(),
                                style = style,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                            )
                        }
                    }
                    // The last line keeps its places under the one above.
                    repeat(across - line.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

private val NetworkSize = 52.dp

/**
 * How many networks go side by side in [width]: five, or fewer where the [longest] of their names, in large text, needs
 * more than a fifth. It may take all of its fifth: every other name is far shorter, so two never touch.
 */
internal fun networksAcross(width: Dp, longest: Dp): Int = (width / max(longest, NetworkSize)).toInt().coerceIn(1, 5)

/** MusicBrainz is being asked, a second or two as a rule. */
@Composable
private fun Asking(modifier: Modifier = Modifier) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 24.dp),
    ) {
        CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(12.dp))
        Text(
            text = stringResource(R.string.artist_links_asking),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** Where the links come from, and where anyone can add one: a tap on the line opens it. */
@Composable
private fun Source(none: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val said = stringResource(if (none) R.string.artist_links_none else R.string.artist_links_from)
    val asked = stringResource(if (none) R.string.artist_links_add_some else R.string.artist_links_add)
    // The app's own look of a link, its line too: in the colours of a grey cover primary is the grey of the words beside it.
    val link = SpanStyle(color = MaterialTheme.colorScheme.primary, textDecoration = TextDecoration.Underline)
    Box(
        contentAlignment = Alignment.CenterStart,
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
    ) {
        Text(
            text = buildAnnotatedString {
                append(said)
                append(" ")
                withStyle(link) { append(asked) }
            },
            style = MaterialTheme.typography.bodySmall.copy(lineBreak = LineBreak.Heading),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** A place's own name, or the app's word for the artist's shop and website. */
@Composable
private fun LinkPlace.title(): String = when (this) {
    LinkPlace.SHOP -> stringResource(R.string.artist_links_shop)
    LinkPlace.WEBSITE -> stringResource(R.string.artist_links_website)
    else -> label.orEmpty()
}

/** A place's own mark, or a picture of what is there. */
@Composable
private fun LinkPlace.icon(): Painter = when (this) {
    LinkPlace.BANDCAMP -> painterResource(R.drawable.brand_bandcamp)
    LinkPlace.KO_FI -> painterResource(R.drawable.brand_kofi)
    LinkPlace.PATREON -> painterResource(R.drawable.brand_patreon)
    LinkPlace.BUY_ME_A_COFFEE -> painterResource(R.drawable.brand_buymeacoffee)
    LinkPlace.PAYPAL -> painterResource(R.drawable.brand_paypal)
    LinkPlace.LIBERAPAY -> painterResource(R.drawable.brand_liberapay)
    LinkPlace.TIPEEE -> rememberVectorPainter(Icons.Rounded.VolunteerActivism)
    LinkPlace.SHOP -> rememberVectorPainter(Icons.Rounded.Storefront)
    LinkPlace.WEBSITE -> rememberVectorPainter(Icons.Rounded.Language)
    LinkPlace.INSTAGRAM -> painterResource(R.drawable.brand_instagram)
    LinkPlace.YOUTUBE -> painterResource(R.drawable.brand_youtube)
    LinkPlace.X -> painterResource(R.drawable.brand_x)
    LinkPlace.FACEBOOK -> painterResource(R.drawable.brand_facebook)
    LinkPlace.TIKTOK -> painterResource(R.drawable.brand_tiktok)
    LinkPlace.SOUNDCLOUD -> painterResource(R.drawable.brand_soundcloud)
    LinkPlace.THREADS -> painterResource(R.drawable.brand_threads)
    LinkPlace.BLUESKY -> painterResource(R.drawable.brand_bluesky)
    LinkPlace.TWITCH -> painterResource(R.drawable.brand_twitch)
    LinkPlace.MASTODON -> painterResource(R.drawable.brand_mastodon)
    LinkPlace.BANDSINTOWN, LinkPlace.SONGKICK -> rememberVectorPainter(Icons.Rounded.ConfirmationNumber)
}
