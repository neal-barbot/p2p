import importlib.util
import json
import sys
import tempfile
import unittest
from pathlib import Path
from types import SimpleNamespace
from unittest.mock import Mock, patch


SCRIPT = Path(__file__).parents[1] / "pymupdf4llm_to_markdown.py"
SPEC = importlib.util.spec_from_file_location("pymupdf4llm_to_markdown", SCRIPT)
MODULE = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(MODULE)


class PyMuPdf4LlmCliTest(unittest.TestCase):
    def test_parser_entrypoint_exists(self):
        self.assertTrue(SCRIPT.is_file(), f"missing parser entrypoint: {SCRIPT}")

    def test_normalizes_text_blocks_with_page_coordinates(self):
        pages = [
            [
                (10.0, 20.0, 110.0, 70.0, "Supply voltage\n3.3 V", 4, 0),
                (0.0, 0.0, 20.0, 20.0, "", 5, 0),
                (5.0, 6.0, 25.0, 26.0, "<image>", 6, 1),
            ]
        ]

        revision = MODULE.normalize_text_blocks(pages)

        self.assertEqual(
            revision[0],
            {
                "type": "metadata",
                "engine": "pymupdf4llm",
                "version": 1,
                "ocr_used": False,
            },
        )
        self.assertEqual(
            revision[1],
            {
                "type": "text",
                "block_id": 0,
                "page": 1,
                "bbox": [10.0, 20.0, 110.0, 70.0],
                "self_ref": "#/pages/1/blocks/4",
                "text": "Supply voltage\n3.3 V",
            },
        )
        self.assertEqual(len(revision), 2)

    def test_converts_with_ocr_explicitly_disabled(self):
        to_markdown = Mock(
            return_value=[
                {"text": "# Supply\n\nSupply voltage is 3.3 V"},
                {"text": "## Pins\n\n| Pin | Name |\n|---|---|"},
            ]
        )
        pages = [
            SimpleNamespace(
                get_text=Mock(
                    return_value=[
                        (1, 2, 3, 4, "Supply voltage is 3.3 V", 0, 0)
                    ]
                )
            ),
            SimpleNamespace(
                get_text=Mock(return_value=[(5, 6, 7, 8, "Pin 1 VDD", 0, 0)])
            ),
        ]
        document = _FakeDocument(pages)
        fake_pymupdf = SimpleNamespace(open=Mock(return_value=document))
        fake_pymupdf4llm = SimpleNamespace(to_markdown=to_markdown)

        with patch.dict(
            sys.modules,
            {"pymupdf": fake_pymupdf, "pymupdf4llm": fake_pymupdf4llm},
        ):
            markdown, revision = MODULE.convert_pdf(Path("datasheet.pdf"))

        to_markdown.assert_called_once_with(
            "datasheet.pdf",
            page_chunks=True,
            use_ocr=False,
            write_images=False,
            embed_images=False,
            show_progress=False,
        )
        self.assertIn("# Supply", markdown)
        self.assertIn("## Pins", markdown)
        self.assertEqual([block["page"] for block in revision[1:]], [1, 2])

    def test_quality_gate_rejects_missing_short_or_garbled_text(self):
        metadata = {
            "type": "metadata",
            "engine": "pymupdf4llm",
            "version": 1,
            "ocr_used": False,
        }

        self.assertFalse(MODULE.has_usable_text([metadata], min_chars=20))
        self.assertFalse(
            MODULE.has_usable_text(
                [metadata, {"type": "text", "text": "tiny"}], min_chars=20
            )
        )
        self.assertFalse(
            MODULE.has_usable_text(
                [metadata, {"type": "text", "text": "Supply ÃÂÃÂ voltage"}],
                min_chars=5,
                max_garble_ratio=0.05,
            )
        )
        self.assertTrue(
            MODULE.has_usable_text(
                [metadata, {"type": "text", "text": "Supply voltage is 3.3 volts"}],
                min_chars=20,
            )
        )

    def test_cli_writes_markdown_and_parse_revision(self):
        revision = [
            {
                "type": "metadata",
                "engine": "pymupdf4llm",
                "version": 1,
                "ocr_used": False,
            },
            {
                "type": "text",
                "block_id": 0,
                "page": 1,
                "bbox": [1, 2, 3, 4],
                "self_ref": "#/pages/1/blocks/0",
                "text": "Supply voltage is 3.3 volts",
            },
        ]
        with tempfile.TemporaryDirectory() as temp_dir:
            root = Path(temp_dir)
            input_pdf = root / "input.pdf"
            output_md = root / "output.md"
            revision_json = root / "revision.json"
            input_pdf.write_bytes(b"%PDF-1.4")
            argv = [
                "pymupdf4llm_to_markdown.py",
                "--input",
                str(input_pdf),
                "--output",
                str(output_md),
                "--parse-revision-output",
                str(revision_json),
                "--min-text-chars",
                "20",
            ]

            with patch.object(sys, "argv", argv), patch.object(
                MODULE,
                "convert_pdf",
                return_value=("# Supply\n\nSupply voltage is 3.3 volts", revision),
            ):
                MODULE.main()

            self.assertIn("Supply voltage", output_md.read_text(encoding="utf-8"))
            self.assertEqual(
                json.loads(revision_json.read_text(encoding="utf-8")), revision
            )


class _FakeDocument:
    def __init__(self, pages):
        self._pages = pages

    def __enter__(self):
        return self

    def __exit__(self, *_args):
        return None

    def __iter__(self):
        return iter(self._pages)


if __name__ == "__main__":
    unittest.main()
