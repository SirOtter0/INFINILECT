<div align="center">
  <img src="desktopApp/src/main/resources/icons/book.png" width="112" height="112" alt="Logotipo de libro abierto de INFINILECT">
  <h1>INFINILECT</h1>
</div>

[English](README.md) · [Español](README.es.md) · [Català](README.ca.md)

INFINILECT es un lector de código abierto para libros, cómics y documentos en Android y Desktop. Importa archivos propios o busca publicaciones disponibles legalmente en los catálogos compatibles.

**v0.1.0 es un candidato de lanzamiento.** Android requiere API 26 (Android 8.0) o posterior. La distribución portátil Windows x64 se ha abierto en Windows 11. Ubuntu y Windows Server han pasado las pruebas y el empaquetado automatizados. Quedan pendientes la aceptación física en Android, el protocolo completo de Windows y la validación gráfica de Linux. macOS sigue sin validar.

## Lectura y organización

- Importa TXT en UTF-8, EPUB compatible, CBZ de imágenes y PDF admitidos.
- Conserva en local la biblioteca, el historial y las posiciones de lectura. Organiza las obras con favoritos, etiquetas y estados de lectura.
- Descarga obras elegibles para leer sin conexión. Una entrada de biblioteca guarda metadatos. La descarga explícita conserva una copia para leer.
- Usa la interfaz en inglés, español o catalán.

## Fuentes de contenido

| Fuente | Disponible en INFINILECT |
| --- | --- |
| Archivos locales | Importación de TXT, EPUB, CBZ y PDF dentro de los límites del lector. |
| Internet Archive | Búsqueda en el subconjunto CC0 admitido y apertura o descarga de recursos TXT y PDF elegibles. |
| Wikisource | Búsqueda en español, catalán e inglés. La lectura y descarga de EPUB dependen de verificar los derechos y la exportación. En Android puede ser necesario repetir la búsqueda. [Incidencia #40](https://github.com/SirOtter0/INFINILECT/issues/40) |
| Project Gutenberg | Búsqueda experimental y guardado de metadatos en la biblioteca. Activa las fuentes sin lectura integrada en Ajustes. |

INFINILECT guarda la biblioteca en el dispositivo y no aloja un catálogo de publicaciones. Los proveedores reciben las solicitudes de búsqueda y adquisición en línea. Comprueba los derechos de cada obra y de tu territorio antes de adquirirla o redistribuirla. [Políticas de fuentes](docs/SOURCES.md) · [Copias sin conexión](docs/OFFLINE_DOWNLOADS.md)

## Instalación o compilación

Consulta [GitHub Releases](https://github.com/SirOtter0/INFINILECT/releases) para ver los archivos publicados. La [guía de instalación](docs/INSTALLATION.md) explica la disponibilidad, la verificación y la compatibilidad de las actualizaciones. Para compilar, usa JDK 21, el wrapper de Gradle del repositorio y, para Android, la plataforma SDK 37 y Build Tools 37.0.0.

## Proyecto

INFINILECT se distribuye bajo GPL-3.0-or-later. [Licencia](LICENSE) · [Avisos de terceros](THIRD_PARTY_NOTICES.md)

[Arquitectura](docs/ARCHITECTURE.md) · [Hoja de ruta](ROADMAP.md) · [Incidencias](https://github.com/SirOtter0/INFINILECT/issues) · [Contribuir](CONTRIBUTING.md) · [Avisos de seguridad](SECURITY.md) · [Plan de capturas](docs/screenshots/README.md)
