#!/usr/bin/env python3
"""Packs the sample publications. The artwork is original; the novels are in the public domain
and their excerpts were translated for this project."""
import sys, zipfile
from pathlib import Path

ART = Path(__file__).parent / "art"
CALL = ["Podéis llamarme Ishmael. Hace unos años, da igual cuántos, como apenas me quedaba dinero y nada me retenía en tierra, decidí embarcarme una temporada y conocer la parte del mundo que cubre el agua.",
        "Así es como espanto el mal humor y pongo la sangre en marcha. Cuando noto que se me tuerce el gesto, cuando dentro de mí llueve como en un noviembre frío, sé que ha llegado el momento de volver al mar."]
RAVEN = "Era medianoche, una medianoche triste. Cansado y sin fuerzas, leía yo un libro raro de saberes olvidados y empezaba a dar cabezadas cuando oí un golpe leve, como si alguien llamara con los nudillos a la puerta de mi cuarto.\n\n"


def comic(path, cover):
    with zipfile.ZipFile(path, "w", zipfile.ZIP_STORED) as z:
        z.write(ART / f"{cover}.jpg", "000.jpg")
        for i in range(1, 24):
            z.write(ART / f"page{(i - 1) % 3 + 1}.jpg", f"{i:03d}.jpg")


def epub(path, title, author, cover):
    chapters = range(1, 9)
    with zipfile.ZipFile(path, "w", zipfile.ZIP_DEFLATED) as z:
        z.writestr(zipfile.ZipInfo("mimetype"), "application/epub+zip", zipfile.ZIP_STORED)
        z.writestr("META-INF/container.xml", '<?xml version="1.0"?><container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container"><rootfiles><rootfile full-path="OEBPS/c.opf" media-type="application/oebps-package+xml"/></rootfiles></container>')
        items = "".join(f'<item id="c{i}" href="c{i}.xhtml" media-type="application/xhtml+xml"/>' for i in chapters)
        art = '<item id="cover" href="cover.jpg" media-type="image/jpeg" properties="cover-image"/>' if cover else ""
        z.writestr("OEBPS/c.opf", '<?xml version="1.0" encoding="UTF-8"?><package xmlns="http://www.idpf.org/2007/opf" version="3.0" unique-identifier="id"><metadata xmlns:dc="http://purl.org/dc/elements/1.1/">'
                   f'<dc:identifier id="id">sample-{path.stem.replace(" ", "-")}</dc:identifier><dc:title>{title}</dc:title><dc:creator>{author}</dc:creator><dc:language>es</dc:language><meta property="dcterms:modified">2026-01-01T00:00:00Z</meta></metadata>'
                   f'<manifest><item id="nav" href="nav.xhtml" media-type="application/xhtml+xml" properties="nav"/>{items}{art}</manifest><spine>' + "".join(f'<itemref idref="c{i}"/>' for i in chapters) + "</spine></package>")
        z.writestr("OEBPS/nav.xhtml", '<?xml version="1.0" encoding="UTF-8"?><html xmlns="http://www.w3.org/1999/xhtml" xmlns:epub="http://www.idpf.org/2007/ops"><head><title>Índice</title></head><body><nav epub:type="toc"><ol>'
                   + "".join(f'<li><a href="c{i}.xhtml">Capítulo {i}</a></li>' for i in chapters) + "</ol></nav></body></html>")
        if cover:
            z.write(ART / f"{cover}.jpg", "OEBPS/cover.jpg", zipfile.ZIP_STORED)
        for i in chapters:
            z.writestr(f"OEBPS/c{i}.xhtml", f'<?xml version="1.0" encoding="UTF-8"?><html xmlns="http://www.w3.org/1999/xhtml"><head><title>{title}</title></head><body><h1>Capítulo {i}</h1>'
                       + "".join(f"<p>{p}</p>" for p in CALL * 9) + "</body></html>")


def main(out):
    out = Path(out)
    out.mkdir(parents=True, exist_ok=True)
    epub(out / "Frankenstein.epub", "Frankenstein o el moderno Prometeo", "Mary Shelley", None)
    epub(out / "Don Quijote.epub", "Don Quijote de la Mancha", "Miguel de Cervantes", "mill")
    epub(out / "Veinte mil leguas.epub", "Veinte mil leguas de viaje submarino", "Jules Verne", "deep")
    epub(out / "Moby-Dick.epub", "Moby-Dick", "Herman Melville", "whale")
    comic(out / "Hormiga 9.cbz", "moss")
    comic(out / "Gato de tejado.cbz", "city")
    comic(out / "Kilometro cero.cbz", "road")
    comic(out / "Marea alta.cbz", "tide")
    (out / "Cuaderno de campo.pdf").write_bytes((ART / "notebook.pdf").read_bytes())
    (out / "El cuervo.txt").write_text("El cuervo\n\n" + RAVEN * 30, encoding="utf-8", newline="\n")
    for p in sorted(out.iterdir()):
        print(p.name, p.stat().st_size)


if __name__ == "__main__":
    main(sys.argv[1])
