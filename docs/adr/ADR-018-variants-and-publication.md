# ADR-018 · Variantes y publicación del CV

Estado adoptado. Amplía ADR-013.

El perfil representa hechos. Las preferencias de una candidatura viven en propiedades UTF-8 independientes. El renderizador selecciona datos y ordena una sola lista de secciones para los formatos. El PDF se obtiene de la vista imprimible con un navegador opcional. Elegir una variante no requiere servicios remotos.

La CLI filtra campos de contacto antes de entregar el perfil a cada renderizador. Pages prepara una carpeta exclusiva y valida los destinos antes de subirla. Ningún filtro de presentación puede ocultar los datos del fichero de origen a quien tenga acceso al repositorio.

Studio genera vistas efímeras en memoria mediante un POST autenticado. Cada instantánea tiene su propia ruta y los recursos de una versión no se mezclan con la siguiente. La caché conserva las seis últimas. Un enlace de previsualización antiguo puede caducar. Descarga los documentos para conservarlos.

La sincronización de GitHub se basa en los identificadores públicos de repositorio y en la última referencia aceptada. La primera asociación requiere un enlace único. Los cambios se proponen en un fichero nuevo. Una edición manual tiene prioridad cuando la descripción remota también ha cambiado.

La revisión PDF usa PDFBox para leer el texto y las anotaciones e imprimir una vista previa de hasta seis páginas. Las comparaciones conservan tildes y orden de lectura, con tolerancia de espacios y puntuación. El lector de Word para importación se mantiene separado de la auditoría de archivos internos. Lee texto del cuerpo con límites de descompresión y sin resolver entidades externas. El usuario elige los fragmentos que quiere aplicar.

El QR se genera con ZXing en el equipo y necesita un enlace del contacto ya filtrado. La foto se almacena dentro de la configuración de la versión. Los perfiles antiguos mantienen el mismo comportamiento. La configuración que contenga una foto se considera un documento con datos personales.

Las fichas técnicas públicas son opcionales y se conservan durante una actualización de GitHub. Las solicitudes y respuestas son texto escapado. La migración de un enlace antiguo necesita una asociación explícita entre el ID local y el de GitHub. El borrador propuesto se escribe en una carpeta nueva.
