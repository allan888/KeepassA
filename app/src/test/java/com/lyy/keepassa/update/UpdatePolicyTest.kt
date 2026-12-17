// SPDX-License-Identifier: MPL-2.0
package com.lyy.keepassa.update

import java.io.ByteArrayOutputStream
import org.junit.Assert.*
import org.junit.Test

class UpdatePolicyTest {
  private val digest = "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad"

  @Test fun comparesNumericVersionsAndRejectsUntrustedTags() {
    assertTrue(UpdatePolicy.newer("v2.10.0", "2.9.9"))
    assertTrue(UpdatePolicy.newer("3.0.0", "2.9.9"))
    for (tag in listOf("v2.9.9", "v2.9.8", "v2.10.0-rc1", "../apk", "v99999999999.0.0")) {
      assertFalse(UpdatePolicy.newer(tag, "2.9.9"))
    }
  }

  @Test fun respectsOptOutAndDailyInterval() {
    assertFalse(UpdatePolicy.due(false, 0, 100))
    assertTrue(UpdatePolicy.due(true, 0, 100))
    assertFalse(UpdatePolicy.due(true, 100, 86400099))
    assertTrue(UpdatePolicy.due(true, 100, 86400100))
    assertTrue(UpdatePolicy.due(true, 101, 100))
  }

  @Test fun acceptsOnlyTheExpectedArtifact() {
    assertEquals(digest, UpdatePolicy.checksum("$digest  KeepassA-arm64.apk\n"))
    for (text in listOf("$digest  other.apk", "bad  KeepassA-arm64.apk", "$digest  KeepassA-arm64.apk\nextra")) {
      assertTrue(runCatching { UpdatePolicy.checksum(text) }.isFailure)
    }
  }

  @Test fun checksLengthAndDigestBeforeInstallation() {
    fun copy(data: String, size: Long): String {
      val output = ByteArrayOutputStream()
      UpdatePolicy.copyVerified(data.byteInputStream(), output, digest, size) {}
      return output.toString("UTF-8")
    }
    assertEquals("abc", copy("abc", 3))
    for (bad in listOf("ab", "abcd", "abd")) {
      assertTrue(runCatching { copy(bad, 3) }.isFailure)
    }
    assertTrue(runCatching { copy("", 0) }.isFailure)
  }
}
