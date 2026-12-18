package com.zionhuang.innertube.models.response

import com.zionhuang.innertube.models.AccountChannel
import kotlinx.serialization.Serializable

/**
 * YouTube's answer to account/accounts_list: the channels of the sign-in, as its own channel switcher lists them.
 *
 * Read as InnerTubeX reads it (innertubex/, AccountsListResponse, v0.10.0), in the two shapes YouTube gives: the
 * switcher's menu (getMultiPageMenuAction, a section per Google account and an accountItem per channel) and its page
 * (updateChannelSwitcherPageAction, an accountItemRenderer per channel). Two things more than InnerTubeX: a text is read
 * whether YouTube writes it as simpleText or as runs (InnerTubeX reads runs only, and SimpMusic's reading of the same
 * switcher simpleText only), and only the channels of the first Google account of the sign-in are kept, the one every
 * request of the app goes out as.
 */
@Serializable
data class AccountsListResponse(
    val actions: List<Action> = emptyList(),
) {
    /** The channels a request can be made as, each once, in YouTube's order. */
    fun channels(): List<AccountChannel> = actions
        .flatMap { it.items() }
        .filterNot { it.isDisabled == true }
        // A channel of another Google account of the same sign-in answers only to its X-Goog-AuthUser, which the
        // app's requests never send: they go out as the first account.
        .filter { it.authUser().let { user -> user == null || user == 0 } }
        .mapNotNull { it.toChannel() }
        .distinctBy { it.id }

    @Serializable
    data class Action(
        val getMultiPageMenuAction: MenuAction? = null,
        val updateChannelSwitcherPageAction: PageAction? = null,
    ) {
        fun items(): List<Item> {
            val menu = getMultiPageMenuAction?.menu?.multiPageMenuRenderer?.sections.orEmpty()
                .flatMap { it.accountSectionListRenderer?.contents.orEmpty() }
                .flatMap { it.accountItemSectionRenderer?.contents.orEmpty() }
                .mapNotNull { it.accountItem }
            val page = updateChannelSwitcherPageAction?.page?.channelSwitcherPageRenderer?.contents.orEmpty()
                .mapNotNull { it.accountItemRenderer }
            return menu + page
        }
    }

    @Serializable
    data class MenuAction(val menu: Menu? = null)

    @Serializable
    data class Menu(val multiPageMenuRenderer: MenuRenderer? = null)

    @Serializable
    data class MenuRenderer(val sections: List<Section> = emptyList())

    /** One Google account of the sign-in. */
    @Serializable
    data class Section(val accountSectionListRenderer: SectionList? = null)

    @Serializable
    data class SectionList(val contents: List<ItemSection> = emptyList())

    @Serializable
    data class ItemSection(val accountItemSectionRenderer: ItemSectionRenderer? = null)

    @Serializable
    data class ItemSectionRenderer(val contents: List<MenuItem> = emptyList())

    @Serializable
    data class MenuItem(val accountItem: Item? = null)

    @Serializable
    data class PageAction(val page: Page? = null)

    @Serializable
    data class Page(val channelSwitcherPageRenderer: PageRenderer? = null)

    @Serializable
    data class PageRenderer(val contents: List<PageItem> = emptyList())

    @Serializable
    data class PageItem(val accountItemRenderer: Item? = null)

    /** One channel, written the same way in both shapes. */
    @Serializable
    data class Item(
        val accountName: Text? = null,
        val accountByline: Text? = null,
        val channelHandle: Text? = null,
        val accountPhoto: Photo? = null,
        val isSelected: Boolean? = null,
        val isDisabled: Boolean? = null,
        val serviceEndpoint: Endpoint? = null,
    ) {
        private val tokens: List<Token>
            get() = serviceEndpoint?.selectActiveIdentityEndpoint?.supportedTokens.orEmpty()

        /** The Google account of the sign-in it belongs to, by the authuser of its sign-in address; null when that does not say. */
        fun authUser(): Int? = tokens.firstNotNullOfOrNull { it.accountSigninToken?.signinUrl }
            ?.let { AUTH_USER.find(it)?.groupValues?.get(1)?.toIntOrNull() }

        /** The channel, or null for an entry with nothing to call it by. */
        fun toChannel(): AccountChannel? {
            val handle = channelHandle?.text
            val byline = accountByline?.text
            val name = accountName?.text ?: handle ?: byline ?: return null
            val pageId = tokens.firstNotNullOfOrNull { it.pageIdToken?.pageId }?.trim()?.takeIf { it.isNotEmpty() }
            // "<the channel's id>||<the Google account's id>", or "<the Google account's id>||" for its own channel.
            val dataSyncId = tokens.firstNotNullOfOrNull { it.datasyncIdToken?.datasyncIdToken }
                ?.substringBefore("||")?.trim()?.takeIf { it.isNotEmpty() }
            return AccountChannel(
                id = dataSyncId ?: pageId ?: "",
                name = name,
                handle = handle,
                byline = byline,
                thumbnailUrl = accountPhoto?.url(),
                isSelected = isSelected == true,
                pageId = pageId,
            )
        }
    }

    /** A text as YouTube writes it, in one piece or in runs. */
    @Serializable
    data class Text(
        val simpleText: String? = null,
        val runs: List<Run>? = null,
    ) {
        val text: String?
            get() = (simpleText ?: runs?.joinToString("") { it.text })?.trim()?.takeIf { it.isNotEmpty() }
    }

    @Serializable
    data class Run(val text: String = "")

    @Serializable
    data class Photo(val thumbnails: List<Thumbnail> = emptyList()) {
        /** The largest, where the sizes are given, and otherwise the last, as YouTube lists them small to large. */
        fun url(): String? = thumbnails
            .filter { it.url.isNotBlank() }
            .sortedBy { it.width ?: 0 }
            .lastOrNull()
            ?.url
            ?.let { if (it.startsWith("//")) "https:$it" else it }
    }

    @Serializable
    data class Thumbnail(
        val url: String = "",
        val width: Int? = null,
        val height: Int? = null,
    )

    @Serializable
    data class Endpoint(val selectActiveIdentityEndpoint: SelectIdentity? = null)

    @Serializable
    data class SelectIdentity(val supportedTokens: List<Token> = emptyList())

    @Serializable
    data class Token(
        val accountSigninToken: SigninToken? = null,
        val pageIdToken: PageIdToken? = null,
        val datasyncIdToken: DatasyncIdToken? = null,
    )

    @Serializable
    data class SigninToken(val signinUrl: String? = null)

    @Serializable
    data class PageIdToken(val pageId: String? = null)

    @Serializable
    data class DatasyncIdToken(val datasyncIdToken: String? = null)
}

/** The Google account a sign-in address is for: "...&authuser=1&pageid=...". */
private val AUTH_USER = Regex("""[?&]authuser=(\d+)""")
