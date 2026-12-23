package com.noteflow.app.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.IOException
import java.net.URLEncoder
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

class ApiException(val statusCode: Int, message: String) : IOException(message)

class PocketBaseClient(
    private val getBaseUrl: () -> String,
    private val getToken: () -> String?
) {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val jsonMedia = "application/json; charset=utf-8".toMediaType()
    private val http = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .writeTimeout(25, TimeUnit.SECONDS)
        .build()

    private fun base(): String = getBaseUrl().trimEnd('/')

    fun resolveFileUrl(url: String?): String {
        if (url.isNullOrBlank()) return ""
        if (url.startsWith("http://", ignoreCase = true) || url.startsWith("https://", ignoreCase = true)) return url
        val path = if (url.startsWith("/")) url else "/$url"
        return "${base()}$path"
    }

    private fun Request.Builder.withAuth(): Request.Builder {
        val tok = getToken()
        if (!tok.isNullOrBlank()) header("Authorization", "Bearer $tok")
        return this
    }

    private suspend fun execute(request: Request): String = withContext(Dispatchers.IO) {
        awaitCall(http.newCall(request)).use { res ->
            val body = res.body?.string().orEmpty()
            if (!res.isSuccessful) {
                val msg = runCatching { json.decodeFromString<PbErrorResponse>(body).message }
                    .getOrNull()
                    ?.takeIf { it.isNotBlank() }
                    ?: "Request failed (HTTP ${res.code})"
                throw ApiException(res.code, msg)
            }
            body
        }
    }

    /** Cancelling the coroutine cancels the HTTP call, and the caller sees a CancellationException. */
    private suspend fun awaitCall(call: Call): Response = suspendCancellableCoroutine { cont ->
        cont.invokeOnCancellation { runCatching { call.cancel() } }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                if (cont.isActive) cont.resumeWithException(e)
            }

            override fun onResponse(call: Call, response: Response) {
                if (cont.isActive) cont.resume(response) else response.close()
            }
        })
    }

    suspend fun healthCheck(serverUrl: String = base()): Boolean = withContext(Dispatchers.IO) {
        val req = try {
            Request.Builder().url("${serverUrl.trimEnd('/')}/api/health").get().build()
        } catch (_: IllegalArgumentException) {
            return@withContext false
        }
        try {
            awaitCall(http.newCall(req)).use { it.isSuccessful }
        } catch (e: IOException) {
            false
        }
    }

    suspend fun login(identifier: String, password: String): Pair<String, NoteUser> {
        val clean = identifier.trim()
        try {
            return authWithPassword(clean, password)
        } catch (err: ApiException) {
            if (clean.contains("@")) throw err
        }
        // Username fallback: resolve email via users listRule
        val encoded = URLEncoder.encode("username='${clean.replace("'", "\\'")}'", "UTF-8")
        val listReq = Request.Builder()
            .url("${base()}/api/collections/users/records?perPage=1&filter=$encoded")
            .get()
            .build()
        val listBody = execute(listReq)
        val parsed = json.decodeFromString<PbListResponse>(listBody)
        val first = parsed.items.firstOrNull()?.jsonObject
            ?: throw ApiException(404, "No account found with that username.")
        val email = first["email"]?.jsonPrimitive?.contentOrNull.orEmpty()
        if (email.isBlank()) throw ApiException(400, "Please sign in using your email address.")
        return authWithPassword(email, password)
    }

    private suspend fun authWithPassword(identity: String, password: String): Pair<String, NoteUser> {
        val payload = buildJsonObject {
            put("identity", identity)
            put("password", password)
        }.toString()
        val req = Request.Builder()
            .url("${base()}/api/collections/users/auth-with-password")
            .post(payload.toRequestBody(jsonMedia))
            .build()
        val res = json.decodeFromString<PbAuthResponse>(execute(req))
        val user = parseUser(res.record?.jsonObject ?: throw ApiException(500, "Invalid auth response"))
        return res.token to user
    }

    suspend fun register(username: String, email: String, password: String): Pair<String, NoteUser> {
        val payload = buildJsonObject {
            put("username", username.trim())
            put("email", email.trim())
            put("password", password)
            put("passwordConfirm", password)
            put("emailVisibility", true)
        }.toString()
        val req = Request.Builder()
            .url("${base()}/api/collections/users/records")
            .post(payload.toRequestBody(jsonMedia))
            .build()
        execute(req)
        return authWithPassword(email.trim(), password)
    }

    suspend fun authRefresh(): Pair<String, NoteUser> {
        val req = Request.Builder()
            .url("${base()}/api/collections/users/auth-refresh")
            .withAuth()
            .post("{}".toRequestBody(jsonMedia))
            .build()
        val res = json.decodeFromString<PbAuthResponse>(execute(req))
        val user = parseUser(res.record?.jsonObject ?: throw ApiException(500, "Invalid refresh response"))
        return res.token to user
    }

    suspend fun updateUserFields(userId: String, fields: JsonObject): NoteUser {
        val req = Request.Builder()
            .url("${base()}/api/collections/users/records/$userId")
            .withAuth()
            .patch(fields.toString().toRequestBody(jsonMedia))
            .build()
        val obj = json.parseToJsonElement(execute(req)).jsonObject
        return parseUser(obj)
    }

    suspend fun fetchNotes(userId: String): List<Note> {
        val filter = URLEncoder.encode("user='$userId'", "UTF-8")
        val all = mutableListOf<Note>()
        var page = 1
        while (true) {
            val req = Request.Builder()
                .url("${base()}/api/collections/notes/records?perPage=200&page=$page&filter=$filter")
                .withAuth()
                .get()
                .build()
            val list = json.decodeFromString<PbListResponse>(execute(req))
            list.items.forEach { el -> all += parseNote(el.jsonObject) }
            if (page >= list.totalPages || list.items.isEmpty()) break
            page++
        }
        return all
    }

    suspend fun fetchNote(id: String): Note {
        val req = Request.Builder()
            .url("${base()}/api/collections/notes/records/$id")
            .withAuth()
            .get()
            .build()
        return parseNote(json.parseToJsonElement(execute(req)).jsonObject)
    }

    suspend fun fetchSections(userId: String): List<Section> {
        val filter = URLEncoder.encode("user='$userId'", "UTF-8")
        val req = Request.Builder()
            .url("${base()}/api/collections/sections/records?perPage=200&filter=$filter")
            .withAuth()
            .get()
            .build()
        val list = json.decodeFromString<PbListResponse>(execute(req))
        return list.items.map { parseSection(it.jsonObject) }
    }

    suspend fun createRecord(collection: String, payloadJson: String): JsonObject {
        val req = Request.Builder()
            .url("${base()}/api/collections/$collection/records")
            .withAuth()
            .post(payloadJson.toRequestBody(jsonMedia))
            .build()
        return json.parseToJsonElement(execute(req)).jsonObject
    }

    suspend fun updateRecord(collection: String, recordId: String, payloadJson: String): JsonObject {
        val req = Request.Builder()
            .url("${base()}/api/collections/$collection/records/$recordId")
            .withAuth()
            .patch(payloadJson.toRequestBody(jsonMedia))
            .build()
        return json.parseToJsonElement(execute(req)).jsonObject
    }

    suspend fun deleteRecord(collection: String, recordId: String) {
        val req = Request.Builder()
            .url("${base()}/api/collections/$collection/records/$recordId")
            .withAuth()
            .delete()
            .build()
        execute(req)
    }

    suspend fun uploadPhoto(userId: String, filename: String, mimeType: String, bytes: ByteArray): Pair<String, String> {
        val body = MultipartBody.Builder()
            .setType(MultipartBody.FORM)
            .addFormDataPart("user", userId)
            .addFormDataPart("image", filename, bytes.toRequestBody(mimeType.toMediaType()))
            .build()
        val req = Request.Builder()
            .url("${base()}/api/collections/note_photos/records")
            .withAuth()
            .post(body)
            .build()
        val obj = json.parseToJsonElement(execute(req)).jsonObject
        val id = obj["id"]?.jsonPrimitive?.contentOrNull.orEmpty()
        val file = obj["image"]?.jsonPrimitive?.contentOrNull.orEmpty()
        return "/api/files/note_photos/$id/$file" to id
    }

    suspend fun uploadAttachment(userId: String, filename: String, mimeType: String, bytes: ByteArray): Triple<String, String, Long> {
        val body = MultipartBody.Builder()
            .setType(MultipartBody.FORM)
            .addFormDataPart("user", userId)
            .addFormDataPart("filename", filename)
            .addFormDataPart("mime_type", mimeType)
            .addFormDataPart("size", bytes.size.toString())
            .addFormDataPart("file", filename, bytes.toRequestBody(mimeType.toMediaType()))
            .build()
        val req = Request.Builder()
            .url("${base()}/api/collections/note_attachments/records")
            .withAuth()
            .post(body)
            .build()
        val obj = json.parseToJsonElement(execute(req)).jsonObject
        val id = obj["id"]?.jsonPrimitive?.contentOrNull.orEmpty()
        val file = obj["file"]?.jsonPrimitive?.contentOrNull.orEmpty()
        return Triple("/api/files/note_attachments/$id/$file", id, bytes.size.toLong())
    }

    fun noteToCreateJson(note: Note): String = buildJsonObject {
        put("id", note.id)
        put("user", note.userId)
        put("title", note.title)
        put("blocks", encodeBlocks(note.blocks))
        put("tags", buildJsonArray { note.tags.forEach { add(JsonPrimitive(it)) } })
        put("color", note.color)
        put("is_pinned", note.isPinned)
        put("locked", note.isLocked)
        if (note.sectionId != null) put("section", note.sectionId) else put("section", JsonNull)
        if (note.deletedAt != null) put("deleted_at", note.deletedAt)
    }.toString()

    fun noteToUpdateJson(note: Note): String = buildJsonObject {
        put("title", note.title)
        put("blocks", encodeBlocks(note.blocks))
        put("tags", buildJsonArray { note.tags.forEach { add(JsonPrimitive(it)) } })
        put("color", note.color)
        put("is_pinned", note.isPinned)
        put("locked", note.isLocked)
        if (note.sectionId != null) put("section", note.sectionId) else put("section", JsonNull)
        if (note.deletedAt != null) put("deleted_at", note.deletedAt) else put("deleted_at", JsonNull)
        if (note.shareToken != null) put("share_token", note.shareToken) else put("share_token", JsonNull)
        put("share_can_edit", note.shareCanEdit)
    }.toString()

    private fun encodeBlocks(blocks: List<NoteBlock>): JsonArray = buildJsonArray {
        for (b in blocks) {
            add(buildJsonObject {
                put("id", b.id)
                put("type", b.type)
                when (b.type) {
                    "text" -> put("content", b.content.orEmpty())
                    "checklist" -> put("items", buildJsonArray {
                        b.items.orEmpty().forEach { it ->
                            add(buildJsonObject {
                                put("id", it.id)
                                put("text", it.text)
                                put("checked", it.checked)
                            })
                        }
                    })
                    "bullet" -> put("items", buildJsonArray {
                        val list = b.bulletItems ?: b.items?.map { BulletItem(it.id, it.text) }.orEmpty()
                        list.forEach { it ->
                            add(buildJsonObject {
                                put("id", it.id)
                                put("text", it.text)
                            })
                        }
                    })
                    "code" -> {
                        put("code", b.code.orEmpty())
                        put("language", b.language ?: "plaintext")
                    }
                    "photo" -> {
                        put("url", b.url.orEmpty())
                        put("storagePath", b.storagePath.orEmpty())
                        put("caption", b.caption.orEmpty())
                    }
                    "file" -> {
                        put("url", b.url.orEmpty())
                        put("storagePath", b.storagePath.orEmpty())
                        put("filename", b.filename.orEmpty())
                        put("mimeType", b.mimeType ?: "application/octet-stream")
                        put("size", b.size ?: 0L)
                    }
                }
            })
        }
    }

    private fun parseUser(obj: JsonObject): NoteUser {
        val id = obj["id"]?.jsonPrimitive?.contentOrNull.orEmpty()
        val email = obj["email"]?.jsonPrimitive?.contentOrNull.orEmpty()
        val username = obj["username"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
            ?: email.substringBefore("@").ifBlank { id }
        val avatar = obj["avatar"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
            ?.let { "/api/files/_pb_users_auth_/$id/$it" }
        val pin = obj["notes_pin"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
        val autoRelock = obj["auto_relock"]?.jsonPrimitive?.booleanOrNull ?: false
        val ic = obj["image_compression"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() } ?: "80"
        return NoteUser(id, email, username, avatar, pin, autoRelock, ic)
    }

    private fun parseSection(obj: JsonObject): Section = Section(
        id = obj["id"]?.jsonPrimitive?.contentOrNull.orEmpty(),
        name = obj["name"]?.jsonPrimitive?.contentOrNull.orEmpty(),
        userId = obj["user"]?.jsonPrimitive?.contentOrNull.orEmpty(),
        createdAt = obj["created"]?.jsonPrimitive?.contentOrNull.orEmpty()
    )

    /** Parses a notes record returned by create/update/fetch, including PocketBase created/updated. */
    fun noteFromRecord(obj: JsonObject): Note = parseNote(obj)

    private fun parseNote(obj: JsonObject): Note {
        val blocksEl = obj["blocks"]
        val blocksArr = when (blocksEl) {
            is JsonArray -> blocksEl
            is JsonPrimitive -> runCatching { json.parseToJsonElement(blocksEl.content).jsonArray }.getOrNull()
            else -> null
        } ?: JsonArray(emptyList())

        val blocks = blocksArr.mapNotNull { el ->
            val b = runCatching { el.jsonObject }.getOrNull() ?: return@mapNotNull null
            val id = b["id"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
            val type = b["type"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
            when (type) {
                "text" -> NoteBlock(id = id, type = "text", content = b["content"]?.jsonPrimitive?.contentOrNull.orEmpty())
                "checklist" -> {
                    val items = b["items"]?.jsonArray?.mapNotNull { itemEl ->
                        val io = runCatching { itemEl.jsonObject }.getOrNull() ?: return@mapNotNull null
                        ChecklistItem(
                            id = io["id"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                            text = io["text"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                            checked = io["checked"]?.jsonPrimitive?.booleanOrNull ?: false
                        )
                    }.orEmpty()
                    NoteBlock(id = id, type = "checklist", items = items)
                }
                "bullet" -> {
                    val items = b["items"]?.jsonArray?.mapNotNull { itemEl ->
                        val io = runCatching { itemEl.jsonObject }.getOrNull() ?: return@mapNotNull null
                        BulletItem(
                            id = io["id"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                            text = io["text"]?.jsonPrimitive?.contentOrNull.orEmpty()
                        )
                    }.orEmpty()
                    NoteBlock(id = id, type = "bullet", bulletItems = items)
                }
                "code" -> NoteBlock(
                    id = id,
                    type = "code",
                    code = b["code"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                    language = b["language"]?.jsonPrimitive?.contentOrNull ?: "plaintext"
                )
                "photo" -> NoteBlock(
                    id = id,
                    type = "photo",
                    url = b["url"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                    storagePath = b["storagePath"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                    caption = b["caption"]?.jsonPrimitive?.contentOrNull.orEmpty()
                )
                "file" -> NoteBlock(
                    id = id,
                    type = "file",
                    url = b["url"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                    storagePath = b["storagePath"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                    filename = b["filename"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                    mimeType = b["mimeType"]?.jsonPrimitive?.contentOrNull ?: "application/octet-stream",
                    size = b["size"]?.jsonPrimitive?.longOrNull ?: 0L
                )
                else -> null
            }
        }

        val tagsEl = obj["tags"]
        val tagsArr = when (tagsEl) {
            is JsonArray -> tagsEl
            is JsonPrimitive -> runCatching { json.parseToJsonElement(tagsEl.content).jsonArray }.getOrNull()
            else -> null
        } ?: JsonArray(emptyList())
        val tags = tagsArr.mapNotNull { runCatching { it.jsonPrimitive.contentOrNull }.getOrNull() }

        return Note(
            id = obj["id"]?.jsonPrimitive?.contentOrNull.orEmpty(),
            userId = obj["user"]?.jsonPrimitive?.contentOrNull.orEmpty(),
            title = obj["title"]?.jsonPrimitive?.contentOrNull.orEmpty(),
            blocks = blocks,
            tags = tags,
            color = obj["color"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() } ?: "default",
            isPinned = obj["is_pinned"]?.jsonPrimitive?.booleanOrNull ?: false,
            isLocked = obj["locked"]?.jsonPrimitive?.booleanOrNull ?: false,
            sectionId = obj["section"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() },
            shareToken = obj["share_token"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() },
            shareCanEdit = obj["share_can_edit"]?.jsonPrimitive?.booleanOrNull ?: false,
            deletedAt = obj["deleted_at"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() },
            createdAt = obj["created"]?.jsonPrimitive?.contentOrNull.orEmpty(),
            updatedAt = obj["updated"]?.jsonPrimitive?.contentOrNull.orEmpty(),
            serverUpdatedAt = obj["updated"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
        )
    }
}
