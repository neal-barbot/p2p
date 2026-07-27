package com.babata.chip.service;

import com.alibaba.fastjson.JSON;
import com.alibaba.fastjson.JSONArray;
import com.alibaba.fastjson.JSONObject;
import com.babata.chip.repository.ChipCompareRecordRepository;
import com.babata.chip.repository.ChipCompareTraceRepository;
import com.babata.chip.repository.CompareExportTemplateRepository;
import com.babata.chip.repository.entity.ChipCompareRecordDO;
import com.babata.chip.repository.entity.ChipCompareTraceDO;
import com.babata.chip.repository.entity.CompareExportTemplateDO;
import jakarta.annotation.Resource;
import org.apache.commons.lang3.StringUtils;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.stereotype.Service;
import org.xhtmlrenderer.pdf.ITextRenderer;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.*;

@Service
public class ChipCompareExportService {
    @Resource
    private ChipCompareRecordRepository chipCompareRecordRepository;

    @Resource
    private ChipCompareTraceRepository chipCompareTraceRepository;

    @Resource
    private CompareExportTemplateRepository compareExportTemplateRepository;

    public ExportResult export(Integer recordId, String format, Integer templateId, Integer userId) throws Exception {
        ChipCompareRecordDO record = chipCompareRecordRepository.getRecordById(recordId);
        if (record == null || !Objects.equals(record.getUserId(), userId)) {
            throw new IllegalArgumentException("record not found");
        }
        List<ChipCompareTraceDO> traces = chipCompareTraceRepository.listByRecordId(recordId);
        CompareExportTemplateDO template = null;
        if (templateId != null) {
            template = compareExportTemplateRepository.getById(templateId);
        }

        String useFormat = StringUtils.defaultIfBlank(format, "md").toLowerCase(Locale.ROOT);
        return switch (useFormat) {
            case "csv" -> exportCsv(record, traces, template);
            case "xlsx" -> exportXlsx(record, traces, template);
            case "pdf" -> exportPdf(record, traces, template);
            default -> exportMarkdown(record, traces, template);
        };
    }

    private ExportResult exportMarkdown(ChipCompareRecordDO record, List<ChipCompareTraceDO> traces, CompareExportTemplateDO template) {
        StringBuilder sb = new StringBuilder();
        sb.append("# Chip Compare Export\n\n");
        sb.append("- Chips: ").append(chipsList(record)).append("\n");
        sb.append("- Language: ").append(record.getLanguage()).append("\n\n");
        sb.append("## Report\n\n").append(StringUtils.defaultString(record.getResult())).append("\n\n");
        appendTraceMarkdown(sb, record, traces, template);
        return new ExportResult(sb.toString().getBytes(StandardCharsets.UTF_8), "chip_compare_" + record.getId() + ".md", "text/markdown; charset=UTF-8");
    }

    private ExportResult exportCsv(ChipCompareRecordDO record, List<ChipCompareTraceDO> traces, CompareExportTemplateDO template) {
        List<String> chips = chipsList(record);
        StringBuilder sb = new StringBuilder();
        sb.append("param_name");
        for (String chip : chips) {
            sb.append(",").append(escapeCsv(chip));
        }
        sb.append(",diff_level,note\n");
        for (ChipCompareTraceDO trace : traces) {
            sb.append(escapeCsv(trace.getParamName()));
            Map<String, JSONObject> chipMap = chipsTraceMap(trace.getChipsTrace());
            for (String chip : chips) {
                JSONObject item = chipMap.get(chip);
                sb.append(",").append(escapeCsv(item == null ? "" : item.getString("value")));
            }
            sb.append(",").append(escapeCsv(trace.getDiffLevel()));
            sb.append(",").append(escapeCsv(includeNotes(template) ? trace.getDiffNote() : ""));
            sb.append("\n");
        }
        return new ExportResult(sb.toString().getBytes(StandardCharsets.UTF_8), "chip_compare_" + record.getId() + ".csv", "text/csv; charset=UTF-8");
    }

