# Distributed Airline Data Processor ✈️ - Scala & Azure Cloud Integration

[![Scala](https://img.shields.io/badge/Scala_2.13-DE3423?style=flat&logo=scala&logoColor=white)](https://www.scala-lang.org/)
[![Node.js](https://img.shields.io/badge/Node.js-339933?style=flat&logo=node.js&logoColor=white)](https://nodejs.org/)
[![Express](https://img.shields.io/badge/Express-000000?style=flat&logo=express&logoColor=white)](https://expressjs.com/)
[![Azure](https://img.shields.io/badge/Azure_App_Service-0089D6?style=flat&logo=microsoftazure&logoColor=white)](https://azure.microsoft.com/)
[![Azure Storage](https://img.shields.io/badge/Azure_Table_Storage-0089D6?style=flat&logo=microsoftazure&logoColor=white)](https://azure.microsoft.com/)

Este proyecto implementa una plataforma distribuida de análisis de big data que combina un **motor de procesamiento analítico local en Scala** diseñado bajo los más estrictos principios del **paradigma funcional puro** con una **arquitectura e integración en la nube en Microsoft Azure** para el almacenamiento y visualización persistente de los resultados en tiempo real.

El sistema procesa y analiza un dataset de vuelos reales de aerolíneas de EE. UU. (Airline Dataset) con más de **1.2 millones de registros**.

Desarrollado para la asignatura **Paradigmas Avanzados de Programación** en la **Universidad de Alcalá (UAH)**.

---

## 📐 Arquitectura del Sistema

El flujo completo del sistema está diseñado bajo una arquitectura desacoplada en la nube:

```mermaid
graph LR
    subgraph Cliente Local [Entorno Local - Host JVM]
        CSV[Airline_dataset.csv <br> 1.2M registros] --> ScalaApp[Proyecto Scala Cloud]
        ScalaApp -- "1. Parser CSV manual" --> ScalaApp
        ScalaApp -- "2. Análisis Funcional" --> ScalaApp
    end

    subgraph Arquitectura Cloud [Infraestructura Microsoft Azure]
        API[Azure App Service <br> API REST Node.js/Express]
        TableStorage[(Azure Table Storage <br> NoSQL Database)]
        Visor[Visor Web Público <br> HTML / CSS / JS]
    end

    %% Conexiones
    ScalaApp -- "3. HTTP POST (JSON) [JDK HttpClient]" --> API
    API -- "4. Persistencia NoSQL" --> TableStorage
    Visor -- "5. HTTP GET /api/resultados" --> API
    API -- "6. Recupera registros" --> TableStorage
```

---

## 🛠️ Detalles de Implementación por Bloques

### 1. Motor de Procesamiento Analítico (Scala)
Desarrollado en `ProyectoScalaCloud/` y `ProyectoScalaBase/`.
El motor realiza el análisis del dataset respetando restricciones extremas del **paradigma funcional puro**:
* **Inmutabilidad absoluta:** Sin variables mutables (`var` prohibido en todo el código).
* **Sin bucles imperativos:** Prohibido el uso de constructores tradicionales como `for` o `while`. Toda iteración se realiza mediante **recursividad de cola (`@tailrec`)** y **pattern matching**.
* **Sin colecciones ni operaciones prohibidas:** Prohibidas utilidades integradas como `length`, `reverse`, `filter`, `flatMap`, `flatten`, `last` o la concatenación directa de listas `++` y `:::`.
* **Funciones funcionales personalizadas:** Implementación propia de funciones optimizadas mediante llamadas recursivas y anotación `@tailrec`:
  * `ownReverse`: Invierte listas de forma eficiente en tiempo lineal.
  * `ownCount`: Cuenta elementos sin usar contadores mutables.
  * `prependAll`: Concatena listas en base al constructor `::` (cons).
  * `getAt` y `findHeader`: Extraen columnas específicas detectadas dinámicamente por nombre en la cabecera.
* **Parser CSV manual:** Implementado carácter por carácter para gestionar de forma nativa comillas y comas complejas del dataset, evitando dependencias externas de librerías como OpenCSV o Spark.
* **Representación Expresiva:** Uso de la mónada `Option[Double]` (`Some` / `None`) para modelar la ausencia o invalidez de valores numéricos de retrasos, forzando un tratamiento explícito y seguro de datos vacíos.

### 2. Infraestructura en la Nube e Integración (Node.js & Azure)
Ubicada en `azure-webapp/`.
* **API REST (Node.js / Express):** Servidor API que expone tres endpoints clave:
  * `GET /api/health`: Comprobación de salud e integridad del almacenamiento de Azure.
  * `POST /api/resultados`: Recibe las métricas analizadas por Scala (JSON estructurado) y genera un nuevo registro.
  * `GET /api/resultados`: Recupera y serializa los datos almacenados para el cliente web.
* **Persistencia NoSQL (Azure Table Storage):** Almacenamiento rápido y de bajo coste. Cada análisis de Scala crea una entidad indexada mediante `PartitionKey` (agrupado por práctica) y `RowKey` (generado por combinación de timestamp y UUID).
* **Seguridad de Secretos:** La API de Node.js actúa como *proxy* de seguridad. Las credenciales de almacenamiento (Connection String de Azure) se inyectan en variables de entorno del servidor, evitando exponer claves privadas en el cliente Scala o en el control de versiones.
* **Resolución de Políticas de Despliegue:** Despliegue en la región de *Spain Central* resolviendo de forma exitosa las directivas restrictivas (`Allowed resource deployment regions`) de la suscripción académica de Azure.
* **Visor Web:** Interfaz responsiva integrada con buscador general de texto, selector dinámico de fases y visor de detalles JSON de registros analíticos.

---

## 🚀 Guía de Despliegue y Configuración

### 1. Configurar y Desplegar el Backend en Azure
1. Ve al directorio `azure-webapp/`.
2. Instala las dependencias de Node.js locales:
   ```bash
   npm install
   ```
3. Configura tus credenciales locales en un archivo `.env` (excluido de git por seguridad):
   ```env
   AZURE_STORAGE_CONNECTION_STRING="tu_connection_string_de_azure"
   TABLE_NAME="ResultadosPL2"
   PORT=5000
   ```
4. Levanta el servidor en local para pruebas:
   ```bash
   node server.js
   ```
5. Para el despliegue en la nube, comprime la carpeta `azure-webapp` (excluyendo `node_modules`) y súbela a tu **Azure App Service** configurando las variables de entorno (`TABLE_NAME` y `AZURE_STORAGE_CONNECTION_STRING`) en la sección de configuración de la Web App en el Portal de Azure.

---

### 2. Configurar y Ejecutar el Cliente Scala
1. Asegúrate de descargar el Airline Dataset y ubicarlo en la ruta esperada de tu sistema.
2. Abre la carpeta `ProyectoScalaCloud/` en IntelliJ IDEA como proyecto de soporte Scala.
3. Abre el archivo `src/Main.scala`.
4. Configura el endpoint de tu API en Azure en la variable correspondiente en la lógica de envío HTTP:
   ```scala
   val endpointUrl = "https://tu-app-service.azurewebsites.net/api/resultados"
   ```
5. Compila y ejecuta el programa. Carga el CSV, selecciona la fase analítica (ej. Fase 03 - Reducción de retrasos) y, al terminar, confirma el envío de los resultados al Cloud pulsando la tecla `s`.

---

## 📈 Fases del Análisis Analítico Soportado
* **Fase 01 (Retraso en Salida):** Filtra vuelos que superen un umbral en minutos (valores positivos representan retraso, valores negativos adelanto).
* **Fase 02 (Retraso en Llegada):** Ejecuta la misma lógica de filtrado sobre las columnas de llegada.
* **Fase 03 (Reducción de Retraso):** Calcula de forma funcional el valor máximo o mínimo global de las columnas de retrasos de tiempo.
* **Fase 04 (Histograma de Aeropuertos):** Cuenta de forma funcional las ocurrencias de vuelos por aeropuerto de origen o destino y dibuja barras de texto proporcionales en la consola.
