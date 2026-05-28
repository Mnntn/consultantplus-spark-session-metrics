package ru.mnntn.dehw

import java.time.LocalDate
import java.time.LocalDateTime

sealed trait SearchKind extends Product with Serializable

object SearchKind {
  case object QuickSearch extends SearchKind
  case object CardSearch extends SearchKind
}

final case class SearchEvent(
    kind: SearchKind,
    searchId: String,
    timestamp: Option[LocalDateTime],
    documents: Set[String],
    payload: Vector[String]
) extends Serializable

final case class DocOpenEvent(
    timestamp: LocalDateTime,
    searchId: String,
    documentId: String
) extends Serializable

final case class ParsedSession(
    searchesById: Map[String, SearchEvent],
    docOpens: Vector[DocOpenEvent],
    warnings: Vector[String]
) extends Serializable

final case class FileMetrics(
    cardSearchAcc45616Count: Long,
    quickSearchDocOpenCounts: Map[(LocalDate, String), Long],
    warnings: Vector[String]
) extends Serializable
