package com.zionhuang.innertube.models

/**
 * One YouTube channel the signed-in Google account can act as: its own, or a Brand Account's (a channel with a name of
 * its own that the Google account manages). A Google account can have several, and its library, likes and history are
 * each channel's own.
 *
 * [id] is what a request names the channel by, as context.user.onBehalfOfUser (InnerTube.accountId): the first part of
 * its DATASYNC_ID, "<id>||<the Google account's id>", which for a Brand Account is its page id. Empty for the account's
 * own channel when YouTube gave it no id: a request then names nobody, and YouTube answers as the account itself.
 */
data class AccountChannel(
    val id: String,
    val name: String,
    /** "@name", when the channel has one. */
    val handle: String?,
    /** The line under the name in YouTube's own list: the handle, an address or a count of subscribers. */
    val byline: String?,
    val thumbnailUrl: String?,
    /** The one YouTube itself has in use for this sign-in. */
    val isSelected: Boolean,
    /** A Brand Account's page id; null for the Google account's own channel. */
    val pageId: String?,
)
