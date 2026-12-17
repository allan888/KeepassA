package com.lyy.keepassa.view

/** Only the headings, lists and links used by assets/version_log. */
internal class UpgradeLog(markdown: String, imageLabel: String) {
  data class Link(val range: IntRange, val url: String)

  val headings = mutableListOf<IntRange>()
  val links = mutableListOf<Link>()
  val text = buildString {
    val linkPattern = Regex("""(!?)\[([^\]]*)]\(([^)]+)\)""")
    for (raw in markdown.lineSequence()) {
      val line = raw.trim()
      if (line.isEmpty()) continue
      if (isNotEmpty()) append('\n')
      if (line.startsWith('#')) {
        if (isNotEmpty()) append('\n')
        val start = length
        append(line.trimStart('#').trimStart())
        headings.add(start until length)
        continue
      }

      val bullet = line.startsWith("* ") || line.startsWith("- ")
      if (bullet) append("• ")
      val body = if (bullet) line.drop(2) else line
      var offset = 0
      for (match in linkPattern.findAll(body)) {
        append(body, offset, match.range.first)
        val (image, label, url) = match.destructured
        val start = length
        append(if (image.isNotEmpty()) imageLabel else label)
        links.add(Link(start until length, url))
        offset = match.range.last + 1
      }
      append(body, offset, body.length)
    }
  }
}
