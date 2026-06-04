import java.io.BufferedReader
import java.io.FileReader
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.nio.charset.StandardCharsets
import java.time.OffsetDateTime
import scala.annotation.tailrec

object Main {
  val CloudEndpoint = "https://pl2-dmbsl-web-2026-dte7a6b0a2ehebam.spaincentral-01.azurewebsites.net/api/resultados"

  // Modelo de una fila del CSV ya limpia.
  case class Flight(
      id: String,
      tailNum: String,
      depDelay: Option[Double],
      arrDelay: Option[Double],
      weatherDelay: Option[Double],
      depTime: Option[Double],
      arrTime: Option[Double],
      origin: String,
      dest: String
  )

  // Datos cargados y contadores de lectura.
  case class Dataset(
      flights: List[Flight],
      rowsRead: Int,
      rowsLoaded: Int,
      rowsSkipped: Int,
      hasDepTime: Boolean,
      hasArrTime: Boolean
  )

  // Posiciones de las columnas que necesitamos.
  case class Columns(
      tailNum: Int,
      depDelay: Int,
      arrDelay: Int,
      weatherDelay: Int,
      depTime: Option[Int],
      arrTime: Option[Int],
      origin: Int,
      dest: Int
  )

  case class DelayHit(id: String, tailNum: String, minutes: Double)
  case class NumericChoice(name: String, selector: Flight => Option[Double])
  case class PhaseResult(phase: String, options: String, summary: String, resultData: String, total: Int)

  // Punto de entrada: carga el CSV y abre el menu.
  def main(args: Array[String]): Unit = {
    val path = askCsvPath("Airline_dataset.csv")
    loadDataset(path) match {
      case Left(error) =>
        println(error)
      case Right(dataset) =>
        println("Lectura completada.")
        println("Filas leidas: " + dataset.rowsRead)
        println("Filas cargadas: " + dataset.rowsLoaded)
        println("Filas omitidas: " + dataset.rowsSkipped)
        menu(dataset)
    }
  }

  // Dejamos escribir otra ruta si el CSV no esta junto al proyecto.
  def askCsvPath(defaultPath: String): String = {
    println("Introduce la ruta del CSV.")
    println("Pulsa ENTER para usar la ruta por defecto:")
    println(defaultPath)
    print("> ")
    val input = readCleanLine()
    if (input == "") defaultPath else input
  }

  // Menu principal. En esta version se puede subir cada resultado.
  @tailrec
  def menu(dataset: Dataset): Unit = {
    println()
    println("Menu de opciones:")
    println("(1) Retraso en salida (Fase 01)")
    println("(2) Retraso en llegada (Fase 02)")
    println("(3) Reduccion de retraso (Fase 03)")
    println("(4) Histograma de aeropuertos (Fase 04)")
    println("(x) Salir")
    print("Elige una opcion: ")

    readCleanLine().toLowerCase match {
      case "1" =>
        maybeUpload(runDelayPhase(dataset, "FASE 01: Retraso en despegues", "salida", flight => flight.depDelay))
        menu(dataset)
      case "2" =>
        maybeUpload(runDelayPhase(dataset, "FASE 02: Retraso en aterrizajes", "llegada", flight => flight.arrDelay))
        menu(dataset)
      case "3" =>
        maybeUpload(runReductionPhase(dataset))
        menu(dataset)
      case "4" =>
        maybeUpload(runHistogramPhase(dataset))
        menu(dataset)
      case "x" =>
        println("Saliendo del programa...")
      case _ =>
        println("Opcion no valida.")
        menu(dataset)
    }
  }

  // Carga el fichero y convierte cada fila valida en Flight.
  def loadDataset(path: String): Either[String, Dataset] = {
    try {
      val reader = new BufferedReader(new FileReader(path))
      try {
        val headerLine = reader.readLine()
        if (headerLine == null) {
          Left("El CSV no contiene cabecera.")
        } else {
          parseColumns(parseCsvLine(headerLine)) match {
            case Left(error) =>
              Left(error)
            case Right(columns) =>
              val result = readRows(reader, columns, Nil, 0, 0, 0)
              Right(
                Dataset(
                  result._1,
                  result._2,
                  result._3,
                  result._4,
                  hasIndex(columns.depTime),
                  hasIndex(columns.arrTime)
                )
              )
          }
        }
      } finally {
        reader.close()
      }
    } catch {
      case error: Exception =>
        Left("No se pudo cargar el CSV: " + error.getMessage)
    }
  }

