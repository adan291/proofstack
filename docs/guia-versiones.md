# Cómo preparar tu CV y portfolio con Proofstack

## Primer uso en Linux x86_64 y macOS Intel

Extrae el archivo tar.gz en una carpeta nueva. Abre una terminal en la carpeta Proofstack y ejecuta `./Demo.command` para probar Studio. Cada inicio conserva la copia en `~/Proofstack/demo/profile.yaml`. Para generar la web y el CV de ejemplo sin abrir Studio, usa `./proofstack build example.yaml --with-cv --project-pages --out demo`. Para editar tu propio perfil usa `./proofstack studio "/ruta/a/profile.yaml"`. Guarda tus datos fuera de la distribución para conservarlos al actualizar. Finaliza el servidor con Ctrl+C.

El paquete incluye Java. No está firmado ni notarizado. Si el sistema lo bloquea, puedes usar `java -jar proofstack.jar` con Java 25. Para Apple Silicon usa el JAR con Java 25 nativo.

## Primer uso en Windows

Descomprime el ZIP completo en una carpeta nueva. Conserva juntas las carpetas `app` y `runtime` y el ejecutable. En esta distribución Java va incluido. Para actualizar, descomprime la versión siguiente en otra carpeta.

- **Demo.cmd** abre Studio con una copia del perfil ficticio en `%USERPROFILE%\Proofstack\demo`. Puedes experimentar sin conectar cuentas. El ejemplo contiene datos de muestra que bloquean la publicación.
- **Abrir Studio.cmd** crea o retoma tu perfil en `%USERPROFILE%\Proofstack\mi-perfil`. Mantén abierta la consola durante la edición. Para terminar, usa Ctrl+C.
- **Proofstack.exe** permite usar los comandos desde PowerShell. En el repositorio puedes sustituir `.\Proofstack.exe` por `.\proofstack.cmd` y usar la ruta de tu perfil.

## Recorrido en Studio

1. Revisa tu perfil y selecciona los repositorios que representan tu trabajo. Completa los campos pendientes y guarda el perfil. Una sección sin datos se omite.
2. En **Diseño y versiones del CV**, elige Completo, Backend o Resumido. Duplica una versión antes de cambiarla. Usa las flechas o arrastra secciones. Selecciona empleos, prioriza proyectos y elige una evidencia relacionada con tu experiencia.
3. La vista del borrador se actualiza tras una pausa. Si aparece un error, conserva la última vista válida. Los enlaces superiores muestran el perfil guardado con las opciones predeterminadas. Los enlaces junto a la vista previa exportan la versión activa.
4. **Guardar .properties** conserva las preferencias de la variante en un archivo. Usa **Recuperar versión guardada** para abrirlo en otra sesión. Las versiones de la pestaña y el historial de deshacer no sustituyen ese archivo. El historial modifica las preferencias del CV. El botón Guardar del editor escribe el perfil.
5. Elige el tema del portfolio y, si quieres, fija hasta tres proyectos de portada. La selección de portada va en el ZIP. Para replicarla al publicar usa la variable PROOFSTACK_FEATURED con los ID separados por comas. Abre **Revisar contenido del CV** y **Revisar publicación**. Comprueba nombre, enlaces y datos de contacto. Revisa el texto de los proyectos privados antes de compartirlo.
6. Descarga Word, Markdown o **Web y CV (ZIP)**. Descomprime el ZIP y abre `index.html`. La web local enlaza el CV en HTML. Para obtener el PDF abre **Revisar PDF**, elige una o dos páginas como objetivo y comprueba el texto extraído de Word y del PDF. **Descargar PDF** guarda el mismo documento que acabas de revisar. Si falla la impresión automática usa **Imprimir / PDF** con tamaño A4 sin cabeceras ni pies del navegador.

Studio muestra imágenes de las primeras seis páginas y el texto de todas. Si superas el objetivo, reduce el número de proyectos o de viñetas y revisa de nuevo. El objetivo nunca recorta el CV. Cada aviso indica el formato y la línea del Markdown que conviene comprobar. La comparación conserva las tildes y tolera diferencias de puntuación y espacios. Puede haber diferencias legítimas de lectura entre formatos.

