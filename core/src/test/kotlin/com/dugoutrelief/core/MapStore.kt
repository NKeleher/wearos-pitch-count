package com.dugoutrelief.core

class MapStore : Store {
    private val map = mutableMapOf<String, String>()
    var writes = 0
        private set

    override fun get(key: String) = map[key]

    override fun set(
        key: String,
        value: String,
    ) {
        writes++
        map[key] = value
    }
}