  // Lectura recursiva de filas, acumulando datos correctos y omitidos.
  @tailrec
  def readRows(
      reader: BufferedReader,
      columns: Columns,
      acc: List[Flight],
      rowsRead: Int,
      rowsLoaded: Int,
      rowsSkipped: Int
  ): (List[Flight], Int, Int, Int) = {
    val line = reader.readLine()
    if (line == null) {
      (ownReverse(acc), rowsRead, rowsLoaded, rowsSkipped)
    } else {
      makeFlight(parseCsvLine(line), columns) match {
        case Some(flight) =>
          readRows(reader, columns, flight :: acc, rowsRead + 1, rowsLoaded + 1, rowsSkipped)
        case None =>
          readRows(reader, columns, acc, rowsRead + 1, rowsLoaded, rowsSkipped + 1)
      }
    }
  }

  // Busca en la cabecera los nombres de columnas que usa la practica.
  def parseColumns(headers: List[String]): Either[String, Columns] = {
    val tail = findHeader(headers, "TAIL_NUM" :: Nil)
    val depDelay = findHeader(headers, "DEP_DELAY" :: Nil)
    val arrDelay = findHeader(headers, "ARR_DELAY" :: Nil)
    val weatherDelay = findHeader(headers, "WEATHER_DELAY" :: Nil)
    val depTime = findHeader(headers, "DEP_TIME" :: Nil)
    val arrTime = findHeader(headers, "ARR_TIME" :: Nil)
    val origin = findHeader(headers, "ORIGIN_AIRPORT" :: "ORIGIN" :: Nil)
    val dest = findHeader(headers, "DEST_AIRPORT" :: "DEST" :: Nil)

    (tail, depDelay, arrDelay, weatherDelay, origin, dest) match {
      case (Some(tailIndex), Some(depIndex), Some(arrIndex), Some(weatherIndex), Some(originIndex), Some(destIndex)) =>
        Right(Columns(tailIndex, depIndex, arrIndex, weatherIndex, depTime, arrTime, originIndex, destIndex))
      case _ =>
        Left("Error: faltan columnas obligatorias en el CSV.")
    }
  }

  // Convierte una fila del CSV al modelo interno.
  def makeFlight(fields: List[String], columns: Columns): Option[Flight] = {
    val id = getAt(fields, 0).trim
    if (id == "") {
      None
    } else {
      Some(
        Flight(
          id,
          getAt(fields, columns.tailNum).trim,
          parseDoubleCell(getAt(fields, columns.depDelay)),
          parseDoubleCell(getAt(fields, columns.arrDelay)),
          parseDoubleCell(getAt(fields, columns.weatherDelay)),
          parseOptionalDoubleCell(fields, columns.depTime),
          parseOptionalDoubleCell(fields, columns.arrTime),
          getAt(fields, columns.origin).trim,
          getAt(fields, columns.dest).trim
        )
      )
    }
  }

  // Parser CSV sencillo, teniendo en cuenta comillas y comas internas.
  def parseCsvLine(line: String): List[String] = {
    @tailrec
    def loop(position: Int, quoted: Boolean, cell: String, fields: List[String]): List[String] = {
      safeCharAt(line, position) match {
        case None =>
          ownReverse(cell :: fields)
        case Some('"') =>
          if (quoted) {
            safeCharAt(line, position + 1) match {
              case Some('"') =>
                loop(position + 2, quoted, cell + "\"", fields)
              case _ =>
                loop(position + 1, false, cell, fields)
            }
          } else {
            loop(position + 1, true, cell, fields)
          }
        case Some(',') =>
          if (quoted) {
            loop(position + 1, quoted, cell + ",", fields)
          } else {
            loop(position + 1, quoted, "", cell :: fields)
          }
        case Some(character) =>
          loop(position + 1, quoted, cell + character, fields)
      }
    }

    loop(0, false, "", Nil)
  }

  // Si una posicion no existe, devolvemos None y seguimos sin romper la carga.
  def safeCharAt(text: String, position: Int): Option[Char] = {
    try {
      Some(text.charAt(position))
    } catch {
      case _: Exception => None
    }
  }

  // Los campos vacios o no numericos se tratan como dato ausente.
  def parseDoubleCell(cell: String): Option[Double] = {
    val clean = cell.trim
    if (clean == "") {
      None
    } else {
      try {
        Some(clean.toDouble)
      } catch {
        case _: Exception => None
      }
    }
  }

