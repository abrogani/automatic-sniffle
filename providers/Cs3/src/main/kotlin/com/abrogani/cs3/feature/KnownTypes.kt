package com.abrogani.cs3.feature

import com.abrogani.cs3.util.MediaRef
import com.flixclusive.model.media.common.MediaType
import java.util.concurrent.ConcurrentHashMap

internal class KnownTypes {
    private val types = ConcurrentHashMap<MediaRef, MediaType>()

    operator fun get(ref: MediaRef): MediaType? = types[ref]

    operator fun set(ref: MediaRef, type: MediaType) {
        types[ref] = type
    }
}
