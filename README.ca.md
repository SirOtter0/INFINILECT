<div align="center">
  <img src="desktopApp/src/main/resources/icons/book.png" width="112" height="112" alt="Logotip de llibre obert d'INFINILECT">
  <h1>INFINILECT</h1>
</div>

[English](README.md) · [Español](README.es.md) · [Català](README.ca.md)

INFINILECT és un lector de codi obert per a llibres, còmics i documents a Android i Desktop. Importa fitxers propis o cerca publicacions disponibles legalment als catàlegs compatibles.

**v0.1.0 és un candidat de llançament.** Android requereix l'API 26 (Android 8.0) o posterior. La distribució portable per a Windows x64 s'ha obert a Windows 11. Ubuntu i Windows Server han superat les proves i l'empaquetament automatitzats. Queden pendents l'acceptació física a Android, el protocol complet de Windows i la validació gràfica de Linux. macOS encara està pendent de validació.

## Lectura i organització

- Importa TXT en UTF-8, EPUB compatible, CBZ amb imatges i PDF admesos.
- Conserva la biblioteca, l'historial i les posicions de lectura al dispositiu. Organitza les obres amb preferits, etiquetes i estats de lectura.
- Baixa obres elegibles per llegir sense connexió. Una entrada de biblioteca desa metadades. La baixada explícita conserva una còpia per llegir.
- Fes servir la interfície en anglès, castellà o català.

## Fonts de contingut

| Font | Disponible a INFINILECT |
| --- | --- |
| Fitxers locals | Importació de TXT, EPUB, CBZ i PDF dins dels límits del lector. |
| Internet Archive | Cerca en el subconjunt CC0 admès i obertura o baixada dels recursos TXT i PDF elegibles. |
| Viquitexts | Cerca en català, castellà i anglès. La lectura i la baixada d'EPUB depenen de verificar-ne els drets i l'exportació. A Android pot caldre repetir la cerca. [Incidència #40](https://github.com/SirOtter0/INFINILECT/issues/40) |
| Project Gutenberg | Cerca experimental i desament de metadades a la biblioteca. Activa les fonts sense lectura integrada a Configuració. |

INFINILECT desa la biblioteca al dispositiu i no allotja un catàleg de publicacions. Els proveïdors reben les sol·licituds de cerca i adquisició en línia. Comprova els drets de cada obra i del teu territori abans d'adquirir-la o redistribuir-la. [Polítiques de les fonts](docs/SOURCES.md) · [Còpies sense connexió](docs/OFFLINE_DOWNLOADS.md)

## Instal·lació o compilació

Consulta [GitHub Releases](https://github.com/SirOtter0/INFINILECT/releases) per veure els fitxers publicats. La [guia d'instal·lació](docs/INSTALLATION.md) explica la disponibilitat, la verificació i la compatibilitat de les actualitzacions. Per compilar, fes servir JDK 21, el wrapper de Gradle del repositori i, per a Android, la plataforma SDK 37 i Build Tools 37.0.0.

## Projecte

INFINILECT es distribueix amb la llicència GPL-3.0-or-later. [Llicència](LICENSE) · [Avisos de tercers](THIRD_PARTY_NOTICES.md)

[Arquitectura](docs/ARCHITECTURE.md) · [Full de ruta](ROADMAP.md) · [Incidències](https://github.com/SirOtter0/INFINILECT/issues) · [Contribuir](CONTRIBUTING.md) · [Avisos de seguretat](SECURITY.md) · [Pla de captures](docs/screenshots/README.md)
