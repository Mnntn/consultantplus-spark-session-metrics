package ru.mnntn.dehw

import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import java.util.Locale
import scala.collection.mutable

object SessionParser {
  private val PlainDateTimeFormatter =
    DateTimeFormatter.ofPattern("dd.MM.yyyy_HH:mm:ss")

  private val EnglishDateTimeFormatter =
    DateTimeFormatter.ofPattern("EEE, d MMM yyyy HH:mm:ss Z", Locale.ENGLISH)

  def parse(content: String, sourceName: String): ParsedSession = {
    val lines = normalize(content)
    val searches = mutable.LinkedHashMap.empty[String, SearchEvent]
    val docOpens = mutable.ArrayBuffer.empty[DocOpenEvent]
    val warnings = mutable.ArrayBuffer.empty[String]

    var index = 0
    while (index < lines.length) {
      val line = lines(index).trim

      if (line.isEmpty || line.startsWith("SESSION_START") || line.startsWith("SESSION_END")) {
        index += 1
      } else if (line.startsWith("QS ")) {
        val nextIndex = parseQuickSearch(lines, index, searches, warnings, sourceName)
        index = nextIndex
      } else if (line.startsWith("CARD_SEARCH_START ")) {
        val nextIndex = parseCardSearch(lines, index, searches, warnings, sourceName)
        index = nextIndex
      } else if (line.startsWith("DOC_OPEN ")) {
        parseDocOpen(line, warnings, sourceName).foreach(docOpens += _)
        index += 1
      } else {
        warnings += s"$sourceName: skipped unexpected line `${truncate(line)}`"
        index += 1
      }
    }

    ParsedSession(
      searchesById = searches.toMap,
      docOpens = docOpens.toVector,
      warnings = warnings.toVector
    )
  }

  private def isEventLine(line: String): Boolean = {
    val trimmed = line.trim
    trimmed.isEmpty ||
    trimmed.startsWith("SESSION_START") ||
    trimmed.startsWith("SESSION_END") ||
    trimmed.startsWith("QS ") ||
    trimmed.startsWith("CARD_SEARCH_START ") ||
    trimmed.startsWith("CARD_SEARCH_END") ||
    trimmed.startsWith("DOC_OPEN ")
  }

  private def parseQuickSearch(
      lines: Vector[String],
      index: Int,
      searches: mutable.Map[String, SearchEvent],
      warnings: mutable.ArrayBuffer[String],
      sourceName: String
  ): Int = {
    val (resultLines, nextIndex) = collectResultsBlock(lines, index + 1)
    if (resultLines.isEmpty) {
      warnings += s"$sourceName: QS without results block at index $index"
      index + 1
    } else {
      val header = lines(index).trim
      parseSearchHeader("QS", header, SearchKind.QuickSearch, resultLines, Vector.empty, warnings, sourceName)
        .foreach(event => searches.update(event.searchId, event))
      nextIndex
    }
  }

  private def parseCardSearch(
      lines: Vector[String],
      index: Int,
      searches: mutable.Map[String, SearchEvent],
      warnings: mutable.ArrayBuffer[String],
      sourceName: String
  ): Int = {
    val header = lines(index).trim
    val payload = mutable.ArrayBuffer.empty[String]
    var cursor = index + 1

    while (cursor < lines.length && !lines(cursor).trim.startsWith("CARD_SEARCH_END")) {
      payload += lines(cursor).trim
      cursor += 1
    }

    if (cursor >= lines.length) {
      warnings += s"$sourceName: CARD_SEARCH_START without CARD_SEARCH_END at index $index"
      cursor
    } else {
      val (resultLines, nextIndex) = collectResultsBlock(lines, cursor + 1)
      if (resultLines.isEmpty) {
        warnings += s"$sourceName: CARD_SEARCH_END without results block at index $cursor"
        return cursor + 1
      }
      parseSearchHeader(
        "CARD_SEARCH_START",
        header,
        SearchKind.CardSearch,
        resultLines,
        payload.toVector,
        warnings,
        sourceName
      ).foreach(event => searches.update(event.searchId, event))
      nextIndex
    }
  }

  private def parseSearchHeader(
      prefix: String,
      headerLine: String,
      kind: SearchKind,
      resultsLines: Vector[String],
      payload: Vector[String],
      warnings: mutable.ArrayBuffer[String],
      sourceName: String
  ): Option[SearchEvent] = {
    val headerBody = headerLine.stripPrefix(prefix).trim
    val timestampToken = headerBody.takeWhile(_ != ' ').trim
    val timestamp = parseTimestamp(timestampToken)
    if (timestamp.isEmpty) {
      warnings += s"$sourceName: cannot parse timestamp in `${truncate(headerLine)}`"
    }

    parseResultsBlock(resultsLines) match {
      case Some((searchId, documents)) =>
        Some(SearchEvent(kind, searchId, timestamp, documents, payload))
      case None =>
        warnings += s"$sourceName: cannot parse results block `${truncate(resultsLines.mkString(" | "))}`"
        None
    }
  }

  private def parseResultsBlock(lines: Vector[String]): Option[(String, Set[String])] = {
    val tokens = lines.iterator.flatMap(_.split("\\s+")).filter(_.nonEmpty).toVector
    if (tokens.isEmpty) {
      None
    } else {
      Some(tokens.head -> tokens.tail.toSet)
    }
  }

  private def collectResultsBlock(lines: Vector[String], startIndex: Int): (Vector[String], Int) = {
    val resultLines = mutable.ArrayBuffer.empty[String]
    var index = startIndex

    while (index < lines.length && !isEventLine(lines(index))) {
      val trimmed = lines(index).trim
      if (trimmed.nonEmpty) {
        resultLines += trimmed
      }
      index += 1
    }

    (resultLines.toVector, index)
  }

  private def parseDocOpen(
      line: String,
      warnings: mutable.ArrayBuffer[String],
      sourceName: String
  ): Option[DocOpenEvent] = {
    val tokens = line.split("\\s+").filter(_.nonEmpty)
    if (tokens.length < 4) {
      warnings += s"$sourceName: malformed DOC_OPEN `${truncate(line)}`"
      None
    } else {
      parseTimestamp(tokens(1)) match {
        case Some(timestamp) => Some(DocOpenEvent(timestamp, tokens(2), tokens(3)))
        case None =>
          warnings += s"$sourceName: cannot parse DOC_OPEN timestamp `${truncate(line)}`"
          None
      }
    }
  }

  private def parseTimestamp(raw: String): Option[LocalDateTime] =
    parsePlainTimestamp(raw).orElse(parseEnglishTimestamp(raw))

  private def parsePlainTimestamp(raw: String): Option[LocalDateTime] =
    try {
      Some(LocalDateTime.parse(raw, PlainDateTimeFormatter))
    } catch {
      case _: DateTimeParseException => None
    }

  private def parseEnglishTimestamp(raw: String): Option[LocalDateTime] =
    try {
      Some(OffsetDateTime.parse(raw.replace('_', ' '), EnglishDateTimeFormatter).toLocalDateTime)
    } catch {
      case _: DateTimeParseException => None
    }

  private def normalize(content: String): Vector[String] =
    content.replace("\r\n", "\n").replace('\r', '\n').split('\n').toVector

  private def truncate(value: String): String =
    if (value.length <= 120) value else value.take(117) + "..."
}