En el portfolio, abre **Tecnologías** y usa el selector de origen. Marca **Proyecto personal** en Studio solo cuando corresponda. En YAML equivale a `personal: true`. El origen de los repositorios importados queda sin especificar hasta que lo confirmes. Las habilidades sin una tecnología equivalente en un empleo o proyecto aparecen como declaraciones sin ejemplo vinculado. Los ejemplos se refieren al puesto o proyecto completo. Usa **Enlace a esta búsqueda** para compartir una selección en la web publicada.

El ZIP es una exportación local del borrador. Puede contener texto pendiente. El despliegue de Pages comprueba el perfil guardado por separado. Publicar requiere un repositorio propio.

## Trabajar con una candidatura

Abre **Comparar con una oferta**, pega el anuncio y pulsa **Comparar con el CV**. Para cada requisito aparece la fuente, una propuesta y la sección y línea del Markdown de la versión activa. Puedes cambiar la prioridad con el selector. Al pulsar **Priorizar** se coloca ese proyecto al principio de la selección de esta versión. **Deshacer** revierte la selección. **Descartar oferta** elimina la comparación y conserva los cambios que aceptaste.

La comparación es local y heurística. Reconoce expresiones como Spring Boot y GitHub Actions y equivalencias como K8s y Kubernetes. Distingue inglés, francés, español, alemán, italiano y portugués con niveles explícitos del A1 al C2, por ejemplo «inglés B2». No asigna un nivel a una descripción libre. Una mención en el perfil puede faltar en el CV final. «Con evidencia» significa que la acción o el resultado del perfil menciona el término. Comprueba personalmente la relación con el requisito.

En **Revisar contenido del CV** comprueba fechas, repeticiones, resultados y métricas. Para una cifra indica qué mediste, el periodo y dónde puedes comprobarla. Los consejos no bloquean la exportación. El asistente de redacción y traducción es opcional y requiere configurar un proveedor. Comprueba los textos propuestos antes de aplicarlos. Para contrastar perfiles guardados usa doctor con --compare y revisa los identificadores, las fechas y las tecnologías que cambian.

En **Diseño y versiones del CV** puedes **Recuperar texto de Word o Markdown**. Se admiten DOCX sin protección de hasta 650 kB y Markdown UTF-8 de hasta 100 kB. Selecciona solo el texto que te interesa y úsalo como titular o resumen. El lector procesa el cuerpo principal del DOCX y omite imágenes, encabezados, pies y estilos. Revisa las tablas y los saltos de línea. El contenido seleccionado queda en la versión activa, sin sustituir el perfil.

## Generar desde PowerShell

En la carpeta de la distribución portátil, con tu perfil ya creado, prueba estos comandos.

```powershell
$perfil = "$HOME\Proofstack\mi-perfil\profile.yaml"
.\Proofstack.exe cv $perfil --variant variants/brief.properties --out private-cv/breve --audit --pages 1
.\Proofstack.exe cv $perfil --variant variants/backend.properties --job oferta.txt --out private-cv/backend
.\Proofstack.exe build $perfil --with-cv --audit-cv --cv-variant variants/backend.properties --project-pages --theme minimal --hide-web phone --hide-cv phone --out site
.\Proofstack.exe doctor $perfil --site site
```

La revisión integrada funciona sin Python. Usa --audit para imprimir y comprobar los documentos y --show-text para mostrar también el contenido, incluidos los datos personales, en la consola. Con build --with-cv --audit-cv el portfolio enlaza el PDF público. Pages emplea ese mismo comando. Un aviso de contenido permite continuar. Un fallo de impresión detiene la publicación.

La opción `--pdf` utiliza Chrome, Chromium o Edge en ubicaciones habituales. Si no encuentra un navegador se conservan los otros formatos. El análisis de oferta requiere un fichero de texto en UTF-8. Las prioridades se infieren de encabezados y términos. Una mención no prueba competencia profesional. Revisa las fuentes de cada coincidencia.

### Formato de una variante

Archivo UTF-8, una propiedad por línea. Los ID deben existir en el perfil. Los datos se seleccionan al renderizar. Si usas `--focus` o `-p`, prevalecen sobre los valores del archivo.

