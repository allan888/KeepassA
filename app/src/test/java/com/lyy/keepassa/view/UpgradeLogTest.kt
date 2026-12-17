package com.lyy.keepassa.view

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class UpgradeLogTest {
  @Test fun keepsBodyAndLinksAcrossVersions() {
    val log = UpgradeLog(
      "### 2.8.1\r\n* 修复问题\r\n\r\n#### 2.7\n- [设置](route://app) 和 [网页](https://example.org)\n![demo](https://example.org/a.png)",
      "查看截图"
    )
    assertEquals("2.8.1\n• 修复问题\n\n2.7\n• 设置 和 网页\n查看截图", log.text)
    assertEquals(listOf("2.8.1", "2.7"), log.headings.map { log.text.substring(it) })
    assertEquals(listOf("设置", "网页", "查看截图"), log.links.map { log.text.substring(it.range) })
    assertEquals("route://app", log.links.first().url)
  }

  @Test fun bundledLogsRetainAllListItems() {
    for (language in listOf("zh_CN", "en")) {
      val source = File("src/main/assets/version_log/version_log_$language.md").readText()
      val log = UpgradeLog(source, "View screenshot")
      val entries = source.lines().filter { it.startsWith("* ") || it.startsWith("- ") }
      val displayed = log.text.lines().filter { it.startsWith("• ") }
      assertTrue(entries.isNotEmpty())
      assertEquals(entries.size, displayed.size)
      assertTrue(displayed.all { it.drop(2).isNotBlank() })
      assertEquals(entries.filterNot { "](" in it }.map { it.drop(2) },
        entries.zip(displayed).filterNot { "](" in it.first }.map { it.second.drop(2) })
    }
  }
}
