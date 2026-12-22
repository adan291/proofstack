# Proofstack · Plan de evolución del CV y el portfolio de GitHub

Revisión del commit `c0906f6` · 21 de diciembre de 2026 · Propuesta para las fases 9 a 16, después del [roadmap actual](../README.md#roadmap).

**Objetivo.** Que cualquier persona pueda seleccionar sus proyectos de GitHub, explicar su aportación y obtener dos resultados coherentes desde Studio o la CLI. Un CV adaptado al puesto y una web estática que permita comprobar las afirmaciones más importantes. El flujo básico debe funcionar sin IA y, después de importar, sin conexión.

**Primera entrega útil.** Un perfil genera un CV backend de dos páginas y otro resumido, con selecciones distintas, junto con una portada que muestra trabajo relevante en la primera pantalla. El usuario ve qué se va a publicar y mantiene sus datos privados fuera del repositorio. Conservar el diseño actual como opción compatible.

## Seguimiento de implementación · 23 de diciembre de 2026

[Guía de uso y comandos](guia-versiones.md) · [Especificación](specs/proofstack-cv-portfolio/requirements.md)

Se conserva el diagnóstico de partida debajo. Las 30 tareas de implementación tienen cobertura funcional local. Las 12 últimas se detallan en la [guía de uso](guia-versiones.md). Las casillas se refieren al código y a las comprobaciones locales. Se validaron la cuenta real de GitHub y el despliegue en Pages. Quedan las pruebas con cinco personas y en equipos limpios.

| Fase | Entregado y comprobado localmente | Pendiente |
|---|---|---|
| 9 | Filtros para web y CV por separado, salida privada, control del YAML antes de publicar, validación de enlaces y exclusión del teléfono en índices de preguntas y MCP. | Los controles detectan patrones conocidos. Hay que revisar texto libre, permisos, imágenes y metadatos. |
| 10 | Versiones, selección por ID, orden, historial, importación de preferencias, comparación, vista de borrador y ZIP. | El historial es de la pestaña. La copia duradera es el archivo de variante. |
| 11 | Destacados configurables, índice con fuentes y proyectos personales, filtros por origen y búsquedas compartibles. | El autor identifica los proyectos personales. La aparición de una tecnología en un proyecto no atribuye su uso a una persona concreta. |
| 12 | Seis estilos, foto opcional y QR del contacto. Vista paginada, avisos de extensión, texto de PDF y Word contrastado con Markdown. Prueba de márgenes y páginas vacías en seis estilos. | Word usa estilos nativos. La auditoría tolera cambios de puntuación y no certifica compatibilidad con ATS externos. |
| 13 | Análisis bajo demanda, revisión fija, caché temporal, lectura acotada de módulos y manifiestos, última versión, sugerencias de portada, ficha manual de autoría y asociación explícita de enlaces antiguos por ID. | Se probaron un servidor simulado y el repositorio real de Proofstack. No se deduce autoría de los commits. |
| 14 | Fichas públicas con decisiones técnicas y ejemplos de API, enlaces a OpenAPI, diagramas, GIF desplegable y vídeo local. Seis temas con estilos comunes, color automático, claro y oscuro. Pruebas de contraste, teclado, ampliación y anchura. | La galería se configura mediante manifiesto local. Las comprobaciones automáticas no sustituyen una auditoría manual de accesibilidad y derechos de publicación. |
| 15 | Comparación con la oferta en Studio y CLI, requisitos compuestos, equivalencias y nivel por idioma, prioridades editables, sugerencias con fuente y línea, avisos editoriales y comparación de hechos por idioma. Importación de texto revisable de DOCX y Markdown. | La importación ayuda a componer titular y resumen. No reconstruye la trayectoria. Matching heurístico y comparación estructural, sin evaluación semántica general. |
| 16 | El asistente conduce a diseño, privacidad y descarga. ZIP portátil de Windows con lanzadores, demostración, guía y contrato de temas. Prueba sin Java externo. | Firmado, actualización en equipos limpios, otros sistemas operativos y prueba cronometrada con cinco personas. |

**Validaciones locales y en GitHub**

- Maven con el perfil e2e ejecutó 487 pruebas ordinarias y 65 de navegador. Las 552 pasaron sin omisiones.
- El ejecutable portátil compiló el portfolio de 42 archivos en dos idiomas. Ambos perfiles pasaron doctor con --public y los enlaces locales pasaron la revisión. Los dos ZIP superaron la lectura íntegra.
- Se revisaron las siete páginas de los cuatro documentos. Una página en la variante breve y dos en las variantes backend ES, backend EN y backend ES con QR. El QR se decodificó desde el PDF rasterizado y coincide con el enlace GitHub del perfil.
- La oferta de prueba pide Java, Spring Boot, inglés B2, Kafka y Kubernetes. El perfil declara inglés B1. El informe distingue ese nivel de los requisitos sin mención y conserva el CV sin añadir competencias.
- La importación pública de Proofstack añadió un proyecto a un perfil de prueba. La segunda ejecución sobre la revisión 58cf02f dejó el YAML idéntico. La revisión de 11 asociaciones no propuso cambios al repetirse. El análisis del repositorio fue parcial por el límite de lectura de manifiestos.
- El [despliegue en Pages](https://github.com/adan291/proofstack/actions/runs/51200137596) publicó 46 archivos con HTTP 200. Los 42 archivos distintos de PDF y capturas coincidieron byte por byte con el ensayo local. Se validaron texto y extensión de los dos PDF descargados.

Los resultados históricos de las secciones siguientes describen el punto de partida.

## 1. Qué existía antes de esta implementación

| Capacidad | Implementación comprobada | Siguiente incremento |
|---|---|---|
| Datos | [Dominio](../proofstack-core/src/main/java/dev/proofstack/core/domain), [esquema](../schema/profile.schema.json) y adaptador YAML. Experiencias y proyectos referencian evidencias por ID. Los proyectos tienen áreas, notas por área y destacado. Una habilidad tiene nombre y área. | Variantes por referencia, visibilidad por destino, autoría y procedencia por dato. Derivar el índice de tecnologías de los datos existentes. |
| Inicio y edición | [Studio](../adapters/proofstack-in-studio/src/main/resources/studio) y `setup` local. Formulario desde el esquema, asistente, selección de repositorios, LinkedIn, avisos, borrador en la pestaña, copia de seguridad y combinación de cambios concurrentes. | La vista previa muestra lo guardado. Añadir borrador en vivo, deshacer, historial local, comparación y exportación en el editor. |
| CV | [CvBuilder, CvOptions y salidas](../adapters/proofstack-out-cv/src/main/java/dev/proofstack/adapter/out/cv) generan Markdown, HTML con CSS y DOCX. El modelo común distingue otra experiencia. `--focus`, `-p`, `--job` y `--phone` ya existen. Se eligen cinco proyectos por defecto, el primer enlace y el primer resultado utilizable de cada uno. | Permitir decidir secciones, logros, resultados, enlaces y extensión por variante. El orden hoy está fijado en cada formato. |
| PDF y ATS | [Plantilla imprimible](../adapters/proofstack-out-cv/src/main/resources/cv) A4. [Pages](../.github/workflows/pages.yml) imprime con Chrome y comprueba que existe el PDF. Localmente se imprime desde el navegador. DOCX usa estructura nativa. | Unificar la exportación local y en CI, comprobar contenido, lectura y paginación. Las habilidades usan una cuadrícula y los idiomas dos columnas en HTML. Verificar el orden extraído antes de declarar compatibilidad. |
| Oferta y redacción | `JobOffer` y `JobFit` normalizan palabras y buscan coincidencias en todo el perfil. `CvBuilder` reordena habilidades y proyectos. [Asistente de Studio](../adapters/proofstack-in-studio/src/main/resources/studio/assist.js) ofrece edición, adaptación y traducción con proveedor opcional. | Comparar requisitos con pruebas y con el CV efectivamente enviado. Permitir cambiar titular, resumen y viñetas con aprobación, sin sobrescribir el perfil. |
| GitHub | [GitHubProjectSource](../adapters/proofstack-in-github/src/main/java/dev/proofstack/adapter/in/github/GitHubProjectSource.java) pagina repos públicos, importa descripción, lenguaje principal, temas y enlaces. Omite archivados y deshabilitados, permite incluir forks. Lista de exclusión y [PR semanal](../.github/workflows/sync.yml). | [ProjectMergeService](../proofstack-core/src/main/java/dev/proofstack/core/application/ProjectMergeService.java) omite coincidencias por ID o URL. Faltan actualización revisable, lectura de ficheros, atribución y clasificación. |
| Portfolio | [Architecture](../adapters/proofstack-out-web/src/main/resources/themes/architecture) ya ofrece cabecera, CV, destacados, mapa por áreas, detalles, evidencias, trayectoria, idiomas y contacto. Diseño oscuro adaptable, movimiento reducido, navegación y asistente opcional. | Portada compacta, catálogo filtrable, URL estable por proyecto, multimedia, exploración por tecnología y más temas. |
| Publicación | [Pages](../.github/workflows/pages.yml) ejecuta `doctor`, genera ES y EN si hay perfil alternativo, enlaces entre idiomas, URL canónica e imagen social. [Release](../.github/workflows/release.yml) entrega JAR y sumas de comprobación. | Revisar el conjunto exacto de archivos públicos, detectar traducciones desactualizadas, verificar enlaces y facilitar instalación sin Java previo. |

## 2. Resultados de la revisión

Pruebas locales en Windows, JDK 25 y Maven sin conexión. Se recompiló el proyecto porque el JAR preexistente era anterior al código. Los resultados siguientes proceden de la compilación nueva.

| Comprobación | Resultado y consecuencia |
|---|---|
| `mvn -o -B -ntp verify` | El entorno restringido denegó renombrados temporales. Con permisos normales falló `ContentCommandsTest.unavailableProviderIsEnvironmentErrorWithoutFakeContent` en la línea 120. Esperaba código 2 y obtuvo 0. Con `-DargLine=-Duser.home=<directorio vacío>` pasaron **467 pruebas de 11 módulos**. El test fija un puerto cerrado pero permite cargar preferencias de Studio. Aislar el proveedor en el propio test y verificar la causa. |
| Perfil Maven `e2e` de la CLI | **51 pruebas de Studio en Chrome aprobadas**, incluidas accesibilidad, edición, asistente, importación y vista previa. Esto no cubre todos los tamaños del portfolio publicado ni la lectura del PDF por un ATS. |
| `doctor` | Los perfiles ES y EN del autor pasan. El ejemplo devuelve 1 por datos de muestra, como prevé CI. Hace falta un perfil ficticio publicable separado para pruebas de extremo a extremo. |
| `build profiles/adan/profile.yaml --with-cv` | Siete archivos. «Descargar CV» abre HTML en local. Pages sustituye el destino por PDF. La portada a 1060 × 880 muestra el título de destacados al borde inferior y ninguna ficha. Hay seis destacados. Probar resumen breve, primera ficha y acceso directo a experiencia. |
| Impresión local con Chrome | Dos páginas A4. La primera acaba en otra experiencia y los cinco proyectos empiezan en la segunda. El cuello de botella actual es la prioridad del contenido. El PDF privado anterior en `dist` difiere del perfil actual. |
| Oferta sintética con `cv --job oferta.txt -p 2` | Con «Java Spring Boot MongoDB API REST JWT Docker Kubernetes Kafka English B2» eligió plataforma de eventos y GES. Solo avisó de B2 como término ausente. Kafka y Kubernetes aparecen una vez y la heurística los omite. Es un caso reproducible para mejorar la detección. |

No se publicó nada ni se probaron importaciones con cuentas reales. Se inspeccionaron los flujos de GitHub Actions en código. La vista de portada se comprobó en un tamaño de escritorio. La extracción completa y la matriz móvil forman parte del trabajo pendiente.

## 3. Orden de ejecución

| Fase | Entrega | Depende de | Esfuerzo relativo |
|---|---|---|---|
| 9 | Base verificable y publicación segura | Actual | Medio |
| 10 | Variantes de CV y selección desde Studio | 9 | Alto |
| 11 | Portfolio compacto y navegación por evidencia | 9 | Medio |
| 12 | Plantillas, PDF y auditoría de documentos | 10 | Alto |
| 13 | GitHub enriquecido y sincronización revisable | 9, integrar con 11 | Alto |
| 14 | Fichas, multimedia y temas web | 11, datos de 13 opcionales | Alto |
| 15 | Adaptación a ofertas, calidad e idiomas | 10 y 12, aprovechar 13 | Medio-alto |
| 16 | Distribución, incorporación y extensiones | 10 a 14 | Medio-alto |

Con una persona empezaría por 9 → 10 → 11 y publicaría esa mejora antes de ampliar el catálogo visual. Después seguiría 12 → 13 → 14 → 15 → 16. Con dos personas, 10 y 11 pueden avanzar en paralelo, igual que 12 y 13. El esfuerzo incluye pruebas y documentación. Las fechas dependen de la dedicación y de los sistemas operativos elegidos.

### Fase 9 · Proteger la publicación y estabilizar las pruebas

- [x] Aislar `PROOFSTACK_HOME` en las pruebas de generación, seleccionar el proveedor explícitamente en la de puerto cerrado y probar aparte la precedencia de configuración. Añadir perfiles ficticios corto, extenso, bilingüe y sin GitHub. Conservar el ejemplo que debe fallar.
- [x] Definir los destinos web, CV público y CV privado. Filtrar antes de construir vistas, índices de búsqueda, preguntas, imágenes sociales y documentos. Mantener el teléfono privado actual. Guardar valores sensibles fuera de Git y aplicar las preferencias locales solo a la copia privada. Ocultar un campo en HTML no lo elimina del YAML versionado.
- [x] Separar directorios de exportación privada y publicación. Pages sube actualmente todo `dist` del runner. Construir en una carpeta pública limpia y mostrar en Studio «Revisar publicación» con datos, idiomas, enlaces, archivos y diferencias. Verificar también el perfil que se va a subir a Git.
- [x] Implementar el pendiente `doctor --check-links`. Resolver rutas y anclas locales, distinguir enlaces rotos de respuestas de red inciertas y hacer opcional el sondeo externo. Validar enlaces por idioma y rutas bajo subdirectorio.

**Cierre.** La suite pasa con y sin configuración local. Un valor privado ficticio no aparece en los archivos públicos, XML interno de DOCX, texto del PDF, vista social ni índice público. En una segunda compilación no reaparecen archivos de la primera. Ningún enlace local queda roto.

### Fase 10 · Un perfil, varias versiones del CV

- [x] Añadir configuración opcional de variantes separada de los hechos del perfil. Resolver por ID experiencias, proyectos y evidencias. Mantener valores actuales sin configuración. Precedencia propuesta de menor a mayor prioridad, valores por defecto, variante y opciones CLI explícitas. La política de privacidad siempre prevalece.
- [x] Extender `CvOptions` y `CvBuilder` con secciones ordenables y ocultables, elementos fijados o excluidos, límite de viñetas, resultado destacado y enlace preferido. Generar primero un documento ordenado común que consuman HTML, Markdown y Word. Avisar de referencias obsoletas.
- [x] En Studio, crear, duplicar, renombrar y comparar versiones. Reordenar con arrastre y teclado, editar titular y resumen por variante, previsualizar borrador válido sin guardar, conservar la última vista válida ante errores, añadir deshacer, rehacer y restauración local.
- [x] Probar con dos variantes. Backend abre con experiencia técnica y sube la plataforma de eventos a Serbatic, con GES y Proofstack como proyectos. Resumida limita las viñetas y relega empleos secundarios. Mantener lo anterior como opciones del usuario.

**Cierre.** Cambiar una fecha una vez actualiza las dos versiones. Seleccionar otro proyecto modifica solo la variante activa. Los tres formatos mantienen el orden acordado. Studio y CLI generan contenido equivalente. Un perfil antiguo sigue funcionando sin migración manual.

### Fase 11 · Mostrar proyectos y experiencia en la primera pantalla

- [x] Separar la entradilla web del resumen completo. Situar cargo, especialidad, ubicación, contacto, CV y primer proyecto antes del mapa. Cambiar la etiqueta a «Ver CV» si se abre HTML y «Descargar PDF» si existe ese archivo.
- [x] Permitir fijar y ordenar dos o tres destacados sin perder el resto del catálogo. Mostrar aportación, resultado, stack y enlaces. Ofrecer un recorrido breve por experiencia y otro técnico por evidencias dentro de la misma web.
- [x] Derivar un índice de tecnologías de `Experience.technologies`, `Project.techStack` y `evidenceIds`. Normalizar alias revisables y diferenciar empleo, proyecto personal y mención sin respaldo. Incluir filtros, búsqueda y enlaces compartibles que funcionen al recargar.

**Cierre.** A 1060 × 880 se ve al menos el título y aportación del primer proyecto sin desplazarse. A 390 px de ancho se accede al CV y a proyectos sin desbordamiento. «Spring Boot» lleva a una experiencia y un proyecto con sus fuentes. La navegación esencial funciona sin JavaScript y con teclado.

### Fase 12 · Exportación fiable y plantillas de CV

- [x] Reutilizar la impresión de Pages desde un comando local y Studio, con detección de Chrome o Chromium, opción de impresión manual y aviso si falta el navegador. La compilación HTML y DOCX debe seguir funcionando por separado.
- [x] Empezar por Classic, lineal y orientada a lectura automática, y Developer, centrada en evidencias. Después añadir Modern, Minimal, Junior y Executive como configuraciones de estilo y contenido cuando sea posible. Parametrizar color, tipografía local, márgenes, densidad y fechas. Foto y QR opcionales en variantes visuales, con URL en texto.
- [x] Vista paginada de una o dos páginas con aviso de exceso y sugerencias de recorte. Evitar títulos aislados, bloques partidos y texto demasiado pequeño. Nunca ocultar contenido sin confirmación. Mostrar qué opciones admite Word y cuáles son exclusivas de HTML o PDF.
- [x] Extraer texto del PDF y DOCX finales y contrastarlo con el modelo esperado. Comprobar nombre, contacto autorizado, fechas, asociación puesto-empresa, tildes, enlaces, idiomas y orden. Añadir «Así se lee tu CV» y regresión visual. Informar por comprobación, sin porcentaje ATS universal.

**Cierre.** Perfiles corto, largo y bilingüe pasan pruebas de contenido en los formatos aplicables. Una versión que excede el objetivo avisa y conserva el contenido. Un fallo de extracción identifica el campo y el documento. El PDF de Pages y el local se comparan con el mismo navegador y fuentes.

### Fase 13 · Descubrir y actualizar proyectos de GitHub

- [x] Separar listado rápido y análisis bajo demanda. Leer solo repositorios seleccionados. Capturar ID estable de GitHub, URL, revisión y procedencia de cada propuesta. Reconocer renombrados y migrar asociaciones antiguas con confirmación.
- [x] Primera iteración con README, lenguajes y manifiestos Maven, Gradle y npm. Segunda con pruebas, CI, Docker, documentación, licencia, releases, demos y capturas. Leer ficheros como datos sin ejecutar el repositorio. Limitar tamaño, peticiones y tiempo. Reutilizar respuestas mediante caché y permitir reintentos.
- [x] Clasificar estado, tipo, contribución y autoría con edición manual. Mostrar la prueba de cada sugerencia. Una dependencia declarada no demuestra dominio y un fichero de pruebas no demuestra que la suite pase. Para proyectos de empresa permitir fichas sin código público.
- [x] Proponer destacados por especialidad, aportación personal, resultados, documentación y demo. Explicar la recomendación y respetar los proyectos fijados. Evitar que popularidad o volumen de commits determinen la calidad.
- [x] Ampliar la sincronización semanal. Comparar última importación, estado local y nueva revisión, campo por campo. No reutilizar la combinación de Studio sin comprobar la identidad de cada proyecto. Mantener cambios humanos y resolver conflictos en Studio o PR. No retirar automáticamente repos desaparecidos.

**Cierre.** Con respuestas simuladas, una segunda importación idéntica no genera cambios ni PR. Un cambio de nombre conserva las evidencias. Un README modificado no pisa la descripción editada. Se cubren archivados, forks, repos ignorados, límite de peticiones, repositorios sin README y URL compartida por dos proyectos.

### Fase 14 · Fichas de proyecto y catálogo de temas

- [x] Generar una página estática por ID con problema, contribución propia, solución, resultados, aprendizajes, código, demo, documentación y proyectos relacionados. Mantener enlaces anteriores y añadir metadatos sociales específicos.
- [x] Admitir capturas locales con texto alternativo, galería, vídeo o GIF opcional con control de reproducción. Para backend, ofrecer diagramas, decisiones, especificaciones OpenAPI y ejemplos revisados de solicitudes y respuestas. Excluir secretos y material sin autorización.
- [x] Extraer componentes y variables comunes de Architecture. Probar el contrato con Minimal antes de añadir Bento, Showcase, Corporate y Terminal. Selector claro, oscuro y automático, movimiento reducido, contraste y navegación por teclado. Permitir cambiar tema sin tocar el perfil.

**Cierre.** Los dos primeros temas muestran los mismos hechos en ES y EN. Cada proyecto se puede abrir directamente bajo una ruta de GitHub Pages. Probar 390, 768 y 1440 px, ampliación, teclado, enlaces, ausencia de imágenes y carga sin servicios externos.

### Fase 15 · Mejorar el contenido y adaptar candidaturas

- [x] Extender `JobFit` con requisitos obligatorios y deseables revisables, expresiones compuestas, equivalencias, idiomas y contexto. Distinguir «demostrado», «mencionado», «sin evidencia» y «no incluido en esta versión». No inferir años desde la fecha de creación de un repositorio.
- [x] Mostrar una tabla requisito → fuente → propuesta → ubicación en el CV final. Recuperar el caso Kafka, Kubernetes y B2. Preguntar por experiencia ausente y dejar al usuario aceptar cada cambio. No transformar ausencias en afirmaciones.
- [x] Añadir avisos editoriales a Studio por responsabilidades vagas, repetición, fechas incoherentes, estudios ambiguos, proyectos sin resultados y métricas sin fuente. Pedir contexto, acción y efecto. Distinguir avisos de los errores que bloquean publicación.
- [x] Reutilizar el asistente opcional para redactar, resumir y traducir cambios aprobados. Comparar perfiles por ID para detectar desajustes entre idiomas. Mantener el flujo determinista sin proveedor. Evaluar importación DOCX y Markdown como borrador revisable, aprovechando las ideas de FolioMark sin acoplar los repositorios.

**Cierre.** El ejemplo sintético muestra los tres requisitos para revisar. Una tecnología presente solo en un proyecto personal queda identificada como tal. Cambiar de oferta no añade experiencia inventada, no modifica el perfil maestro y permite volver a la versión anterior.

### Fase 16 · Facilitar el uso a terceros

- [x] Unificar en `setup` y Studio el recorrido de importar, seleccionar, editar, elegir variantes y tema, revisar privacidad, descargar y publicar. Añadir modo de demostración sin cuentas y guía para dominio personalizado y GitHub Pages.
- [x] Probar distribución autocontenida con `jpackage` en Windows primero. Conservar JAR, CLI y plantilla. Ampliar a otros sistemas después de verificar instalación, actualización y conservación del perfil en cada uno.
- [x] Documentar contrato de plantillas, ejemplos y pruebas de compatibilidad. Dar prioridad a configuraciones declarativas. Abrir la contribución de temas tras validar dos implementaciones independientes.

**Cierre.** Una persona sin Java instalado genera localmente un CV y una web desde el ejemplo. Medir el tiempo hasta la primera vista útil con cinco usuarios nuevos, con objetivo inicial de menos de cinco minutos sin contar altas ni permisos externos. Repetir con un perfil sin GitHub y con otro bilingüe.

## 4. Primeras solicitudes de cambio

| Orden | Cambio acotado | Prueba decisiva |
|---|---|---|
| 1 | Aislar `ContentCommandsTest` y añadir perfiles de prueba | La configuración personal no cambia el resultado ni recibe peticiones. |
| 2 | Selección de datos públicos y directorio limpio de Pages | Un marcador privado no se filtra al generar dos veces. |
| 3 | Manifiesto de publicación, revisión en Studio y enlaces | Un PDF ausente se detecta antes del despliegue. |
| 4 | Configuración de variantes y selección común en `CvBuilder` | Se genera Backend y Resumida desde el mismo YAML sin duplicarlo. |
| 5 | Editor de variantes y vista del borrador | Reordenar y deshacer antes de guardar se refleja en HTML y luego en Word. |
| 6 | Cabecera compacta y destacados | Comparativa visual con el caso de 1060 × 880 y prueba móvil. |
| 7 | Índice por tecnología y exploración del catálogo | Se llega desde una habilidad a un proyecto y una experiencia, sin duplicados. |

Seguir el [proceso de especificaciones](specs/README.md) del proyecto para cada fase. Escribir requisitos, diseño y tareas antes de implementarla. Registrar en ADR las decisiones sobre privacidad, variantes y PDF que amplían [ADR-013](adr/ADR-013-cv-renderer.md). Mantener las reglas de aislamiento entre adaptadores. Evitar módulos nuevos hasta que exista una dependencia o ciclo de vida que justifique separarlos.

**Fuera del alcance de este plan.** CRM de candidaturas, simulador de entrevistas, analítica laboral y otro servicio de IA. Mantener las integraciones actuales sin convertirlas en requisitos para generar el CV o la web.