```properties
sections=profile,experience,projects,skills,education,certifications,languages,other
focus=backend
projects=3
bullets=4
style=developer
link=GitHub
dates=iso
margin=14
font=Arial
accent=#15446f
density=compact
```

| Preferencia | Efecto |
|---|---|
| `sections` | Orden de las secciones visibles. Omitir una sección la oculta. |
| `jobs`, `pin`, `exclude` | ID de puestos incluidos, proyectos prioritarios en orden y proyectos excluidos. Separar por comas. |
| `evidence` | ID del resultado preferido. Solo se utiliza en puestos y proyectos que lo referencian. |
| `headline`, `summary` | Titular y resumen propios de la versión. Estos textos también son públicos si publicas el archivo. |
| `style` | developer, classic, minimal, modern, junior o executive. Son estilos sobre una estructura común. |
| `dates` | Formato original por defecto. Opciones year e iso. |
| `margin`, `density`, `font`, `accent` | De 10 a 25 mm, compact o relaxed, Arial, Georgia, Calibri o Verdana y color hexadecimal. Cambian el HTML y la impresión. Word conserva estilos nativos. |
| qr | Etiqueta de un enlace de contacto HTTPS de hasta 180 caracteres, por ejemplo GitHub. Solo se puede codificar un enlace visible. La URL también figura en texto. |
| photo | Imagen JPEG local codificada en base64. Studio recorta al centro y reduce a 256 por 256. La configuración descargada contiene la imagen. |

### Comprobar lectura y privacidad

Mantén el teléfono privado fuera del YAML. Usa `--phone` en la copia privada o la variable `PROOFSTACK_PHONE`. La variable afecta al comando `cv`. El comando `build` no la usa. Los campos que puedes omitir en cada destino con `--hide-web` y `--hide-cv` son `phone,email,location,links,message`. Si el comando cv recibe un teléfono privado y no indicas salida, lo envía a private-cv. Elige siempre una carpeta distinta de la pública si indicas --out.

En **Revisar publicación**, marca los campos que quieres ocultar en cada destino. El ZIP y la revisión PDF del borrador aplican los filtros locales. La pantalla indica las opciones equivalentes para build. En Pages usa PROOFSTACK_HIDE_WEB y PROOFSTACK_HIDE_CV con valores separados por comas. El teléfono se omite siempre en Pages y en la exportación del borrador. Los servicios de preguntas y MCP omiten el teléfono del perfil al cargarlo. Son servicios separados que debes configurar con un perfil apto para compartir.

Antes de añadir el YAML a Git, ejecuta doctor PERFIL --public. Pages ejecuta el mismo control. Detecta el campo de teléfono y algunos patrones de credenciales, incluso en comentarios. La exportación comprueba si el teléfono oculto se repite en otros textos del perfil. Revisa manualmente todas las menciones, fotos, metadatos y archivos de configuración. Una comprobación automática no puede determinar qué material tienes permiso para publicar ni identificar todos los datos sensibles. Nunca guardes datos privados en el repositorio.

En el repositorio, con Python 3.10+ y pypdf, ejecuta `python tools/audit_cv.py private-cv/breve --pages 1`. Usa `--show` para ver el texto extraído, que puede incluir datos personales. La herramienta compara los encabezados, fechas y contactos del PDF y DOCX con el Markdown de la misma generación. El límite de páginas genera un aviso. No predice decisiones de selección.

`doctor PERFIL --site CARPETA` revisa archivos, destinos y anclas locales. `--check-links` consulta las URL HTTPS del perfil mediante HEAD, sin seguir redirecciones. 404 y 410 se consideran errores. Redirecciones, límites de peticiones y fallos de red requieren revisión. `--compare OTRO_PERFIL` contrasta ID, fechas, tecnologías y referencias en los dos idiomas.

## Fichas técnicas

En **Proyectos** abre **Ficha técnica pública**. Indica el tipo de proyecto, el estado, la autoría, tu aportación y una decisión técnica. Para un trabajo de empresa puedes omitir los enlaces al código. Usa datos inventados en los ejemplos y proporciona solicitud y respuesta juntas. El contenido se muestra como texto. Añade la especificación OpenAPI como enlace HTTPS y el diagrama como imagen con descripción. Para cada captura o vídeo revisa la autorización de publicación.

