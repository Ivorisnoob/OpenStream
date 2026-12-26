package com.ivor.openstream.presentation.player.session

/** How the stream now playing is doing for a connection, for the player to say so. */
enum class StreamConnection {
    FINE,

    /** The connection dropped and the same stream is being opened again where it stopped. */
    RECONNECTING,

    /** The phone has no network. The stream carries on by itself once there is one. */
    OFFLINE
}
