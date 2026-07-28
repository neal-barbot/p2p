import importlib.util
import json
import sys
import tempfile
import unittest
from pathlib import Path
from types import SimpleNamespace
from unittest.mock import patch


SCRIPT = Path(__file__).parents[1] / "docling_to_markdown.py"
SPEC = importlib.util.spec_from_file_location("docling_to_markdown", SCRIPT)
MODULE = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(MODULE)


class FakeDocument:
    def __init__(self, items, markdown="Parsed datasheet"):
        self._items = items
        self._markdown = markdown

    def iterate_items(self):
        return iter((item, 1) for item in self._items)

    def export_to_markdown(self):
        return self._markdown


class FakeTable:
    label = SimpleNamespace(name="TABLE")
    self_ref = "#/tables/0"
    prov = [
        SimpleNamespace(
            page_no=2,
            bbox=SimpleNamespace(l=10.0, t=20.0, r=110.0, b=70.0),
        )
    ]
    text = ""

    def export_to_html(self, doc):
        return "<table><tr><td>VDD</td><td>3.3 V</td></tr></table>"

    def export_to_markdown(self):
        return "| VDD | 3.3 V |"


class DoclingNormalizationTest(unittest.TestCase):
    def test_normalizes_reading_order_provenance_and_tables(self):
        text = SimpleNamespace(
            label=SimpleNamespace(name="TEXT"),
            self_ref="#/texts/0",
            prov=[
                SimpleNamespace(
                    page_no=1,
                    bbox=SimpleNamespace(l=1.0, t=2.0, r=3.0, b=4.0),
                )
            ],
            text="Supply voltage",
        )
        parse_revision = MODULE.normalize_document(FakeDocument([text, FakeTable()]), ocr_used=False)

        self.assertEqual(
            parse_revision[0],
            {"type": "metadata", "engine": "docling", "version": 1, "ocr_used": False},
        )
        self.assertEqual(parse_revision[1]["block_id"], 0)
        self.assertEqual(parse_revision[1]["page"], 1)
        self.assertEqual(parse_revision[1]["bbox"], [1.0, 2.0, 3.0, 4.0])
        self.assertEqual(parse_revision[1]["self_ref"], "#/texts/0")
        self.assertEqual(parse_revision[2]["block_id"], 1)
        self.assertIn("VDD", parse_revision[2]["text"])
        self.assertIn("<table>", parse_revision[2]["table_body"])

    def test_quality_gate_requests_ocr_for_empty_short_or_garbled_output(self):
        self.assertTrue(MODULE.needs_ocr([], min_chars=20))
        self.assertTrue(
            MODULE.needs_ocr([{"type": "text", "text": "tiny"}], min_chars=20)
        )
        self.assertTrue(
            MODULE.needs_ocr(
                [{"type": "text", "text": "good text\ufffd\ufffd\ufffd"}],
                min_chars=5,
                max_garble_ratio=0.05,
            )
        )
        self.assertTrue(
            MODULE.needs_ocr(
                [{"type": "text", "text": "Supply ÃÂÃÂÃÂ voltage"}],
                min_chars=5,
                max_garble_ratio=0.05,
            )
        )
        self.assertFalse(
            MODULE.needs_ocr(
                [{"type": "text", "text": "Supply voltage is 3.3 volts"}],
                min_chars=20,
            )
        )

    def test_skips_items_without_page_provenance_instead_of_inventing_page_zero(self):
        no_provenance = SimpleNamespace(
            label=SimpleNamespace(name="TEXT"),
            self_ref="#/texts/0",
            prov=[],
            text="Unlocated text",
        )

        parse_revision = MODULE.normalize_document(FakeDocument([no_provenance]), ocr_used=False)

        self.assertEqual(len(parse_revision), 1)

    def test_main_retries_once_with_ocr_when_standard_parse_is_too_short(self):
        short_item = SimpleNamespace(
            label=SimpleNamespace(name="TEXT"),
            self_ref="#/texts/0",
            prov=[
                SimpleNamespace(
                    page_no=1,
                    bbox=SimpleNamespace(l=1.0, t=2.0, r=3.0, b=4.0),
                )
            ],
            text="tiny",
        )
        ocr_item = SimpleNamespace(
            label=SimpleNamespace(name="TEXT"),
            self_ref="#/texts/0",
            prov=[
                SimpleNamespace(
                    page_no=1,
                    bbox=SimpleNamespace(l=1.0, t=2.0, r=3.0, b=4.0),
                )
            ],
            text="Supply voltage is 3.3 volts after OCR",
        )

        with tempfile.TemporaryDirectory() as temp_dir:
            root = Path(temp_dir)
            input_pdf = root / "input.pdf"
            markdown_output = root / "output.md"
            content_output = root / "content.json"
            input_pdf.write_bytes(b"%PDF-1.4")
            argv = [
                "docling_to_markdown.py",
                "--input",
                str(input_pdf),
                "--output",
                str(markdown_output),
                "--parse-revision-output",
                str(content_output),
                "--min-text-chars",
                "20",
            ]
            with patch.object(sys, "argv", argv), patch.object(
                MODULE,
                "convert_pdf",
                side_effect=[
                    FakeDocument([short_item], markdown="tiny"),
                    FakeDocument([ocr_item], markdown="Supply voltage is 3.3 volts after OCR"),
                ],
            ) as convert:
                MODULE.main()

            self.assertEqual(
                [call.kwargs["do_ocr"] for call in convert.call_args_list],
                [False, True],
            )
            parse_revision = json.loads(content_output.read_text(encoding="utf-8"))
            self.assertTrue(parse_revision[0]["ocr_used"])


if __name__ == "__main__":
    unittest.main()
