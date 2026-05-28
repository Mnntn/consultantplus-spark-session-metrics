package ru.mnntn.dehw

import org.scalatest.funsuite.AnyFunSuite

class SessionParserTest extends AnyFunSuite {
  test("parser handles quick search, card search and doc opens") {
    val content =
      """SESSION_START 01.05.2020_20:41:28
        |CARD_SEARCH_START 01.05.2020_20:43:27
        |$0 RLAW123_238416
        |CARD_SEARCH_END
        |23878480 RLAW123_238416 ACC_45616
        |QS 01.05.2020_20:43:57 {нецелевое использование земельного участка}
        |180254218 CJI_108773 ACC_45614 PSP_44
        |DOC_OPEN 01.05.2020_20:45:22 180254218 PSP_44
        |DOC_OPEN 01.05.2020_20:49:13 23878480 ACC_45616
        |SESSION_END 01.05.2020_20:57:54
        |""".stripMargin

    val parsed = SessionParser.parse(content, "sample")

    assert(parsed.searchesById.size === 2)
    assert(parsed.searchesById("23878480").kind === SearchKind.CardSearch)
    assert(parsed.searchesById("180254218").kind === SearchKind.QuickSearch)
    assert(parsed.docOpens.size === 2)

    val metrics = MetricsCalculator.calculate(parsed)
    assert(metrics.cardSearchAcc45616Count === 1L)
    assert(metrics.quickSearchDocOpenCounts.size === 1)
    assert(metrics.quickSearchDocOpenCounts.values.head === 1L)
  }

  test("parser supports alternative english timestamp in quick search") {
    val content =
      """SESSION_START 28.11.2020_17:09:42
        |QS Sat,_28_Nov_2020_17:19:06_+0300 {приказ}
        |13326572 LAW_104122 LAW_103864
        |DOC_OPEN 28.11.2020_17:20:47 13326572 LAW_103864
        |SESSION_END 28.11.2020_17:25:33
        |""".stripMargin

    val parsed = SessionParser.parse(content, "sample")
    val search = parsed.searchesById("13326572")

    assert(search.timestamp.nonEmpty)
    assert(search.documents.contains("LAW_103864"))
    assert(parsed.warnings.isEmpty)
  }

  test("metrics ignore doc opens that do not belong to quick search results") {
    val content =
      """SESSION_START 15.05.2020_00:56:30
        |QS 15.05.2020_00:57:11 {query}
        |31690328 LAW_366152 ACC_45614
        |DOC_OPEN 15.05.2020_00:57:59 31690328 LAW_366152
        |DOC_OPEN 15.05.2020_00:58:10 31690328 ACC_45616
        |DOC_OPEN 15.05.2020_00:58:15 99999999 LAW_366152
        |SESSION_END 15.05.2020_01:14:52
        |""".stripMargin

    val parsed = SessionParser.parse(content, "sample")
    val metrics = MetricsCalculator.calculate(parsed)

    assert(metrics.cardSearchAcc45616Count === 0L)
    assert(metrics.quickSearchDocOpenCounts.size === 1)
    assert(metrics.quickSearchDocOpenCounts.values.head === 1L)
  }
}
