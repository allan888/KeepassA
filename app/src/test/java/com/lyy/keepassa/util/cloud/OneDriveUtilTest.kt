package com.lyy.keepassa.util.cloud

import com.google.gson.Gson
import com.lyy.keepassa.ondrive.MsalSourceItem
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class OneDriveUtilTest {
  @get:Rule val dir = TemporaryFolder()

  private fun item(time: String, size: Long = 1443L): CloudFileInfo {
    val json = """{"id":"item","name":"demo.kdbx","size":$size,
      "lastModifiedDateTime":"$time","file":{"hashes":{"quickXorHash":"dummy"}}}"""
    return OneDriveUtil.msalItem2CloudItem(Gson().fromJson(json, MsalSourceItem::class.java))
  }

  @Test fun listsBothFilesWithWholeSeconds() {
    val items = listOf(item("2026-12-15T04:34:21Z", 0), item("2026-12-15T04:54:41Z"))
    assertEquals(listOf(0L, 1443L), items.map { it.size })
    assertEquals(listOf(1797309261000L, 1797310481000L), items.map { it.serviceModifyDate.time })
  }

  @Test fun preservesMillisecondsAndOffsets() {
    for (time in listOf("2026-12-15T04:34:21.123Z", "2026-12-15T12:34:21.123+08:00",
      "2026-12-15T04:34:21.1234567Z")) {
      assertEquals(1797309261123L, item(time).serviceModifyDate.time)
    }
  }

  private fun upload(code: Int, json: String): String? {
    val bytes = ByteArray(1443) { it.toByte() }
    val file = dir.newFile().apply { writeBytes(bytes) }
    val events = mutableListOf<String>()
    val url = "https://example.invalid/upload"
    val client = OkHttpClient.Builder().addInterceptor { chain ->
      val request = chain.request()
      events.add(request.method)
      assertEquals(url, request.url.toString())
      assertNull(request.header("Authorization"))
      assertEquals("bytes 0-1442/1443", request.header("Content-Range"))
      val body = requireNotNull(request.body)
      assertEquals("application/octet-stream", body.contentType().toString())
      assertEquals(1443L, body.contentLength())
      val buffer = Buffer()
      body.writeTo(buffer)
      assertArrayEquals(bytes, buffer.readByteArray())
      Response.Builder().request(request).protocol(Protocol.HTTP_1_1)
        .code(code).message("test").body(json.toResponseBody()).build()
    }.build()
    val id = runBlocking {
      OneDriveUtil.uploadDatabase(file, client) {
        events.add("create")
        url
      }
    }
    assertEquals(listOf("create", "PUT"), events)
    return id
  }

  @Test fun createsAndUpdates() {
    for (code in listOf(201, 200)) assertEquals("saved", upload(code, """{"id":"saved"}"""))
  }

  @Test fun rejectsPartialOrFailedTransfers() {
    for (code in listOf(202, 404, 500)) assertNull(upload(code, """{"id":"ignored"}"""))
  }

  @Test fun rejectsMissingOrBlankId() {
    for (json in listOf("{}", """{"id":"  "}""", "")) assertNull(upload(201, json))
  }

  @Test fun neverCreatesSessionForEmptyOrMissingFile() {
    val file = dir.newFile()
    val client = OkHttpClient()
    for (candidate in listOf(file, file.resolveSibling("missing.kdbx"))) {
      assertNull(runBlocking {
        OneDriveUtil.uploadDatabase(candidate, client) { error("unexpected session") }
      })
    }
  }
}
