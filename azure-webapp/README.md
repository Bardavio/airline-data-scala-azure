# PL2 Cloud Web App

Aplicacion Node.js para Azure App Service. Incluye:

- `POST /api/resultados`: recibe resultados desde Scala y los guarda en Azure Table Storage.
- `GET /api/resultados`: devuelve resultados ordenados por fecha.
- `/`: visor web publico con tabla, filtro y detalle del resultado.

## Variables de entorno en Azure

Configurar en la Web App:

```text
TABLE_NAME=ResultadosPL2
AZURE_STORAGE_CONNECTION_STRING=<cadena de conexion del Storage Account>
SCM_DO_BUILD_DURING_DEPLOYMENT=true
ENABLE_ORYX_BUILD=true
```

La cadena de conexion no debe guardarse en el codigo ni en la memoria.

## Despliegue

El paquete generado es:

```text
C:\Users\Dmbsl\IdeaProjects\PL2\pl2-cloud-webapp.zip
```

Para desplegarlo desde Azure Portal:

1. Abrir la Web App `pl2-dmbsl-web-2026`.
2. Entrar en `Herramientas de desarrollo` > `Herramientas avanzadas`.
3. Pulsar `Ir`.
4. En Kudu, abrir `Tools` > `Zip Push Deploy`.
5. Subir `pl2-cloud-webapp.zip`.
6. Probar `https://pl2-dmbsl-web-2026-dte7a6b0a2ehebam.spaincentral-01.azurewebsites.net/api/health`.

## Nota de region

La suscripcion Azure for Students tenia la directiva `Allowed resource deployment regions`.
`polandcentral` no estaba permitido; las regiones permitidas eran `germanywestcentral`,
`switzerlandnorth`, `austriaeast`, `swedencentral` y `spaincentral`. Por eso el despliegue
se hizo en `spaincentral`.
