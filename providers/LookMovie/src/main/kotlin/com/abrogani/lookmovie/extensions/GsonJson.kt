package com.abrogani.lookmovie.extensions

import com.google.gson.Gson
import com.google.gson.reflect.TypeToken

/**
 * The SDK's `fromJson` is kotlinx-serialization based and these DTOs are Gson-annotated
 * (not `@Serializable`), so parse them with Gson directly.
 */
internal val gson = Gson()

internal inline fun <reified T> fromJson(json: String): T =
    gson.fromJson(json, object : TypeToken<T>() {}.type)