  // Algunas columnas pueden no venir en todos los CSV.
  def parseOptionalDoubleCell(fields: List[String], maybeIndex: Option[Int]): Option[Double] = {
    maybeIndex match {
      case Some(index) => parseDoubleCell(getAt(fields, index))
      case None        => None
    }
  }

  // Fases 01 y 02: cambia la columna, pero el recorrido es el mismo.
  def runDelayPhase(
      dataset: Dataset,
      title: String,
      label: String,
      selector: Flight => Option[Double]
  ): Option[PhaseResult] = {
    println()
    println("--- " + title + " ---")
    val threshold = askInt("Introduce el umbral en minutos: ")
    val hits = collectDelayHits(dataset.flights, threshold, selector, Nil)
    val total = ownCount(hits)
    println()
    println("Resultados:")
    printDelayHits(hits, label)
    println("Se han encontrado " + total + " aviones.")
    println("--- Fin de la fase ---")
    Some(
      PhaseResult(
        title,
        "umbral=" + threshold,
        "Aviones encontrados: " + total,
        delayHitsToText(hits, label, 50, total),
        total
      )
    )
  }

  // Selecciona los vuelos que cumplen el umbral indicado.
  @tailrec
  def collectDelayHits(
      flights: List[Flight],
      threshold: Int,
      selector: Flight => Option[Double],
      acc: List[DelayHit]
  ): List[DelayHit] = {
    flights match {
      case Nil =>
        ownReverse(acc)
      case flight :: tail =>
        selector(flight) match {
          case Some(minutes) =>
            if (matchesThreshold(minutes, threshold)) {
              collectDelayHits(tail, threshold, selector, DelayHit(flight.id, flight.tailNum, minutes) :: acc)
            } else {
              collectDelayHits(tail, threshold, selector, acc)
            }
          case None =>
            collectDelayHits(tail, threshold, selector, acc)
        }
    }
  }

  def matchesThreshold(value: Double, threshold: Int): Boolean = {
    if (threshold >= 0) value >= threshold else value <= threshold
  }

  @tailrec
  def printDelayHits(hits: List[DelayHit], label: String): Unit = {
    hits match {
      case Nil =>
        ()
      case hit :: tail =>
        println(delayHitLine(hit, label))
        printDelayHits(tail, label)
    }
  }

  def delayHitLine(hit: DelayHit, label: String): String = {
    "- ID #" + hit.id +
      " | Matricula: " + hit.tailNum +
      " | Retraso (" + label + "): " + showIntValue(hit.minutes) + " min"
  }

  def delayHitsToText(hits: List[DelayHit], label: String, limit: Int, total: Int): String = {
    val base = delayHitsToTextLoop(hits, label, limit, 0, "")
    if (total > limit) {
      base + "\n... resultado recortado en Cloud. Total real: " + total
    } else {
      base
    }
  }

  @tailrec
  def delayHitsToTextLoop(hits: List[DelayHit], label: String, limit: Int, shown: Int, acc: String): String = {
    hits match {
      case Nil =>
        acc
      case hit :: tail =>
        if (shown >= limit) {
          acc
        } else {
          delayHitsToTextLoop(tail, label, limit, shown + 1, appendLine(acc, delayHitLine(hit, label)))
        }
    }
  }

  // Fase 03: reduccion simple de maximo o minimo.
  def runReductionPhase(dataset: Dataset): Option[PhaseResult] = {
    println()
    println("--- FASE 03: Reduccion de retraso [3.1 Simple] ---")
    println("Columnas disponibles:")
    println("(1) DEP_DELAY")
    println("(2) ARR_DELAY")
    println("(3) WEATHER_DELAY")
    println("(4) DEP_TIME")
    println("(5) ARR_TIME")
    val columnOption = askInt("Elige una opcion: ")
    val operation = askInt("Operacion: (1) Maximo  (2) Minimo: ")

    if (operation != 1 && operation != 2) {
      println("Operacion no valida.")
      println("--- Fin de la Fase 03 ---")
      None
    } else {
      chooseNumericColumn(dataset, columnOption) match {
        case Some(choice) =>
          reduceColumn(dataset.flights, choice.selector, operation, None) match {
            case Some(value) =>
              val operationName = if (operation == 1) "Max()" else "Min()"
              val line = "[Simple] " + operationName + " " + choice.name + " = " + value
              println(line)
              println("--- Fin de la Fase 03 ---")
              Some(
                PhaseResult(
                  "FASE 03: Reduccion de retraso",
                  "columna=" + choice.name + "; operacion=" + operationName,
                  line,
                  line,
                  1
                )
              )
            case None =>
              println("No hay valores validos en la columna seleccionada.")
              println("--- Fin de la Fase 03 ---")
              None
          }
        case None =>
          println("Columna no disponible.")
          println("--- Fin de la Fase 03 ---")
          None
      }
    }
  }

