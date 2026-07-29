import importlib.util
import tempfile
import unittest
from pathlib import Path


SCRIPT = Path(__file__).parents[1] / "pymupdf4llm_to_markdown.py"
HAS_RUNTIME = all(
    importlib.util.find_spec(module_name) is not None
    for module_name in ("pymupdf", "pymupdf4llm")
)


@unittest.skipUnless(HAS_RUNTIME, "需要安装 PyMuPDF4LLM 运行时")
class PyMuPdf4LlmIntegrationTest(unittest.TestCase):
    def test_real_text_layer_pdf_is_converted_without_ocr(self):
        import pymupdf

        spec = importlib.util.spec_from_file_location("pymupdf4llm_entrypoint", SCRIPT)
        module = importlib.util.module_from_spec(spec)
        spec.loader.exec_module(module)

        with tempfile.TemporaryDirectory() as temp_dir:
            pdf_path = Path(temp_dir) / "datasheet.pdf"
            document = pymupdf.open()
            page = document.new_page()
            page.insert_text(
                (72, 72),
                "Sample Datasheet Supply voltage 3.3 V Pin 1 VDD Pin 2 GND",
            )
            document.save(pdf_path)
            document.close()

            markdown, revision = module.convert_pdf(pdf_path)

        self.assertIn("Supply voltage 3.3 V", markdown)
        self.assertEqual(revision[0]["engine"], "pymupdf4llm")
        self.assertFalse(revision[0]["ocr_used"])
        self.assertEqual(revision[1]["page"], 1)
        self.assertEqual(len(revision[1]["bbox"]), 4)


if __name__ == "__main__":
    unittest.main()
