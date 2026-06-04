# ProyectoScalaCloud

Proyecto IntelliJ IDEA con la version Scala modificada para integracion Cloud.

Contiene las mismas fases que `ProyectoScalaBase`, pero al finalizar una fase pregunta si se desea enviar el resultado al endpoint desplegado en Azure App Service.

Archivo principal:

```text
src/Main.scala
```

Endpoint configurado:

```text
https://pl2-dmbsl-web-2026-dte7a6b0a2ehebam.spaincentral-01.azurewebsites.net/api/resultados
```

Para ejecutarlo, abrir esta carpeta en IntelliJ IDEA y lanzar el `object Main`. Si el CSV no esta en el directorio de ejecucion con el nombre `Airline_dataset.csv`, introducir la ruta completa cuando el programa la pida.