  // Relaciona la opcion del menu con la columna numerica.
  def chooseNumericColumn(dataset: Dataset, option: Int): Option[NumericChoice] = {
    option match {
      case 1 => Some(NumericChoice("DEP_DELAY", flight => flight.depDelay))
      case 2 => Some(NumericChoice("ARR_DELAY", flight => flight.arrDelay))
      case 3 => Some(NumericChoice("WEATHER_DELAY", flight => flight.weatherDelay))
      case 4 =>
        if (dataset.hasDepTime) Some(NumericChoice("DEP_TIME", flight => flight.depTime)) else None
      case 5 =>
        if (dataset.hasArrTime) Some(NumericChoice("ARR_TIME", flight => flight.arrTime)) else None
      case _ => None
    }
  }

  // Recorre los valores disponibles y se queda con el mejor candidato.
  @tailrec
  def reduceColumn(
      flights: List[Flight],
      selector: Flight => Option[Double],
      operation: Int,
      best: Option[Int]
  ): Option[Int] = {
    flights match {
      case Nil =>
        best
      case flight :: tail =>
        selector(flight) match {
          case Some(value) =>
            val truncated = value.toInt
            val nextBest = best match {
              case Some(current) =>
                if (operation == 1 && truncated > current) {
                  Some(truncated)
                } else if (operation == 2 && truncated < current) {
                  Some(truncated)
                } else {
                  best
                }
              case None =>
                Some(truncated)
            }
            reduceColumn(tail, selector, operation, nextBest)
          case None =>
            reduceColumn(tail, selector, operation, best)
        }
    }
  }

  // Fase 04: histograma de aeropuertos de origen o destino.
  def runHistogramPhase(dataset: Dataset): Option[PhaseResult] = {
    println()
    println("--- FASE 04: Histograma de aeropuertos ---")
    println("(1) Origen")
    println("(2) Destino")
    val airportOption = askInt("Elige (1 o 2): ")
    val threshold = askInt("Umbral minimo de vuelos: ")

    val result = airportOption match {
      case 1 =>
        Some(printHistogramResult(dataset.flights, flight => flight.origin, threshold, "origen"))
      case 2 =>
        Some(printHistogramResult(dataset.flights, flight => flight.dest, threshold, "destino"))
      case _ =>
        println("Opcion no valida.")
        None
    }
    println("--- Fin de la Fase 04 ---")
    result
  }

  // Construye, muestra y prepara el resumen del histograma.
  def printHistogramResult(
      flights: List[Flight],
      selector: Flight => String,
      threshold: Int,
      label: String
  ): PhaseResult = {
    val histogram = buildHistogram(flights, selector, Nil)
    val maxValue = maxHistogramValue(histogram, threshold, 0)
    val totalUnique = ownCount(histogram)
    println()
    println("Aeropuertos unicos de " + label + ": " + totalUnique)
    println()
    val shown = printHistogram(histogram, threshold, maxValue, 0)
    println()
    println("Aeropuertos mostrados (umbral >= " + threshold + " vuelos): " + shown)
    PhaseResult(
      "FASE 04: Histograma de aeropuertos",
      "tipo=" + label + "; umbral=" + threshold,
      "Aeropuertos unicos: " + totalUnique + "; mostrados: " + shown,
      histogramToText(histogram, threshold, maxValue, 100, shown),
      shown
    )
  }

  // Recuento de aeropuertos usando una lista de pares.
  @tailrec
  def buildHistogram(
      flights: List[Flight],
      selector: Flight => String,
      histogram: List[(String, Int)]
  ): List[(String, Int)] = {
    flights match {
      case Nil =>
        histogram
      case flight :: tail =>
        val code = selector(flight).trim
        if (code == "") {
          buildHistogram(tail, selector, histogram)
        } else {
          buildHistogram(tail, selector, addAirport(code, histogram))
        }
    }
  }

