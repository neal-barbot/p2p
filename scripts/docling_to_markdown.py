#!/usr/bin/env python3
"""使用 Docling 将 Source 转换为 Markdown 与可溯源的 Parse Revision。"""

import argparse
import json
import os
from pathlib import Path
from typing import Any


def parse_args():
    parser = argparse.ArgumentParser()
    parser.add_argument("--input", required=True, type=Path)
    parser.add_argument("--output", required=True, type=Path)
    parser.add_argument("--parse-revision-output", required=True, type=Path)
    parser.add_argument("--min-text-chars", type=int, default=80)
    parser.add_argument("--max-garble-ratio", type=float, default=0.05)
    return parser.parse_args()


def _label_name(item: Any) -> str:
    label = getattr(item, "label", None)
    name = getattr(label, "name", None)
    return str(name or label or item.__class__.__name__).lower()


def _bbox_values(bbox: Any):
    if bbox is None:
        return None
    values = [getattr(bbox, key, None) for key in ("l", "t", "r", "b")]
    if any(value is None for value in values):
        return None
    return values


def _call_exporter(item: Any, method_name: str, doc: Any):
    exporter = getattr(item, method_name, None)
    if not callable(exporter):
        return None
    try:
        return exporter(doc=doc)
    except TypeError:
        try:
            return exporter(doc)
        except TypeError:
            return exporter()


def _table_html(item: Any, doc: Any):
    return _call_exporter(item, "export_to_html", doc)


def _table_text(item: Any, doc: Any):
    return _call_exporter(item, "export_to_markdown", doc)


def normalize_document(doc: Any, ocr_used: bool):
    parse_revision = [
        {
            "type": "metadata",
            "engine": "docling",
            "version": 1,
            "ocr_used": ocr_used,
        }
    ]
    for item, _level in doc.iterate_items():
        block_type = _label_name(item)
        text = str(getattr(item, "text", "") or "").strip()
        is_table = block_type == "table"
        table_body = _table_html(item, doc) if is_table else None
        if is_table and not text:
            text = str(_table_text(item, doc) or "").strip()
        if not text and not table_body:
            continue

        provenance = list(getattr(item, "prov", None) or [])
        first_prov = provenance[0] if provenance else None
        page = int(getattr(first_prov, "page_no", 0) or 0)
        bbox = _bbox_values(getattr(first_prov, "bbox", None))
        self_ref = str(getattr(item, "self_ref", "") or "")
        if page < 1 or bbox is None or not self_ref:
            continue
        block = {
            "type": block_type,
            "block_id": len(parse_revision) - 1,
            "page": page,
            "bbox": bbox,
            "self_ref": self_ref,
            "text": text,
        }
        if table_body:
            block["table_body"] = table_body
        parse_revision.append(block)
    return parse_revision


def needs_ocr(parse_revision, min_chars=80, max_garble_ratio=0.05):
    content = "\n".join(
        str(block.get("text", "")) + "\n" + str(block.get("table_body", ""))
        for block in parse_revision
        if block.get("type") != "metadata"
    )
    compact = "".join(content.split())
    if not compact or len(compact) < max(0, min_chars):
        return True
    control_chars = sum(
        1 for char in content if ord(char) < 32 and char not in "\n\r\t"
    )
    mojibake_chars = sum(
        len(marker) * content.count(marker)
        for marker in ("\ufffd", "Ã", "Â", "â€", "ðŸ")
    )
    garble_ratio = min(len(compact), control_chars + mojibake_chars) / len(compact)
    return garble_ratio > max_garble_ratio


def convert_pdf(input_path: Path, do_ocr: bool):
    from docling.datamodel.base_models import InputFormat
    from docling.datamodel.pipeline_options import PdfPipelineOptions
    from docling.document_converter import DocumentConverter, PdfFormatOption

    artifacts_path = os.environ.get("DOCLING_ARTIFACTS_PATH")
    options = PdfPipelineOptions(
        do_ocr=do_ocr,
        do_table_structure=True,
        artifacts_path=artifacts_path or None,
    )
    converter = DocumentConverter(
        format_options={
            InputFormat.PDF: PdfFormatOption(pipeline_options=options),
        }
    )
    return converter.convert(input_path).document


def main():
    args = parse_args()
    if not args.input.is_file():
        raise FileNotFoundError(f"PDF not found: {args.input}")

    document = convert_pdf(args.input, do_ocr=False)
    parse_revision = normalize_document(document, ocr_used=False)
    if needs_ocr(
        parse_revision,
        min_chars=args.min_text_chars,
        max_garble_ratio=args.max_garble_ratio,
    ):
        document = convert_pdf(args.input, do_ocr=True)
        parse_revision = normalize_document(document, ocr_used=True)

    markdown = document.export_to_markdown()
    if not markdown.strip() or len(parse_revision) <= 1:
        raise ValueError("Docling produced no usable document content")

    args.output.write_text(markdown.rstrip() + "\n", encoding="utf-8")
    args.parse_revision_output.write_text(
        json.dumps(parse_revision, ensure_ascii=False, separators=(",", ":")),
        encoding="utf-8",
    )


if __name__ == "__main__":
    main()