Ejemplo de un campo dentro de un proyecto del YAML

~~~yaml
showcase:
  status: En mantenimiento
  kind: Servicio de facturación
  authorship: Equipo de cuatro personas
  contribution: Implementé la deduplicación de facturas
  decision: Usamos claves de idempotencia para evitar duplicados en los reintentos
  request: GET /facturas/demo
  response: '{"estado":"emitida"}'
~~~

## GitHub y publicación

En **Analizar un proyecto de GitHub** selecciona un enlace de repositorio del borrador y pulsa **Analizar repositorio**. Studio consulta GitHub solo al pedirlo. Puedes abrir el enlace a la revisión exacta y comprobar los archivos que respaldan las sugerencias. Los lenguajes, la página de inicio y la última versión proceden de los metadatos de GitHub y pueden cambiar independientemente de esa revisión. El informe no modifica tu perfil.

La lectura busca manifiestos en la raíz y en módulos internos, pruebas, documentación, capturas, Docker, licencia y flujos de CI. Lee hasta seis archivos de texto de 160 000 bytes cada uno. El límite por respuesta es de 4 MiB. Si GitHub recorta el listado o se alcanza el límite de archivos, el informe indica que es parcial. Cada inspección tiene un presupuesto de 45 segundos y hasta once consultas, con un reintento por consulta ante fallos temporales 502, 503 o 504 sin indicación de espera. Studio reutiliza hasta 24 revisiones en memoria y vuelve a comprobar la visibilidad y la revisión antes de hacerlo. Cierra Studio para vaciar la caché.

En **Diseño y versiones del CV**, abre **Sugerencias para la portada**. El área preferente, las acciones y resultados de las evidencias del perfil tienen más peso que la presencia de documentación o una demo. Una referencia al README del repositorio analizado también cuenta como documentación. **Añadir a portada** conserva los puestos ya elegidos y actualiza la vista web y el ZIP. La selección de portada es independiente de los proyectos del CV.

- `import github USUARIO --profile PERFIL --out borrador.yaml --analyze repo1,repo2` inspecciona únicamente los repositorios públicos seleccionados después de listarlos. Respeta las exclusiones. Consulta lenguajes y lee archivos pequeños de una revisión concreta. Al importar un proyecto nuevo puede incorporar lenguajes y usar un extracto del README si falta la descripción. Una coincidencia en un manifiesto se muestra para revisión. No ejecuta el proyecto ni acredita autoría o pruebas superadas.
- `review-github PERFIL --out revision` crea un directorio nuevo. En la primera ejecución guarda una referencia de los proyectos que se pueden asociar por URL. Tras revisarla, guarda `github-baseline.tsv` junto al perfil. La siguiente ejecución propone un YAML solo si cambian los datos. Revisa ambos archivos antes de incorporarlos. Conservar ambos permite reconocer cambios de nombre por ID y mantener la descripción editada en caso de conflicto. El fichero de referencia incluye metadatos públicos de GitHub.
- Para asociar un enlace antiguo tras un cambio de nombre, comprueba el identificador de GitHub en el informe y añade --associate ID_LOCAL=ID_GITHUB a review-github. Requiere un único enlace anterior al repositorio, sin otra asociación. Solo propone el cambio en la carpeta de revisión. Comprueba el YAML y el TSV antes de aceptarlos.
- En GitHub Actions, configura `PROOFSTACK_PROFILE` y selecciona GitHub Actions como origen de Pages. Puedes indicar `PROOFSTACK_THEME`, `PROOFSTACK_CV_VARIANT` y `PROOFSTACK_MEDIA`. Las dos últimas son rutas del repositorio. Usa ID comunes a ambos idiomas. Para un dominio propio, configura también el dominio en Pages, sus registros DNS y `PROOFSTACK_SITE_URL` con la URL pública. Revisa el enlace final y el PDF en ambos idiomas.
### Sincronización semanal

El flujo Sync profile revisa tus repositorios públicos cada lunes a las 06:17 UTC. Usa la variable de repositorio PROOFSTACK_PROFILE con la ruta del perfil, por ejemplo profiles/adan/profile.yaml. Si usas PROOFSTACK_REVIEW_GITHUB=true también compara nombres, URL y descripciones con la referencia aceptada. El perfil original y la publicación no se modifican automáticamente.