  // Suma un aeropuerto al histograma sin mapas.
  def addAirport(code: String, histogram: List[(String, Int)]): List[(String, Int)] = {
    @tailrec
    def loop(rest: List[(String, Int)], prefix: List[(String, Int)]): List[(String, Int)] = {
      rest match {
        case Nil =>
          prependAll(prefix, (code, 1) :: Nil)
        case item :: tail =>
          if (item._1 == code) {
            prependAll(prefix, (item._1, item._2 + 1) :: tail)
          } else {
            loop(tail, item :: prefix)
          }
      }
    }

    loop(histogram, Nil)
  }

  @tailrec
  def maxHistogramValue(histogram: List[(String, Int)], threshold: Int, current: Int): Int = {
    histogram match {
      case Nil =>
        current
      case item :: tail =>
        val next = if (item._2 >= threshold && item._2 > current) item._2 else current
        maxHistogramValue(tail, threshold, next)
    }
  }

  @tailrec
  def printHistogram(histogram: List[(String, Int)], threshold: Int, maxValue: Int, shown: Int): Int = {
    histogram match {
      case Nil =>
        shown
      case item :: tail =>
        if (item._2 >= threshold) {
          println(histogramLine(item, maxValue))
          printHistogram(tail, threshold, maxValue, shown + 1)
        } else {
          printHistogram(tail, threshold, maxValue, shown)
        }
    }
  }

  def histogramLine(item: (String, Int), maxValue: Int): String = {
    val barSize = if (maxValue > 0) (item._2 * 50) / maxValue else 0
    val safeBarSize = if (item._2 > 0 && barSize == 0) 1 else barSize
    padRight(item._1, 8) + " | " + padRight(item._2.toString, 8) + " " + repeatChar('#', safeBarSize)
  }

  def histogramToText(histogram: List[(String, Int)], threshold: Int, maxValue: Int, limit: Int, shown: Int): String = {
    val base = histogramToTextLoop(histogram, threshold, maxValue, limit, 0, "")
    if (shown > limit) {
      base + "\n... histograma recortado en Cloud. Total mostrado en consola: " + shown
    } else {
      base
    }
  }

  @tailrec
  def histogramToTextLoop(
      histogram: List[(String, Int)],
      threshold: Int,
      maxValue: Int,
      limit: Int,
      shown: Int,
      acc: String
  ): String = {
    histogram match {
      case Nil =>
        acc
      case item :: tail =>
        if (shown >= limit) {
          acc
        } else if (item._2 >= threshold) {
          histogramToTextLoop(tail, threshold, maxValue, limit, shown + 1, appendLine(acc, histogramLine(item, maxValue)))
        } else {
          histogramToTextLoop(tail, threshold, maxValue, limit, shown, acc)
        }
    }
  }

  // Tras cada fase dejamos elegir si se guarda en Azure.
  def maybeUpload(result: Option[PhaseResult]): Unit = {
    result match {
      case Some(phaseResult) =>
        if (askYesNo("Quieres enviar el resultado al Cloud? (s/n): ")) {
          val userName = askUserName()
          uploadResult(userName, phaseResult) match {
            case Right(message) => println(message)
            case Left(error)    => println(error)
          }
        }
      case None =>
        ()
    }
  }

  @tailrec
  def askYesNo(message: String): Boolean = {
    print(message)
    readCleanLine().toLowerCase match {
      case "s"  => true
      case "si" => true
      case "y"  => true
      case "n"  => false
      case "no" => false
      case ""   => false
      case _ =>
        println("Responde s o n.")
        askYesNo(message)
    }
  }

  @tailrec
  def askUserName(): String = {
    print("Nombre de usuario para Cloud: ")
    val userName = readCleanLine()
    if (userName == "") {
      println("El nombre no puede quedar vacio.")
      askUserName()
    } else {
      userName
    }
  }

