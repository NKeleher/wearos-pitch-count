package com.dugoutrelief.core

/** Where the game and the link are kept. A write must be done when it returns. */
interface Store {
    operator fun get(key: String): String?

    operator fun set(
        key: String,
        value: String,
    )
}
