<div align="center">
  <img src="desktopApp/src/main/resources/icons/book.png" width="96" height="96" alt="Logotipo de libro abierto de INFINILECT">
  <h1>INFINILECT</h1>
  <p>Un lector de código abierto para libros, cómics y documentos en Android y Desktop.</p>
  <p><a href="README.md">English</a> · <b>Español</b> · <a href="README.ca.md">Català</a></p>
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="docs/media/home-dark.es.webp">
    <img src="docs/media/home-light.es.webp" width="860" alt="Inicio de INFINILECT en Desktop: un cómic para continuar en la página 11 de 24, seguido de portadas de libros y cómics añadidos hace poco">
  </picture>
</div>

Importa archivos propios o busca publicaciones disponibles legalmente en los catálogos compatibles.

**v0.1.0 es la primera versión pública.** Android requiere API 26 (Android 8.0) o posterior. La distribución portátil para Windows x64 se ha probado a mano en Windows 11. Ubuntu y Windows Server pasan las pruebas y el empaquetado automatizados. Todavía no hay descarga para Linux y macOS sigue sin validar.

**[v0.1.1 está en preparación](docs/releases/V0_1_1_RELEASE_NOTES.md).** Actualiza los avisos de licencia e incluye la corrección del cierre de Desktop. La APK sin firmar y el archivo de prueba de Linux son solo para revisión. Los cambios posteriores, como la lectura de libros de Project Gutenberg, pertenecen a v0.2.0, que está en desarrollo. [Versiones](docs/releases/VERSIONING.md)

## Lectura y organización

<picture>
  <source media="(prefers-reduced-motion: reduce)" srcset="docs/media/tour-still.es.webp">
  <img align="right" src="docs/media/tour.es.webp" width="260" alt="Animación en formato de teléfono: abrir un cómic desde la Biblioteca, continuar en la página 11, pasar dos páginas y elegir el modo de lectura">
</picture>

- Importa TXT en UTF-8, EPUB compatible, CBZ de imágenes y PDF admitidos.
- Conserva en local la biblioteca, el historial y las posiciones de lectura. Organiza las obras con favoritos, etiquetas y estados de lectura.
- Descarga obras elegibles para leer sin conexión. Una entrada de biblioteca guarda metadatos. La descarga explícita conserva una copia para leer.
- Usa la interfaz en inglés, español o catalán.

### Cómics

CBZ de derecha a izquierda, de izquierda a derecha, vertical o webtoon, con página única o doble.

### Libros

EPUB con tamaño de letra, interlineado, márgenes y tema ajustables.

### Documentos

PDF página a página y TXT como texto continuo.

<br clear="all">
<br>

<p align="center">
  <img src="docs/media/comic.es.webp" width="31%" alt="Página de cómic en formato de teléfono con la barra de páginas y los controles de lectura">
  <img src="docs/media/epub.es.webp" width="31%" alt="Capítulo de un EPUB en tema oscuro con índice, ajustes de texto y controles de capítulo">
  <img src="docs/media/pdf.es.webp" width="31%" alt="Primera página de un PDF ilustrado en formato de teléfono">
</p>

Estas imágenes se generan a partir de la interfaz de la aplicación, con ilustraciones originales y títulos de dominio público. No son capturas de un dispositivo. [Cómo se hacen](docs/media/README.md)

## Fuentes de contenido

| Fuente | Disponible en INFINILECT |
| --- | --- |
| Archivos locales | Importación de TXT, EPUB, CBZ y PDF dentro de los límites del lector. |
| Internet Archive | Búsqueda en el subconjunto CC0 admitido y apertura o descarga de recursos TXT y PDF elegibles. |
| Wikisource | Búsqueda en español, catalán e inglés. La lectura y descarga de EPUB dependen de verificar los derechos y la exportación. En Android puede ser necesario repetir la búsqueda. [Incidencia #40](https://github.com/SirOtter0/INFINILECT/issues/40) |
| Project Gutenberg | En v0.1.0, búsqueda experimental y guardado de metadatos en la biblioteca. En desarrollo para v0.2.0: buscar, explorar, leer y descargar libros EPUB de dominio público en Estados Unidos. Pueden seguir protegidos en otros países. [Detalles](docs/GUTENBERG.md) |

INFINILECT guarda la biblioteca en el dispositivo y no aloja un catálogo de publicaciones. Los proveedores reciben las solicitudes de búsqueda y adquisición en línea. Comprueba los derechos de cada obra y de tu territorio antes de adquirirla o redistribuirla. [Políticas de fuentes](docs/SOURCES.md) · [Copias sin conexión](docs/OFFLINE_DOWNLOADS.md)

## Instalación o compilación

Consulta [GitHub Releases](https://github.com/SirOtter0/INFINILECT/releases) para ver los archivos publicados. La [guía de instalación](docs/INSTALLATION.md) explica la disponibilidad, la verificación y la compatibilidad de las actualizaciones. Para compilar, usa JDK 21, el wrapper de Gradle del repositorio y, para Android, la plataforma SDK 37.0 y Build Tools 36.0.0 y 37.0.0. Los paquetes portátiles requieren la versión de Temurin indicada en la guía.

## Proyecto

INFINILECT se distribuye bajo GPL-3.0-or-later. [Licencia](LICENSE) · [Avisos de terceros](THIRD_PARTY_NOTICES.md)

[Arquitectura](docs/ARCHITECTURE.md) · [Hoja de ruta](ROADMAP.md) · [Incidencias](https://github.com/SirOtter0/INFINILECT/issues) · [Contribuir](CONTRIBUTING.md) · [Avisos de seguridad](SECURITY.md) · [Plan de capturas](docs/screenshots/README.md)