1. Para trabajar sin dar permisos de escritura al proceso de importación, configura PROOFSTACK_SYNC_MODE=artifact. En Actions → Sync profile → Run workflow puedes ejecutar el mismo proceso de forma manual. La casilla de prueba está activada por defecto.
2. Si hay cambios, descarga profile-review desde la ejecución. Se conserva 14 días. Contiene el resumen, el perfil propuesto, las diferencias y, si corresponde, github-baseline.tsv. Revisa los datos antes de compartirlos. En un repositorio público, trata estos archivos como públicos.
3. En una copia limpia de la revisión indicada en review.md, comprueba el parche con git apply --check RUTA/changes.patch y aplícalo con git apply RUTA/changes.patch. Si tu perfil cambió, vuelve a generar el borrador. Completa los TODO, elimina los proyectos que no quieras incluir, actualiza github-ignore.txt y revisa la traducción. Conserva la referencia junto al perfil para detectar cambios futuros. Ejecuta doctor con --public antes de publicar.
4. Si prefieres PR automáticas, quita PROOFSTACK_SYNC_MODE y habilita la creación y aprobación de PR en los permisos de Actions del repositorio. Ese ajuste concede ambas capacidades. El flujo solo crea propuestas. No sobrescribe revisiones abiertas. Para pedir una PR en una ejecución manual desmarca la casilla de prueba. La tarea trimestral de LinkedIn es independiente.

## Contrato de temas y recursos

Los temas architecture, minimal, bento, corporate, terminal y showcase comparten el HTML semántico y las variables de color, espaciado y tipografía. La opción --featured permite indicar de uno a tres ID separados por comas. El catálogo seguirá mostrando los demás proyectos. El tema se elige con `--theme`. Para añadir uno en el código, registra el nombre en `ArchitectureThemeRenderer.Theme`, crea su CSS en `themes/architecture` y añade la opción a Studio. Usa variables para mantener el contraste en claro y oscuro. Conserva las anclas, el teclado y el movimiento reducido. La prueba `BuildWithCvTest` recorre los temas declarados. Comprueba además los tamaños móviles y las fichas sin JavaScript.

Para una galería, usa `build ... --project-pages --media galeria`. Crea `galeria/gallery.tsv` con una fila por archivo y tres campos separados por tabuladores reales.

```text
billing-events	diagrama.png	Flujo del evento desde la API hasta el consumidor
billing-events	demo.mp4	Demostración de la consulta de facturas
```

Guarda junto al manifiesto solo archivos autorizados. Se admiten png, jpg, webp, gif, mp4 y webm con nombres simples y hasta 32 MiB en total. Elimina datos internos y revisa metadatos. Los diagramas pueden ser capturas estáticas. Enlaces a OpenAPI, documentación y demos se añaden a los enlaces del proyecto.

### Desde el asistente hasta tu propio dominio

El comando setup abre el asistente. En el paso de publicación, **Elegir diseño y revisar publicación** lleva directamente a los controles de Studio. Exporta la versión y comprueba el ZIP antes de publicar. Las selecciones de la sesión no cambian por sí solas la configuración del repositorio. Usa las variables de Pages indicadas arriba para reproducirlas.

Para un dominio propio, registra el nombre en la configuración de Pages de tu repositorio. En el proveedor de DNS crea los registros que indique GitHub para el dominio o subdominio elegido. Verifica la propiedad del dominio, espera la validación del certificado, activa HTTPS y establece PROOFSTACK_SITE_URL con el prefijo público real. Al publicar comprueba la portada, las fichas, los enlaces entre idiomas y ambos PDF. Conserva una copia del perfil y de las versiones fuera de la carpeta de instalación.

## Generar el paquete desde código

En Windows, con JDK 25 y Maven, ejecuta `mvn -Pe2e verify` y después `.\tools\package-windows.ps1`. El script prepara una imagen autocontenida con jpackage y comprueba la generación de ejemplo sin Java externo. Usa `-Destination` para elegir otra carpeta si ya hay una imagen anterior. Es una distribución portátil sin firmar.