  // Envia el resultado en JSON a la API publicada.
  def uploadResult(userName: String, result: PhaseResult): Either[String, String] = {
    try {
      val payload = cloudPayload(userName, result)
      val request = HttpRequest
        .newBuilder()
        .uri(URI.create(CloudEndpoint))
        .header("Content-Type", "application/json")
        .POST(HttpRequest.BodyPublishers.ofString(payload, StandardCharsets.UTF_8))
        .build()
      val response = HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8))
      val code = response.statusCode()
      if (code >= 200 && code < 300) {
        Right("Resultado enviado correctamente al Cloud.")
      } else {
        Left("No se pudo enviar al Cloud. HTTP " + code + ": " + response.body())
      }
    } catch {
      case error: Exception =>
        Left("No se pudo conectar con el Cloud: " + error.getMessage)
    }
  }

  // Monta el JSON que espera la aplicacion web.
  def cloudPayload(userName: String, result: PhaseResult): String = {
    "{" +
      jsonTextField("fecha", OffsetDateTime.now().toString) + "," +
      jsonTextField("usuario", userName) + "," +
      jsonTextField("fase", result.phase) + "," +
      jsonTextField("opciones", result.options) + "," +
      jsonTextField("resumen", result.summary) + "," +
      jsonTextField("resultado", result.resultData) + "," +
      "\"total\":" + result.total +
      "}"
  }

  def jsonTextField(name: String, value: String): String = {
    "\"" + name + "\":\"" + escapeJson(value) + "\""
  }

  def escapeJson(text: String): String = {
    @tailrec
    def loop(position: Int, acc: String): String = {
      safeCharAt(text, position) match {
        case None =>
          acc
        case Some('"') =>
          loop(position + 1, acc + "\\\"")
        case Some('\\') =>
          loop(position + 1, acc + "\\\\")
        case Some('\n') =>
          loop(position + 1, acc + "\\n")
        case Some('\r') =>
          loop(position + 1, acc + "\\r")
        case Some('\t') =>
          loop(position + 1, acc + "\\t")
        case Some(character) =>
          if (character < ' ') loop(position + 1, acc + " ")
          else loop(position + 1, acc + character)
      }
    }

    loop(0, "")
  }

  // A partir de aqui dejamos utilidades pequeñas propias.
  @tailrec
  def findHeader(headers: List[String], aliases: List[String], index: Int = 0): Option[Int] = {
    headers match {
      case Nil =>
        None
      case header :: tail =>
        if (stringInList(header.trim.toUpperCase, aliases)) Some(index)
        else findHeader(tail, aliases, index + 1)
    }
  }

  @tailrec
  def stringInList(value: String, values: List[String]): Boolean = {
    values match {
      case Nil          => false
      case head :: tail => if (head == value) true else stringInList(value, tail)
    }
  }

  @tailrec
  def getAt(values: List[String], target: Int, index: Int = 0): String = {
    values match {
      case Nil =>
        ""
      case head :: tail =>
        if (index == target) head else getAt(tail, target, index + 1)
    }
  }

  def hasIndex(index: Option[Int]): Boolean = {
    index match {
      case Some(_) => true
      case None    => false
    }
  }

  // Invertimos listas con acumulador porque no usamos llamadas ya hechas.
  @tailrec
  def ownReverse[A](values: List[A], acc: List[A] = Nil): List[A] = {
    values match {
      case Nil          => acc
      case head :: tail => ownReverse(tail, head :: acc)
    }
  }

  @tailrec
  def ownCount[A](values: List[A], acc: Int = 0): Int = {
    values match {
      case Nil       => acc
      case _ :: tail => ownCount(tail, acc + 1)
    }
  }

  @tailrec
  def prependAll[A](prefix: List[A], suffix: List[A]): List[A] = {
    prefix match {
      case Nil          => suffix
      case head :: tail => prependAll(tail, head :: suffix)
    }
  }

  def readCleanLine(): String = {
    val line = scala.io.StdIn.readLine()
    if (line == null) "" else line.trim
  }

  @tailrec
  def askInt(message: String): Int = {
    print(message)
    try {
      readCleanLine().toInt
    } catch {
      case _: Exception =>
        println("Valor no valido.")
        askInt(message)
    }
  }

  def showIntValue(value: Double): String = {
    value.toInt.toString
  }

  @tailrec
  def textSize(text: String, index: Int = 0): Int = {
    safeCharAt(text, index) match {
      case Some(_) => textSize(text, index + 1)
      case None    => index
    }
  }

  def padRight(text: String, width: Int): String = {
    val missing = width - textSize(text)
    if (missing <= 0) text else text + repeatChar(' ', missing)
  }

  def repeatChar(character: Char, times: Int): String = {
    @tailrec
    def loop(rest: Int, acc: String): String = {
      if (rest <= 0) acc else loop(rest - 1, acc + character)
    }

    loop(times, "")
  }

  def appendLine(acc: String, line: String): String = {
    if (acc == "") line else acc + "\n" + line
  }
}

