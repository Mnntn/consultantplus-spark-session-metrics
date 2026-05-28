package ru.mnntn.dehw

import scala.collection.mutable

object MetricsCalculator {
  private val TargetDocument = "ACC_45616"

  def calculate(parsedSession: ParsedSession): FileMetrics = {
    val cardSearchAcc45616Count = parsedSession.searchesById.valuesIterator.count { search =>
      search.kind == SearchKind.CardSearch && search.documents.contains(TargetDocument)
    }.toLong

    val quickSearchesById = parsedSession.searchesById.collect {
      case (searchId, search) if search.kind == SearchKind.QuickSearch => searchId -> search
    }

    val quickSearchDocOpenCounts = mutable.Map.empty[(java.time.LocalDate, String), Long]

    parsedSession.docOpens.iterator.foreach { docOpen =>
      quickSearchesById.get(docOpen.searchId).foreach { search =>
        if (search.documents.contains(docOpen.documentId)) {
          val key = (docOpen.timestamp.toLocalDate, docOpen.documentId)
          val nextValue = quickSearchDocOpenCounts.getOrElse(key, 0L) + 1L
          quickSearchDocOpenCounts.update(key, nextValue)
        }
      }
    }

    FileMetrics(
      cardSearchAcc45616Count = cardSearchAcc45616Count,
      quickSearchDocOpenCounts = quickSearchDocOpenCounts.toMap,
      warnings = parsedSession.warnings
    )
  }
}
