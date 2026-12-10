package com.zionhuang.innertube.models

import kotlinx.serialization.Serializable

@Serializable
data class MusicResponsiveHeaderRenderer(
    val thumbnail: ThumbnailRenderer?,
    val buttons: List<Button>,
    val title: Runs,
    val subtitle: Runs,
    val secondSubtitle: Runs?,
    val straplineTextOne: Runs?,
    /**
     * What a podcast's page says about it, under its title and maker. Every part optional, so a
     * header shaped otherwise (an album's or a playlist's) can never fail to read because of it.
     */
    val description: Description? = null,
) {
    @Serializable
    data class Description(
        val musicDescriptionShelfRenderer: Shelf? = null,
    ) {
        @Serializable
        data class Shelf(
            val description: Runs? = null,
        )
    }

    @Serializable
    data class Button(
        val musicPlayButtonRenderer: MusicPlayButtonRenderer?,
        val menuRenderer: Menu.MenuRenderer?,
        /** Save, and in YouTube's newer playlist header Shuffle too, as a switch (PlaylistPage.headerEndpoints). */
        val toggleButtonRenderer: ToggleButtonRenderer? = null,
    ) {
        @Serializable
        data class MusicPlayButtonRenderer(
            val playNavigationEndpoint: NavigationEndpoint?,
            /**
             * The newer header's Play holds no endpoint, only this: the key of a command entity in the answer's
             * frameworkUpdates, which holds the endpoint (PlaylistPage.headerEndpoints).
             */
            val onTapCommandEntityKey: String? = null,
        )

        /**
         * A switch, as far as a playlist's Shuffle is read from it: its icon, and the command entities it runs
         * when switched on. Every field may be missing, so that a switch of another kind (Save) never fails the page.
         */
        @Serializable
        data class ToggleButtonRenderer(
            val defaultIcon: SwitchIcon? = null,
            val defaultServiceEndpoint: SwitchEndpoint? = null,
        ) {
            @Serializable
            data class SwitchIcon(
                val iconType: String? = null,
            )

            @Serializable
            data class SwitchEndpoint(
                val commandExecutorCommand: CommandExecutorCommand? = null,
            )

            @Serializable
            data class CommandExecutorCommand(
                val commands: List<Command>? = null,
            )

            @Serializable
            data class Command(
                val executeEntityCommand: ExecuteEntityCommand? = null,
            )

            @Serializable
            data class ExecuteEntityCommand(
                val commandEntityKey: String? = null,
            )
        }
    }
}
