"""Offline checks for files generated together by Proofstack. Python 3.10+ and pypdf."""
import argparse
from pathlib import Path
import re
import unicodedata
import xml.etree.ElementTree as ET
import zipfile

from pypdf import PdfReader


def normalized(text):
    return "".join(c for c in unicodedata.normalize("NFKC", text).casefold() if c.isalnum())


def word_text(path):
    with zipfile.ZipFile(path) as doc:
        root = ET.fromstring(doc.read("word/document.xml"))
    return "\n".join("".join(n.text or "" for n in p.findall(".//{*}t"))
                     for p in root.findall(".//{*}p"))


def audit(folder, limit, show):
    markdown = (folder / "cv.md").read_text(encoding="utf-8")
    headings = [re.sub(r"^#+ ", "", line) for line in markdown.splitlines() if line.startswith("#")]
    periods = [line.strip("*") for line in markdown.splitlines() if line.startswith("*") and line.endswith("*")]
    pdf = PdfReader(folder / "cv.pdf")
    print(f"Páginas del PDF · {len(pdf.pages)}. Objetivo · {limit}.")
    if len(pdf.pages) > limit:
        print("AVISO Revisa proyectos, resumen y viñetas antes de recortar contenido.")
    pages = [page.extract_text() or "" for page in pdf.pages]
    issues = []
    for i, text in enumerate(pages, 1):
        if not text.strip():
            issues.append(f"PDF sin texto extraíble en página {i}")
    for kind, text in [("PDF", "\n".join(pages)), ("DOCX", word_text(folder / "cv.docx"))]:
        if show:
            print(kind, text, sep="\n")
        content = normalized(text)
        start = 0
        for heading in headings:
            key = normalized(heading)
            at = content.find(key, start)
            if at < 0:
                issues.append(f"{kind} falta o está fuera de orden «{heading}»")
            else:
                start = at + len(key)
        for period in periods:
            if normalized(period) not in content:
                issues.append(f"{kind} fecha o ubicación no reconocida «{period}»")
        for label in re.findall(r"\[([^\]]+)\]\((?:mailto|tel):", markdown):
            if normalized(label) not in content:
                issues.append(f"{kind} falta un dato de contacto")
    for issue in issues:
        print("ERROR", issue)
    if not issues:
        print("OK Nombre, encabezados, fechas, orden y contactos comprobados.")
    return int(bool(issues))


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("folder", type=Path)
    parser.add_argument("--pages", type=int, choices=[1, 2], default=2)
    parser.add_argument("--show", action="store_true", help="Mostrar el texto extraído, incluidos datos personales")
    args = parser.parse_args()
    raise SystemExit(audit(args.folder, args.pages, args.show))
