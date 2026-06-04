const path = require("path");
const crypto = require("crypto");
const express = require("express");
const { TableClient } = require("@azure/data-tables");

const app = express();
const port = process.env.PORT || 8080;
const tableName = process.env.TABLE_NAME || "ResultadosPL2";
const connectionString = process.env.AZURE_STORAGE_CONNECTION_STRING;

app.use(express.json({ limit: "1mb" }));
app.use(express.static(path.join(__dirname, "public")));

function tableClient() {
  if (!connectionString) {
    throw new Error("Falta AZURE_STORAGE_CONNECTION_STRING en variables de entorno.");
  }
  return TableClient.fromConnectionString(connectionString, tableName);
}

function cleanText(value, fallback = "") {
  if (value === undefined || value === null) {
    return fallback;
  }
  return String(value).trim();
}

function limitText(value, maxChars) {
  const text = cleanText(value);
  if (text.length <= maxChars) {
    return text;
  }
  return text.slice(0, maxChars - 32) + "\n[Resultado recortado para almacenamiento]";
}

function safeNumber(value) {
  const parsed = Number(value);
  if (Number.isFinite(parsed)) {
    return parsed;
  }
  return 0;
}

function makeRowKey(fecha) {
  const cleanDate = cleanText(fecha, new Date().toISOString()).replace(/[^0-9A-Za-z]/g, "");
  return `${cleanDate}-${crypto.randomUUID()}`;
}

function toPublicResult(entity) {
  return {
    id: entity.rowKey,
    fecha: entity.fecha || "",
    usuario: entity.usuario || "",
    fase: entity.fase || "",
    opciones: entity.opciones || "",
    resumen: entity.resumen || "",
    resultado: entity.resultado || "",
    total: safeNumber(entity.total)
  };
}
//Comprobar que todo esta bien, que hay tabla y tiene acceso
app.get("/api/health", (req, res) => {
  res.json({
    ok: true,
    tableName,
    storageConfigured: Boolean(connectionString)
  });
});

//Ruta cuando pulsas actualizar
//Va a la tabla y obtiene todos los registros de azure y se los pasa (app.json)
app.get("/api/resultados", async (req, res) => {
  try {
    const client = tableClient();
    const results = [];
    const entities = client.listEntities({
      queryOptions: { filter: "PartitionKey eq 'PL2'" }
    });

    for await (const entity of entities) {
      results.push(toPublicResult(entity));
    }

    results.sort((left, right) => cleanText(right.fecha).localeCompare(cleanText(left.fecha)));
    res.json(results);
  } catch (error) {
    console.error(error);
    res.status(500).json({ error: "No se pudieron recuperar los resultados." });
  }
});

//Ruta que escucha cuando enviamos desde Scala
//Descompone los datos del json
//Genera nueva row key y se lo envia a azure
app.post("/api/resultados", async (req, res) => {
  try {
    const body = req.body || {};
    const fecha = cleanText(body.fecha, new Date().toISOString());
    const usuario = cleanText(body.usuario);
    const fase = cleanText(body.fase);
    const opciones = cleanText(body.opciones);
    const resumen = cleanText(body.resumen);
    const resultado = limitText(body.resultado, 30000);
    const total = safeNumber(body.total);

    if (!usuario || !fase) {
      res.status(400).json({ error: "usuario y fase son obligatorios." });
      return;
    }

    const client = tableClient();
    const entity = {
      partitionKey: "PL2",
      rowKey: makeRowKey(fecha),
      fecha,
      usuario,
      fase,
      opciones,
      resumen,
      resultado,
      total
    };

    await client.createEntity(entity);
    res.status(201).json({ ok: true, id: entity.rowKey });
  } catch (error) {
    console.error(error);
    res.status(500).json({ error: "No se pudo guardar el resultado." });
  }
});

app.get("*", (req, res) => {
  res.sendFile(path.join(__dirname, "public", "index.html"));
});

app.listen(port, () => {
  console.log(`PL2 Cloud Web App escuchando en puerto ${port}`);
});
