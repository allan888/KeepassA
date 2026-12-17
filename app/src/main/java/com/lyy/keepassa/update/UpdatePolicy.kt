// SPDX-License-Identifier: MPL-2.0
package com.lyy.keepassa.update

import java.io.InputStream
import java.io.OutputStream
import java.security.MessageDigest

internal object UpdatePolicy {
  const val APK = "KeepassA-arm64.apk"
  const val MAX_SIZE = 150L * 1024 * 1024
  private const val DAY = 86_400_000L
  private val version = Regex("""[0-9]{1,9}\.[0-9]{1,9}\.[0-9]{1,9}""")

  fun due(enabled: Boolean, last: Long, now: Long) =
    enabled && (last == 0L || last > now || now - last >= DAY)

  fun newer(tag: String, installed: String): Boolean {
    val candidate = tag.removePrefix("v")
    if (!version.matches(candidate) || !version.matches(installed)) return false
    val local = installed.split('.')
    candidate.split('.').forEachIndexed { i, value ->
      val diff = value.toInt() - local[i].toInt()
      if (diff != 0) return diff > 0
    }
    return false
  }

  fun checksum(text: String): String {
    val fields = text.trim().split(Regex("""[ \t]+"""))
    require(fields.size == 2 && fields[1] == APK && fields[0].matches(Regex("[a-fA-F0-9]{64}")))
    return fields[0].lowercase()
  }

  fun copyVerified(input: InputStream, output: OutputStream, expected: String, size: Long,
                   progress: (Int) -> Unit) {
    require(size in 1..MAX_SIZE)
    val digest = MessageDigest.getInstance("SHA-256")
    val buffer = ByteArray(65536)
    var total = 0L
    while (true) {
      val count = input.read(buffer)
      if (count < 0) break
      total += count
      require(total <= size)
      digest.update(buffer, 0, count)
      output.write(buffer, 0, count)
      progress((total * 100 / size).toInt())
    }
    require(total == size && hex(digest.digest()) == expected)
  }

  fun hex(bytes: ByteArray) = bytes.joinToString("") { "%02x".format(it) }
}