    private ExportResult exportXlsx(ChipCompareRecordDO record, List<ChipCompareTraceDO> traces, CompareExportTemplateDO template) throws Exception {
        try (Workbook workbook = new XSSFWorkbook()) {
            Sheet summarySheet = workbook.createSheet("Summary");
            Row s0 = summarySheet.createRow(0);
            s0.createCell(0).setCellValue("Record ID");
            s0.createCell(1).setCellValue(record.getId());
            Row s1 = summarySheet.createRow(1);
            s1.createCell(0).setCellValue("Chips");
            s1.createCell(1).setCellValue(String.join(", ", chipsList(record)));
            Row s2 = summarySheet.createRow(2);
            s2.createCell(0).setCellValue("Language");
            s2.createCell(1).setCellValue(record.getLanguage());

            Sheet tableSheet = workbook.createSheet("Parameters");
            List<String> chips = chipsList(record);
            Row header = tableSheet.createRow(0);
            header.createCell(0).setCellValue("param_name");
            int col = 1;
            for (String chip : chips) {
                header.createCell(col++).setCellValue(chip);
            }
            header.createCell(col++).setCellValue("diff_level");
            header.createCell(col).setCellValue("note");

            int rowIndex = 1;
            for (ChipCompareTraceDO trace : traces) {
                Row row = tableSheet.createRow(rowIndex++);
                row.createCell(0).setCellValue(trace.getParamName());
                Map<String, JSONObject> chipMap = chipsTraceMap(trace.getChipsTrace());
                int c = 1;
                for (String chip : chips) {
                    JSONObject item = chipMap.get(chip);
                    row.createCell(c++).setCellValue(item == null ? "" : StringUtils.defaultString(item.getString("value")));
                }
                row.createCell(c++).setCellValue(StringUtils.defaultString(trace.getDiffLevel()));
                row.createCell(c).setCellValue(includeNotes(template) ? StringUtils.defaultString(trace.getDiffNote()) : "");
            }

            for (int i = 0; i < col + 1; i++) {
                tableSheet.autoSizeColumn(i);
            }

            ByteArrayOutputStream output = new ByteArrayOutputStream();
            workbook.write(output);
            return new ExportResult(output.toByteArray(), "chip_compare_" + record.getId() + ".xlsx",
                    "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
        }
    }

    private ExportResult exportPdf(ChipCompareRecordDO record, List<ChipCompareTraceDO> traces, CompareExportTemplateDO template) throws Exception {
        StringBuilder html = new StringBuilder();
        html.append("<html><head><meta charset='UTF-8'></head><body>");
        html.append("<h2>Chip Compare Export</h2>");
        html.append("<p>Chips: ").append(String.join(", ", chipsList(record))).append("</p>");
        html.append("<p>Language: ").append(StringUtils.defaultString(record.getLanguage())).append("</p>");
        html.append("<table border='1' cellspacing='0' cellpadding='4'>");
        List<String> chips = chipsList(record);
        html.append("<tr><th>param_name</th>");
        for (String chip : chips) {
            html.append("<th>").append(chip).append("</th>");
        }
        html.append("<th>diff_level</th><th>note</th></tr>");
        for (ChipCompareTraceDO trace : traces) {
            html.append("<tr>");
            html.append("<td>").append(StringUtils.defaultString(trace.getParamName())).append("</td>");
            Map<String, JSONObject> chipMap = chipsTraceMap(trace.getChipsTrace());
            for (String chip : chips) {
                JSONObject item = chipMap.get(chip);
                html.append("<td>").append(item == null ? "" : StringUtils.defaultString(item.getString("value"))).append("</td>");
            }
            html.append("<td>").append(StringUtils.defaultString(trace.getDiffLevel())).append("</td>");
            html.append("<td>").append(includeNotes(template) ? StringUtils.defaultString(trace.getDiffNote()) : "").append("</td>");
            html.append("</tr>");
        }
        html.append("</table></body></html>");

        ByteArrayOutputStream output = new ByteArrayOutputStream();
        ITextRenderer renderer = new ITextRenderer();
        renderer.setDocumentFromString(html.toString());
        renderer.layout();
        renderer.createPDF(output);
        return new ExportResult(output.toByteArray(), "chip_compare_" + record.getId() + ".pdf", "application/pdf");
    }

    private void appendTraceMarkdown(StringBuilder sb, ChipCompareRecordDO record, List<ChipCompareTraceDO> traces, CompareExportTemplateDO template) {
        sb.append("## Traces\n\n");
        List<String> chips = chipsList(record);
        sb.append("| param_name |");
        for (String chip : chips) {
            sb.append(" ").append(chip).append(" |");
        }
        sb.append(" diff_level | note |\n");
        sb.append("|---|");
        for (int i = 0; i < chips.size(); i++) {
            sb.append("---|");
        }
        sb.append("---|---|\n");
        for (ChipCompareTraceDO trace : traces) {
            sb.append("| ").append(StringUtils.defaultString(trace.getParamName())).append(" |");
            Map<String, JSONObject> chipMap = chipsTraceMap(trace.getChipsTrace());
            for (String chip : chips) {
                JSONObject item = chipMap.get(chip);
                sb.append(" ").append(item == null ? "" : StringUtils.defaultString(item.getString("value"))).append(" |");
            }
            sb.append(" ").append(StringUtils.defaultString(trace.getDiffLevel())).append(" | ");
            sb.append(includeNotes(template) ? StringUtils.defaultString(trace.getDiffNote()) : "").append(" |\n");
        }
    }

    private boolean includeNotes(CompareExportTemplateDO template) {
        return template == null || template.getIncludeNotes() == null || template.getIncludeNotes() == 1;
    }

    private String escapeCsv(String value) {
        String v = StringUtils.defaultString(value);
        if (v.contains(",") || v.contains("\"") || v.contains("\n")) {
            return "\"" + v.replace("\"", "\"\"") + "\"";
        }
        return v;
    }

    private List<String> chipsList(ChipCompareRecordDO record) {
        try {
            List<String> chips = JSON.parseArray(record.getChipPartNumbers(), String.class);
            if (chips != null && !chips.isEmpty()) {
                return chips;
            }
        } catch (Exception ignore) {
        }
        List<String> fallback = new ArrayList<>();
        if (StringUtils.isNotBlank(record.getFirstChipPartNumber())) {
            fallback.add(record.getFirstChipPartNumber());
        }
        if (StringUtils.isNotBlank(record.getSecondChipPartNumber())) {
            fallback.add(record.getSecondChipPartNumber());
        }
        return fallback;
    }

    private Map<String, JSONObject> chipsTraceMap(String chipsTraceJson) {
        Map<String, JSONObject> map = new LinkedHashMap<>();
        if (StringUtils.isBlank(chipsTraceJson)) {
            return map;
        }
        JSONArray arr = JSON.parseArray(chipsTraceJson);
        if (arr == null) {
            return map;
        }
        for (int i = 0; i < arr.size(); i++) {
            JSONObject item = arr.getJSONObject(i);
            if (item == null) {
                continue;
            }
            String chip = item.getString("chip");
            if (StringUtils.isNotBlank(chip)) {
                map.put(chip, item);
            }
        }
        return map;
    }

    public static class ExportResult {
        private final byte[] data;
        private final String fileName;
        private final String contentType;

        public ExportResult(byte[] data, String fileName, String contentType) {
            this.data = data;
            this.fileName = fileName;
            this.contentType = contentType;
        }

        public byte[] getData() {
            return data;
        }

        public String getFileName() {
            return fileName;
        }

        public String getContentType() {
            return contentType;
        }
    }
}
