package com.manhnv.capstonebakerai.catalog.service.excel;

import com.manhnv.capstonebakerai.common.excel.ExcelImportValidationException;
import com.manhnv.capstonebakerai.common.excel.ExcelImportLimits;
import com.manhnv.capstonebakerai.common.excel.ImportError;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.FormulaEvaluator;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFCellStyle;
import org.apache.poi.xssf.usermodel.XSSFColor;
import org.apache.poi.xssf.usermodel.XSSFFont;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.multipart.MultipartFile;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;

public final class CatalogExcelSupport {

    public static final String SHEET_GUIDE = "HuongDan";
    public static final String SHEET_INPUT = "NhapLieu";
    public static final String SHEET_EXISTING = "DuLieuHienCo";
    public static final String COLUMN_NAME = "A";
    public static final String COLUMN_ALIASES = "B";
    public static final String HEADER_NAME = "Tên";
    public static final String HEADER_ALIASES = "Alias (cách nhau bằng ;)";
    public static final String HEADER_STATUS = "Trạng thái";
    public static final String ALIAS_SEPARATOR = ";";
    public static final int MAX_ROWS = 1000;

    // Same brown and white as the title bar of the recipe import template.
    private static final String HEADER_FILL = "6B4423";
    private static final String HEADER_TEXT = "FFFFFF";

    private static final MediaType XLSX = MediaType.parseMediaType(
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");

    private CatalogExcelSupport() {
    }

    public static ResponseEntity<byte[]> download(String fileName, byte[] body) {
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename(fileName).build().toString())
                .contentType(XLSX)
                .body(body);
    }

    public static byte[] buildTemplate(CatalogSheetSpec spec, List<? extends CatalogExistingItem<?>> existing) {
        try (XSSFWorkbook workbook = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            CellStyle header = headerStyle(workbook);
            buildGuide(workbook.createSheet(SHEET_GUIDE), header, spec);
            Sheet input = workbook.createSheet(SHEET_INPUT);
            writeHeader(input, header, headers(spec, false));
            input.createFreezePane(0, 1);
            Sheet existingSheet = workbook.createSheet(SHEET_EXISTING);
            buildExisting(existingSheet, header, spec, existing);

            int inputIndex = workbook.getSheetIndex(input);
            workbook.setActiveSheet(inputIndex);
            workbook.setSelectedTab(inputIndex);
            workbook.write(out);
            return out.toByteArray();
        } catch (IOException exception) {
            throw new UncheckedIOException(exception);
        }
    }

    public static List<CatalogRow> readRows(MultipartFile file, CatalogSheetSpec spec) {
        validateFile(file);
        try (Workbook workbook = openWorkbook(file)) {
            Sheet sheet = workbook.getSheet(SHEET_INPUT);
            if (sheet == null) {
                throw single("Không tìm thấy sheet '" + SHEET_INPUT + "', hãy dùng file mẫu tải từ hệ thống");
            }
            DataFormatter formatter = new DataFormatter();
            FormulaEvaluator evaluator = workbook.getCreationHelper().createFormulaEvaluator();
            List<CatalogRow> rows = new ArrayList<>();
            List<ImportError> errors = new ArrayList<>();
            for (int index = 1; index <= sheet.getLastRowNum(); index++) {
                Row row = sheet.getRow(index);
                String name = text(row, 0, formatter, evaluator);
                String aliases = spec.withAliases() ? text(row, 1, formatter, evaluator) : null;
                if (name == null && aliases == null) {
                    continue;
                }
                int rowNumber = index + 1;
                if (name == null) {
                    errors.add(new ImportError(SHEET_INPUT, rowNumber, COLUMN_NAME, "Thiếu tên " + spec.itemLabel()));
                    continue;
                }
                rows.add(new CatalogRow(rowNumber, name, splitAliases(aliases)));
            }
            if (!errors.isEmpty()) {
                throw new ExcelImportValidationException(errors);
            }
            if (rows.isEmpty()) {
                throw single("Sheet '" + SHEET_INPUT + "' chưa có dòng dữ liệu nào");
            }
            if (rows.size() > MAX_ROWS) {
                throw single("Mỗi lần chỉ nhập tối đa " + MAX_ROWS + " dòng");
            }
            return rows;
        } catch (IOException exception) {
            throw invalidFormat();
        }
    }

    public static ExcelImportValidationException saveFailed() {
        return single("Dữ liệu vừa bị thay đổi bởi người khác nên chưa lưu được, hãy thử lại");
    }

    static List<String> splitAliases(String value) {
        if (value == null) {
            return List.of();
        }
        return Arrays.stream(value.split(ALIAS_SEPARATOR))
                .map(String::strip)
                .filter(alias -> !alias.isEmpty())
                .toList();
    }

