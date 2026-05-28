package ru.mnntn.dehw

import java.nio.charset.Charset
import java.nio.file.Files
import java.nio.file.Paths
import java.time.LocalDate
import org.apache.spark.SparkConf
import org.apache.spark.SparkContext
import scala.collection.mutable

object Main {
  private val Windows1251 = Charset.forName("windows-1251")

  def main(args: Array[String]): Unit = {
    val inputPath = args.headOption.getOrElse("Сессии")
    val outputDir = args.lift(1).getOrElse("output")

    val sparkConf = new SparkConf()
      .setAppName("de-hw")
      .setIfMissing("spark.master", "local[*]")

    val sparkContext = new SparkContext(sparkConf)

    try {
      val metricsByFile = sparkContext
        .binaryFiles(inputPath)
        .map { case (path, portableDataStream) =>
          val content = new String(portableDataStream.toArray(), Windows1251)
          val parsed = SessionParser.parse(content, path)
          MetricsCalculator.calculate(parsed)
        }
        .cache()

      val cardSearchCount = metricsByFile.map(_.cardSearchAcc45616Count).sum().toLong

      val quickSearchOpensPerDay = metricsByFile
        .flatMap(_.quickSearchDocOpenCounts.iterator)
        .reduceByKey(_ + _)
        .collect()
        .sortBy { case ((date, documentId), _) => (date.toString, documentId) }

      val warningsCount = metricsByFile.map(_.warnings.size.toLong).sum().toLong
      val warnings = metricsByFile.flatMap(_.warnings).collect()

      writeResults(outputDir, cardSearchCount, quickSearchOpensPerDay, warningsCount, warnings)
      printSummary(cardSearchCount, quickSearchOpensPerDay, warningsCount)
    } finally {
      sparkContext.stop()
    }
  }

  private def writeResults(
      outputDir: String,
      cardSearchCount: Long,
      quickSearchOpensPerDay: Array[((LocalDate, String), Long)],
      warningsCount: Long,
      warnings: Array[String]
  ): Unit = {
    val outputPath = Paths.get(outputDir)
    Files.createDirectories(outputPath)

    val cardSearchFile = outputPath.resolve("card_search_acc_45616.txt")
    Files.writeString(
      cardSearchFile,
      s"ACC_45616 card search count: $cardSearchCount${System.lineSeparator()}",
      Charset.forName("UTF-8")
    )

    val quickSearchOpensFile = outputPath.resolve("quick_search_doc_opens_by_day.csv")
    val csvBody =
      ("date,document_id,open_count" +: quickSearchOpensPerDay.map {
        case ((date, documentId), count) => s"$date,$documentId,$count"
      }).mkString(System.lineSeparator()) + System.lineSeparator()
    Files.writeString(quickSearchOpensFile, csvBody, Charset.forName("UTF-8"))

    val warningsFile = outputPath.resolve("warnings.txt")
    val warningsSummaryFile = outputPath.resolve("warnings_summary.txt")

    val warningGroups = mutable.LinkedHashMap.empty[String, Int]
    warnings.foreach { warning =>
      val reason = warning.split(": ", 2).lift(1).getOrElse(warning)
      warningGroups.update(reason, warningGroups.getOrElse(reason, 0) + 1)
    }

    val warningsBody =
      (s"warnings_count=$warningsCount" +: warnings.toVector).mkString(System.lineSeparator()) + System.lineSeparator()
    Files.writeString(warningsFile, warningsBody, Charset.forName("UTF-8"))

    val summaryLines =
      ("count,reason" +: warningGroups.toVector.sortBy { case (_, count) => -count }.map {
        case (reason, count) => count.toString + ",\"" + reason.replace("\"", "\"\"") + "\""
      }).mkString(System.lineSeparator()) + System.lineSeparator()
    Files.writeString(warningsSummaryFile, summaryLines, Charset.forName("UTF-8"))
  }

  private def printSummary(
      cardSearchCount: Long,
      quickSearchOpensPerDay: Array[((LocalDate, String), Long)],
      warningsCount: Long
  ): Unit = {
    println(s"ACC_45616 card search count: $cardSearchCount")
    println(s"Quick search doc/day rows: ${quickSearchOpensPerDay.length}")
    println(s"Warnings count: $warningsCount")
  }
}
