#!/usr/bin/env python3
"""Extract layout-preserved PDF text page by page with pdfplumber.

The script intentionally has no OCR dependency. It targets machine-generated
datasheets and closes every page after extraction to keep peak memory bounded.
"""

import argparse
from pathlib import Path

import pdfplumber


def parse_args():
    parser = argparse.ArgumentParser()
    parser.add_argument("--input", required=True, type=Path)
    parser.add_argument("--output", required=True, type=Path)
    return parser.parse_args()


def main():
    args = parse_args()
    if not args.input.is_file():
        raise FileNotFoundError(f"PDF not found: {args.input}")

    sections = []
    with pdfplumber.open(args.input, unicode_norm="NFC") as pdf:
        for page in pdf.pages:
            try:
                text = page.extract_text(layout=True, x_tolerance=2, y_tolerance=3) or ""
                if text.strip():
                    sections.append(f"<!-- [Page {page.page_number}] -->\n{text.strip()}")
            finally:
                page.close()
    if not sections:
        raise ValueError("No extractable text found; this may be a scanned PDF")
    args.output.write_text("\n\n".join(sections) + "\n", encoding="utf-8")


if __name__ == "__main__":
    main()