    private static void buildGuide(Sheet sheet, CellStyle header, CatalogSheetSpec spec) {
        List<String> lines = new ArrayList<>();
        lines.add("Nhập mỗi " + spec.itemLabel() + " trên một dòng ở sheet '" + SHEET_INPUT
                + "', bắt đầu từ dòng 2. Không sửa dòng tiêu đề.");
        lines.add("Cột '" + HEADER_NAME + "' bắt buộc, phải có chữ hoặc số và tối đa " + spec.maxNameLength() + " ký tự.");
        if (spec.withAliases()) {
            lines.add("Cột Alias ghi các tên gọi khác, cách nhau bằng dấu chấm phẩy. Ví dụ: flour; bột. Có thể để trống.");
        }
        lines.add("Tên đã có trong hệ thống (không phân biệt hoa thường và dấu) sẽ được bỏ qua"
                + (spec.withAliases() ? ", nhưng các alias mới ở dòng đó vẫn được thêm." : "."));
        if (spec.withStatus()) {
            lines.add(capitalize(spec.itemLabel()) + " do AI tạo đang chờ duyệt sẽ được duyệt khi có tên trong file.");
        }
        lines.add("Sheet '" + SHEET_EXISTING + "' liệt kê dữ liệu hiện có để tham khảo, hệ thống không đọc sheet này.");
        lines.add("Nếu file có lỗi, hệ thống trả danh sách lỗi theo dòng và không lưu dữ liệu nào.");
        lines.add("Mỗi lần nhập tối đa " + MAX_ROWS + " dòng, file .xlsx tối đa 5MB.");

        Row title = sheet.createRow(0);
        Cell titleCell = title.createCell(0);
        titleCell.setCellValue("HƯỚNG DẪN NHẬP " + spec.itemLabel().toUpperCase(Locale.ROOT));
        titleCell.setCellStyle(header);
        for (int i = 0; i < lines.size(); i++) {
            sheet.createRow(i + 2).createCell(0).setCellValue((i + 1) + ". " + lines.get(i));
        }
        sheet.setColumnWidth(0, 120 * 256);
    }

    private static void buildExisting(Sheet sheet, CellStyle header, CatalogSheetSpec spec,
                                      List<? extends CatalogExistingItem<?>> existing) {
        writeHeader(sheet, header, headers(spec, true));
        int index = 1;
        for (CatalogExistingItem<?> item : existing) {
            Row row = sheet.createRow(index++);
            int column = 0;
            row.createCell(column++).setCellValue(item.name());
            if (spec.withAliases()) {
                row.createCell(column++).setCellValue(String.join(ALIAS_SEPARATOR + " ", item.aliases()));
            }
            if (spec.withStatus()) {
                row.createCell(column).setCellValue(item.published() ? "Đã duyệt" : "Chờ duyệt");
            }
        }
        sheet.createFreezePane(0, 1);
        sheet.protectSheet("");
    }

    private static List<String> headers(CatalogSheetSpec spec, boolean withStatusColumn) {
        List<String> headers = new ArrayList<>();
        headers.add(HEADER_NAME);
        if (spec.withAliases()) {
            headers.add(HEADER_ALIASES);
        }
        if (withStatusColumn && spec.withStatus()) {
            headers.add(HEADER_STATUS);
        }
        return headers;
    }

    private static void writeHeader(Sheet sheet, CellStyle style, List<String> headers) {
        Row row = sheet.createRow(0);
        for (int i = 0; i < headers.size(); i++) {
            Cell cell = row.createCell(i);
            cell.setCellValue(headers.get(i));
            cell.setCellStyle(style);
            sheet.setColumnWidth(i, (i == 0 ? 40 : 50) * 256);
        }
    }

    private static CellStyle headerStyle(XSSFWorkbook workbook) {
        XSSFFont font = workbook.createFont();
        font.setBold(true);
        font.setColor(color(HEADER_TEXT));
        XSSFCellStyle style = workbook.createCellStyle();
        style.setFont(font);
        style.setFillForegroundColor(color(HEADER_FILL));
        style.setFillPattern(FillPatternType.SOLID_FOREGROUND);
        return style;
    }

    private static XSSFColor color(String hex) {
        return new XSSFColor(HexFormat.of().parseHex(hex));
    }

    private static String text(Row row, int column, DataFormatter formatter, FormulaEvaluator evaluator) {
        if (row == null) {
            return null;
        }
        Cell cell = row.getCell(column);
        if (cell == null) {
            return null;
        }
        String value;
        try {
            value = formatter.formatCellValue(cell, evaluator);
        } catch (RuntimeException exception) {
            value = formatter.formatCellValue(cell);
        }
        value = value == null ? null : value.strip();
        return value == null || value.isEmpty() ? null : value;
    }

    private static void validateFile(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw single("File rỗng hoặc chưa được chọn");
        }
        String name = file.getOriginalFilename();
        if (name == null || !name.toLowerCase(Locale.ROOT).endsWith(".xlsx")) {
            throw single("Chỉ hỗ trợ file Excel định dạng .xlsx");
        }
        if (file.getSize() > ExcelImportLimits.MAX_FILE_SIZE_BYTES) {
            throw single("Dung lượng file tối đa 5MB");
        }
    }

    private static Workbook openWorkbook(MultipartFile file) {
        try (InputStream in = file.getInputStream()) {
            return new XSSFWorkbook(in);
        } catch (IOException | RuntimeException exception) {
            throw invalidFormat();
        }
    }

    private static String capitalize(String value) {
        return value.isEmpty() ? value : value.substring(0, 1).toUpperCase(Locale.ROOT) + value.substring(1);
    }

    private static ExcelImportValidationException invalidFormat() {
        return single("File không đúng định dạng Excel (.xlsx) hoặc đã bị hỏng");
    }

    private static ExcelImportValidationException single(String message) {
        return new ExcelImportValidationException(List.of(ImportError.ofFile(message)));
    }
}
