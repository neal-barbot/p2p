import { describe, expect, it } from "vitest";
import { marked } from "marked";
import {
  extractReportMarkdown,
  IncrementalReportMarkdown,
  normalizeEmphasisMarkers,
  normalizeReportMarkdown,
} from "../src/report-markdown";

describe("report markdown", () => {
  it("extracts markdown from the structured report model instead of serializing JSON", () => {
    const report = {
      version: 1,
      markdown: "# 报告\n\n| 引脚 | 功能 |\n| --- | --- |\n| 1 | GND |",
      blocks: [],
    };

    expect(extractReportMarkdown(report)).toBe(report.markdown);
  });

  it("repairs headings and a table header that the model joined onto one line", () => {
    const malformed = [
      "#芯片 Pin2Pin替代分析技术报告##1.产品定义|参数 | TI-LM3478Q-Q1 | AMC1311-Q1 |",
      "|---|---|---|",
      "|产品类型|控制器|隔离放大器|",
      "##2.结论",
      "两款芯片不可直接替代。",
    ].join("\n");

    expect(normalizeReportMarkdown(malformed)).toBe([
      "# 芯片 Pin2Pin替代分析技术报告",
      "",
      "## 1.产品定义",
      "",
      "|参数 | TI-LM3478Q-Q1 | AMC1311-Q1 |",
      "|---|---|---|",
      "|产品类型|控制器|隔离放大器|",
      "## 2.结论",
      "两款芯片不可直接替代。",
    ].join("\n"));
  });

  it("decodes literal line breaks only for an otherwise single-line report", () => {
    expect(extractReportMarkdown({ markdown: "# 报告\\n\\n正文" })).toBe(
      "# 报告\n\n正文",
    );
  });

  it("uses streamed markdown when an older report model has no markdown field", () => {
    expect(
      extractReportMarkdown({ summary: "legacy" }, "#临时报告\n正文"),
    ).toBe("# 临时报告\n正文");
  });

  it("buffers incomplete lines and only streams normalized Markdown", () => {
    const stream = new IncrementalReportMarkdown();
    const chunks = [
      "#芯片 Pin2Pin替代",
      "分析技术报告##1.产品定义|参数 | A | B |",
      "\n|---|---|---|\n|产品类型|控制器|隔离放大器",
      "|\n##2.结论\n完成",
    ];
    let rendered = "";

    expect(stream.push(chunks[0])).toBe("");
    expect(stream.push(chunks[1])).toBe("");
    for (const chunk of chunks.slice(2)) {
      rendered += stream.push(chunk);
    }
    rendered += stream.finish();

    expect(rendered).toBe(normalizeReportMarkdown(chunks.join("")));
    expect(rendered).toContain("# 芯片 Pin2Pin替代分析技术报告\n\n## 1.产品定义");
    expect(rendered).toContain("\n\n|参数 | A | B |\n|---|---|---|");
  });

  it("moves CJK punctuation outside bold so marked can parse it", () => {
    const fixed = normalizeEmphasisMarkers(
      "**LTC1042和 AD7606完全不可进行 Pin2Pin替代。**基于功能定义。",
    );
    expect(fixed).toBe(
      "**LTC1042和 AD7606完全不可进行 Pin2Pin替代**。基于功能定义。",
    );
    const html = marked.parse(fixed, { async: false }) as string;
    expect(html).toContain("<strong>");
    expect(html.replace(/<[^>]+>/g, "")).not.toContain("**");
  });

  it("does not treat a previous closer as an opener when moving punctuation", () => {
    const input =
      "**结论：** LTC1042与 AD7606属于**完全不同类别的器件**。LTC1042是一个简单的窗口比较器，AD7606是一个多通道高精度数据采集系统。二者在功能层次上完全不同，**无法实现 Pin2Pin替代**。";
    const fixed = normalizeEmphasisMarkers(input);
    expect(fixed).toContain("完全不同，**无法实现 Pin2Pin替代**。");
    expect(fixed).not.toContain("完全不同**，无法实现");
    expect(fixed).toContain("**完全不同类别的器件**");
  });

  it("does not merge adjacent bold spans across table cells or newlines", () => {
    const input = [
      "**结论**：LTC1042是一个**窗口比较器**，两者属于**完全不同的产品类别**，不具备替代前提。",
      "|封装类型 |8-Lead PDIP |64-Lead LQFP | **critical** |",
      "| **AD7606** |基础型号，16位 |",
      "| **总谐波失真 (THD)** | −107 dB典型 |",
    ].join("\n");

    const fixed = normalizeEmphasisMarkers(input);
    expect(fixed).toContain("| **critical** |");
    expect(fixed).toContain("| **AD7606** |");
    expect(fixed).toContain("| **总谐波失真 (THD)** |");
    expect(fixed).toContain("**结论**");
    expect(fixed).toContain("**窗口比较器**");
    const oddParity = fixed
      .split("\n")
      .filter((line) => ((line.match(/\*\*/g) ?? []).length % 2 !== 0));
    expect(oddParity).toEqual([]);
  });

  it("keeps adjacent bold spans separated by words", () => {
    expect(
      normalizeEmphasisMarkers("请看 **第一点** 和 **第二点** 即可。"),
    ).toBe("请看 **第一点** 和 **第二点** 即可。");
  });
});
