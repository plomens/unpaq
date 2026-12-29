// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright 2026, Unbolt Inc.

package com.unbolt.unpaq.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

/**
 * The community feed — posts about packs, kept on the device.
 *
 * This is deliberately a local store for v0.1.0: there is no write endpoint on the site yet, so
 * a post is a draft the user owns and can export with the pack. Nothing here pretends to be
 * published "to the world"; the UI says so on the composer. When the site grows a write endpoint
 * this class gains a sync queue, not a rewrite.
 */
class CommunityStore(private val context: Context) {

    data class Post(
        val id: String,
        val packId: String,
        val packName: String,
        val author: String,
        val note: String,
        val createdAt: Long,
        val likes: Int,
        val liked: Boolean,
    )

    private val file: File get() = File(context.filesDir, "community.json")

    fun posts(): List<Post> = runCatching {
        if (!file.isFile) return emptyList()
        val array = JSONArray(file.readText())
        val out = mutableListOf<Post>()
        for (i in 0 until array.length()) {
            val o = array.optJSONObject(i) ?: continue
            out += Post(
                id = o.optString("id"),
                packId = o.optString("packId"),
                packName = o.optString("packName"),
                author = o.optString("author"),
                note = o.optString("note"),
                createdAt = o.optLong("createdAt"),
                likes = o.optInt("likes"),
                liked = o.optBoolean("liked"),
            )
        }
        out.sortedByDescending { it.createdAt }
    }.getOrDefault(emptyList())

    fun add(packId: String, packName: String, author: String, note: String): Post? = runCatching {
        val post = Post(
            id = UUID.randomUUID().toString(),
            packId = packId,
            packName = packName,
            author = author.ifBlank { "you" },
            note = note.trim(),
            createdAt = System.currentTimeMillis(),
            likes = 0,
            liked = false,
        )
        write(posts() + post)
        post
    }.getOrNull()

    fun toggleLike(id: String): List<Post> = runCatching {
        write(posts().map { post ->
            if (post.id != id) post
            else post.copy(liked = !post.liked, likes = (post.likes + if (post.liked) -1 else 1).coerceAtLeast(0))
        })
        posts()
    }.getOrDefault(posts())

    fun remove(id: String): List<Post> = runCatching {
        write(posts().filterNot { it.id == id })
        posts()
    }.getOrDefault(posts())

    private fun write(posts: List<Post>) {
        val array = JSONArray()
        posts.forEach { post ->
            array.put(JSONObject().apply {
                put("id", post.id)
                put("packId", post.packId)
                put("packName", post.packName)
                put("author", post.author)
                put("note", post.note)
                put("createdAt", post.createdAt)
                put("likes", post.likes)
                put("liked", post.liked)
            })
        }
        file.writeText(array.toString())
    }
}
