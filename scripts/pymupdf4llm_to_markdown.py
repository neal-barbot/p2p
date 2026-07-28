#!/usr/bin/env python3
"""使用 PyMuPDF4LLM 将含文字层的 PDF 转成 Markdown 与证据块。"""

import argparse
import json
from pathlib import Path
from typing import Iterable, Sequence


def normalize_text_blocks(
    pages: Iterable[Sequence[Sequence[object]]],
) -> list[dict[str, object]]:
    revision: list[dict[str, object]] = [
        {
            "type": "metadata",
            "engine": "pymupdf4llm",
            "version": 1,
            "ocr_used": False,
        }
    ]
    for page_number, blocks in enumerate(pages, start=1):
        for block in blocks:
            if len(block) < 7:
                continue
            x0, y0, x1, y1, raw_text, source_block_id, block_type = block[:7]
            text = str(raw_text or "").strip()
            if block_type != 0 or not text:
                continue
            revision.append(
                {
                    "type": "text",
                    "block_id": len(revision) - 1,
                    "page": page_number,
                    "bbox": [float(x0), float(y0), float(x1), float(y1)],
                    "self_ref": f"#/pages/{page_number}/blocks/{source_block_id}",
                    "text": text,
                }
            )
    return revision


def convert_pdf(input_path: "Path") -> tuple[str, list[dict[str, object]]]:
    import pymupdf
    import pymupdf4llm

    chunks = pymupdf4llm.to_markdown(
        str(input_path),
        page_chunks=True,
        use_ocr=False,
        write_images=False,
        embed_images=False,
        show_progress=False,
    )
    markdown = "\n\n".join(
        str(chunk.get("text", "")).strip()
        for chunk in chunks
        if str(chunk.get("text", "")).strip()
    )
    with pymupdf.open(str(input_path)) as document:
        pages = [page.get_text("blocks", sort=True) for page in document]
    return markdown, normalize_text_blocks(pages)


def has_usable_text(
    revision: Sequence[dict[str, object]],
    min_chars: int = 80,
    max_garble_ratio: float = 0.05,
) -> bool:
    content = "\n".join(
        str(block.get("text", ""))
        for block in revision
        if block.get("type") != "metadata"
    )
    compact = "".join(content.split())
    if len(compact) < max(0, min_chars):
        return False
    control_chars = sum(
        1 for char in content if ord(char) < 32 and char not in "\n\r\t"
    )
    mojibake_chars = sum(
        len(marker) * content.count(marker)
        for marker in ("\ufffd", "Ã", "Â", "â€", "ðŸ")
    )
    garble_ratio = min(len(compact), control_chars + mojibake_chars) / len(compact)
    return garble_ratio <= max(0, max_garble_ratio)


def parse_args() -> argparse.Namespace:
    parser = argparse.ArgumentParser()
    parser.add_argument("--input", required=True, type=Path)
    parser.add_argument("--output", required=True, type=Path)
    parser.add_argument("--parse-revision-output", required=True, type=Path)
    parser.add_argument("--min-text-chars", type=int, default=80)
    parser.add_argument("--max-garble-ratio", type=float, default=0.05)
    return parser.parse_args()


def main() -> None:
    args = parse_args()
    if not args.input.is_file():
        raise FileNotFoundError(f"PDF not found: {args.input}")
    markdown, revision = convert_pdf(args.input)
    if not markdown.strip() or not has_usable_text(
        revision,
        min_chars=args.min_text_chars,
        max_garble_ratio=args.max_garble_ratio,
    ):
        raise ValueError("PyMuPDF4LLM found no usable text layer")
    args.output.write_text(markdown.rstrip() + "\n", encoding="utf-8")
    args.parse_revision_output.write_text(
        json.dumps(revision, ensure_ascii=False, separators=(",", ":")),
        encoding="utf-8",
    )


if __name__ == "__main__":
    main()
