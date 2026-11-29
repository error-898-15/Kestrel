// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.core.network

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.File
import java.net.URLEncoder

data class OnlineAvatarResult(
    val id: String,
    val name: String,
    val imageUrl: String
)

object AvatarSearchClient {

    suspend fun searchAvatars(
        okHttpClient: OkHttpClient,
        rawQuery: String
    ): List<OnlineAvatarResult> = withContext(Dispatchers.IO) {
        val query = rawQuery.trim()
        if (query.isEmpty()) return@withContext emptyList()

        if (query.startsWith("http://", ignoreCase = true) ||
            query.startsWith("https://", ignoreCase = true)
        ) {
            return@withContext listOf(
                OnlineAvatarResult(
                    id = "direct_${query.hashCode()}",
                    name = "Custom Image URL",
                    imageUrl = query
                )
            )
        }

        val jikanResults = runCatching { searchJikan(okHttpClient, query) }.getOrDefault(emptyList())
        if (jikanResults.isNotEmpty()) return@withContext jikanResults

        runCatching { searchAniList(okHttpClient, query) }.getOrDefault(emptyList())
    }

    private fun searchJikan(okHttpClient: OkHttpClient, query: String): List<OnlineAvatarResult> {
        val encoded = URLEncoder.encode(query, "UTF-8")
        val req = Request.Builder()
            .url("https://api.jikan.moe/v4/characters?q=$encoded&limit=10")
            .header("Accept", "application/json")
            .header("User-Agent", "Kestrel/1.0")
            .get()
            .build()

        okHttpClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return emptyList()
            val body = resp.body?.string().orEmpty()
            if (body.isBlank()) return emptyList()

            val data = JSONObject(body).optJSONArray("data") ?: return emptyList()
            val out = ArrayList<OnlineAvatarResult>(data.length())
            for (i in 0 until data.length()) {
                val obj = data.optJSONObject(i) ?: continue
                val images = obj.optJSONObject("images")
                val jpg = images?.optJSONObject("jpg")?.optString("image_url").orEmpty()
                val webp = images?.optJSONObject("webp")?.optString("image_url").orEmpty()
                val imgUrl = jpg.ifBlank { webp }
                if (imgUrl.isNotBlank()) {
                    out.add(
                        OnlineAvatarResult(
                            id = "jikan_${obj.optInt("mal_id", i)}",
                            name = obj.optString("name", query),
                            imageUrl = imgUrl
                        )
                    )
                }
            }
            return out
        }
    }

    private fun searchAniList(okHttpClient: OkHttpClient, query: String): List<OnlineAvatarResult> {
        val gql = JSONObject().apply {
            put(
                "query",
                "query (\$search: String) { Page(perPage: 10) { characters(search: \$search) { id name { full } image { large medium } } } }"
            )
            put("variables", JSONObject().apply { put("search", query) })
        }

        val req = Request.Builder()
            .url("https://graphql.anilist.co")
            .header("Content-Type", "application/json")
            .header("Accept", "application/json")
            .post(gql.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
            .build()

        okHttpClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return emptyList()
            val body = resp.body?.string().orEmpty()
            if (body.isBlank()) return emptyList()

            val chars = JSONObject(body)
                .optJSONObject("data")
                ?.optJSONObject("Page")
                ?.optJSONArray("characters")
                ?: return emptyList()

            val out = ArrayList<OnlineAvatarResult>(chars.length())
            for (i in 0 until chars.length()) {
                val obj = chars.optJSONObject(i) ?: continue
                val imgObj = obj.optJSONObject("image")
                val imgUrl = imgObj?.optString("large").orEmpty()
                    .ifBlank { imgObj?.optString("medium").orEmpty() }
                val name = obj.optJSONObject("name")?.optString("full").orEmpty().ifBlank { query }
                if (imgUrl.isNotBlank()) {
                    out.add(
                        OnlineAvatarResult(
                            id = "anilist_${obj.optInt("id", i)}",
                            name = name,
                            imageUrl = imgUrl
                        )
                    )
                }
            }
            return out
        }
    }

    suspend fun downloadAvatarToInternalStorage(
        context: Context,
        okHttpClient: OkHttpClient,
        imageUrl: String
    ): String? = withContext(Dispatchers.IO) {
        if (imageUrl.startsWith("file://", ignoreCase = true)) return@withContext imageUrl
        runCatching {
            val req = Request.Builder()
                .url(imageUrl)
                .header("User-Agent", "Kestrel/1.0")
                .get()
                .build()
            okHttpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@withContext null
                val bytes = resp.body?.bytes() ?: return@withContext null
                if (bytes.isEmpty()) return@withContext null
                val dir = File(context.filesDir, "profile_avatars").apply { mkdirs() }
                val ext = when {
                    imageUrl.contains(".png", ignoreCase = true) -> "png"
                    imageUrl.contains(".webp", ignoreCase = true) -> "webp"
                    else -> "jpg"
                }
                val dest = File(dir, "avatar_${System.currentTimeMillis()}.$ext")
                dest.writeBytes(bytes)
                if (dest.length() <= 0L) null else "file://${dest.absolutePath}"
            }
        }.getOrNull()
    }

    suspend fun savePickedImageToInternalStorage(
        context: Context,
        uri: Uri
    ): String? = withContext(Dispatchers.IO) {
        runCatching {
            val dir = File(context.filesDir, "profile_avatars").apply { mkdirs() }
            val dest = File(dir, "avatar_${System.currentTimeMillis()}.jpg")
            context.contentResolver.openInputStream(uri)?.use { input ->
                dest.outputStream().use { output ->
                    input.copyTo(output)
                }
            } ?: return@withContext null
            if (dest.length() <= 0L) null else "file://${dest.absolutePath}"
        }.getOrNull()
    }
}
