<div align="center">
  <img src="desktopApp/src/main/resources/icons/book.png" width="96" height="96" alt="Logotip de llibre obert d'INFINILECT">
  <h1>INFINILECT</h1>
  <p>Un lector de codi obert per a llibres, còmics i documents a Android i Desktop.</p>
  <p><a href="README.md">English</a> · <a href="README.es.md">Español</a> · <b>Català</b></p>
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="docs/media/home-dark.ca.webp">
    <img src="docs/media/home-light.ca.webp" width="860" alt="Inici d'INFINILECT a Desktop: un còmic per continuar a la pàgina 11 de 24, seguit de portades de llibres i còmics afegits fa poc">
  </picture>
</div>

Importa fitxers propis o cerca publicacions disponibles legalment als catàlegs compatibles.

**v0.1.0 és la primera versió pública.** Android requereix l'API 26 (Android 8.0) o posterior. La distribució portable per a Windows x64 s'ha provat a mà a Windows 11. Ubuntu i Windows Server superen les proves i l'empaquetament automatitzats. Encara no hi ha descàrrega per a Linux i macOS està pendent de validació.

**[La versió 0.1.1 està en preparació](docs/releases/V0_1_1_RELEASE_NOTES.md).** Actualitza els avisos de llicència i inclou la correcció del tancament de Desktop. L’APK sense signar i l’arxiu de prova de Linux són només per a revisió. Els canvis posteriors, com la lectura de llibres de Project Gutenberg, pertanyen a la versió 0.2.0, que està en desenvolupament. [Versions](docs/releases/VERSIONING.md)

## Lectura i organització

<picture>
  <source media="(prefers-reduced-motion: reduce)" srcset="docs/media/tour-still.ca.webp">
  <img align="right" src="docs/media/tour.ca.webp" width="260" alt="Animació en format de telèfon: obrir un còmic des de la Biblioteca, continuar a la pàgina 11, passar dues pàgines i triar el mode de lectura">
</picture>

- Importa TXT en UTF-8, EPUB compatible, CBZ amb imatges i PDF admesos.
- Conserva la biblioteca, l'historial i les posicions de lectura al dispositiu. Organitza les obres amb preferits, etiquetes i estats de lectura.
- Baixa obres elegibles per llegir sense connexió. Una entrada de biblioteca desa metadades. La baixada explícita conserva una còpia per llegir.
- Fes servir la interfície en anglès, castellà o català.

### Còmics

CBZ de dreta a esquerra, d'esquerra a dreta, vertical o webtoon, amb pàgina única o doble.

### Llibres

EPUB amb mida de lletra, interlineat, marges i tema ajustables.

### Documents

PDF pàgina a pàgina i TXT com a text continu.

<br clear="all">
<br>

<p align="center">
  <img src="docs/media/comic.ca.webp" width="31%" alt="Pàgina de còmic en format de telèfon amb la barra de pàgines i els controls de lectura">
  <img src="docs/media/epub.ca.webp" width="31%" alt="Capítol d'un EPUB en tema fosc amb índex, opcions de text i controls de capítol">
  <img src="docs/media/pdf.ca.webp" width="31%" alt="Primera pàgina d'un PDF il·lustrat en format de telèfon">
</p>

Aquestes imatges es generen a partir de la interfície de l'aplicació, amb il·lustracions originals i títols de domini públic. No són captures d'un dispositiu. [Com es fan](docs/media/README.md)

## Fonts de contingut

| Font | Disponible a INFINILECT |
| --- | --- |
| Fitxers locals | Importació de TXT, EPUB, CBZ i PDF dins dels límits del lector. |
| Internet Archive | Cerca en el subconjunt CC0 admès i obertura o baixada dels recursos TXT i PDF elegibles. |
| Viquitexts | Cerca en català, castellà i anglès. La lectura i la baixada d'EPUB depenen de verificar-ne els drets i l'exportació. A Android pot caldre repetir la cerca. [Incidència #40](https://github.com/SirOtter0/INFINILECT/issues/40) |
| Project Gutenberg | A la versió 0.1.0, cerca experimental i desament de metadades a la biblioteca. En desenvolupament per a la 0.2.0: cercar, explorar, llegir i baixar llibres EPUB de domini públic als Estats Units. Poden continuar protegits en altres països. [Detalls](docs/GUTENBERG.md) |

INFINILECT desa la biblioteca al dispositiu i no allotja un catàleg de publicacions. Els proveïdors reben les sol·licituds de cerca i adquisició en línia. Comprova els drets de cada obra i del teu territori abans d'adquirir-la o redistribuir-la. [Polítiques de les fonts](docs/SOURCES.md) · [Còpies sense connexió](docs/OFFLINE_DOWNLOADS.md)

## Instal·lació o compilació

Consulta [GitHub Releases](https://github.com/SirOtter0/INFINILECT/releases) per veure els fitxers publicats. La [guia d'instal·lació](docs/INSTALLATION.md) explica la disponibilitat, la verificació i la compatibilitat de les actualitzacions. Per compilar, fes servir JDK 21, el wrapper de Gradle del repositori i, per a Android, la plataforma SDK 37.0 i Build Tools 36.0.0 i 37.0.0. Els paquets portables requereixen la versió de Temurin que indica la guia.

## Projecte

INFINILECT es distribueix amb la llicència GPL-3.0-or-later. [Llicència](LICENSE) · [Avisos de tercers](THIRD_PARTY_NOTICES.md)

[Arquitectura](docs/ARCHITECTURE.md) · [Full de ruta](ROADMAP.md) · [Incidències](https://github.com/SirOtter0/INFINILECT/issues) · [Contribuir](CONTRIBUTING.md) · [Avisos de seguretat](SECURITY.md) · [Pla de captures](docs/screenshots/README.md)
