package com.manhnv.capstonebakerai.recipe.service.excel;

import com.manhnv.capstonebakerai.catalog.entity.Ingredient;
import com.manhnv.capstonebakerai.catalog.entity.RecipeCategory;
import com.manhnv.capstonebakerai.catalog.entity.Tool;
import com.manhnv.capstonebakerai.recipe.enums.DifficultyEnum;
import com.manhnv.capstonebakerai.recipe.enums.RecipeStepType;
import com.manhnv.capstonebakerai.catalog.repository.IngredientRepository;
import com.manhnv.capstonebakerai.catalog.repository.RecipeCategoryRepository;
import com.manhnv.capstonebakerai.catalog.repository.ToolRepository;
import com.manhnv.capstonebakerai.catalog.enums.CatalogStatus;
import com.manhnv.capstonebakerai.catalog.entity.MeasurementUnit;
import com.manhnv.capstonebakerai.catalog.repository.MeasurementUnitRepository;
import lombok.RequiredArgsConstructor;
import org.apache.poi.ss.usermodel.BorderFormatting;
import org.apache.poi.ss.usermodel.BorderStyle;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.ConditionalFormattingRule;
import org.apache.poi.ss.usermodel.DataValidation;
import org.apache.poi.ss.usermodel.DataValidationConstraint;
import org.apache.poi.ss.usermodel.DataValidationHelper;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.HorizontalAlignment;
import org.apache.poi.ss.usermodel.Name;
import org.apache.poi.ss.usermodel.PageMargin;
import org.apache.poi.ss.usermodel.PaperSize;
import org.apache.poi.ss.usermodel.PatternFormatting;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.SheetConditionalFormatting;
import org.apache.poi.ss.usermodel.VerticalAlignment;
import org.apache.poi.ss.util.CellAddress;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.ss.util.CellRangeAddressList;
import org.apache.poi.ss.util.CellReference;
import org.apache.poi.xssf.usermodel.XSSFCellStyle;
import org.apache.poi.xssf.usermodel.XSSFColor;
import org.apache.poi.xssf.usermodel.XSSFFont;
import org.apache.poi.xssf.usermodel.XSSFRichTextString;
import org.apache.poi.xssf.usermodel.XSSFSheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

import static com.manhnv.capstonebakerai.recipe.service.excel.RecipeSheetLayout.*;

@Service
@RequiredArgsConstructor
public class RecipeExcelTemplateService {

    private static final List<String> GUIDE_LINES = List.of(
            "1. Mỗi món = 1 sheet. Chuột phải sheet 'MAU' → Move or Copy → tick Create a copy, rồi đổi tên sheet theo tên món.",
            "2. Điền phần THÔNG TIN (dòng 1–6), sau đó điền bảng CÁC BƯỚC (từ dòng 10).",
            "3. Một bước dùng nhiều nguyên liệu/dụng cụ: ghi tiếp ở các dòng ngay bên dưới, để trống cột 'Bước' và các cột B–E.",
            "4. Số bước phải liên tục và tăng dần: 1, 2, 3...",
            "5. Mọi nguyên liệu phải nằm trong một bước. Hệ thống tự cộng danh sách nguyên liệu tổng từ các bước.",
            "6. Đơn vị chọn trong danh sách hoặc gõ tên gọi khác (ví dụ gram cho g), có thể để trống. Một nguyên liệu nên dùng một đơn vị trong cả công thức; hệ thống chỉ tự đổi được giữa các đơn vị cùng loại (g và kg, ml và l), không đổi g sang ml.",
            "7. Nguyên liệu, dụng cụ bắt buộc có số lượng. Số thập phân có thể ghi 0.5 hoặc 0,5.",
            "8. Có thể gõ tên gọi khác (alias) của nguyên liệu nếu không thấy trong danh sách chọn.",
            "9. Không sửa vị trí các ô tiêu đề (THÔNG TIN, CÁC BƯỚC, dòng tiêu đề bảng) và các nhãn ở cột A.",
            "10. Tên công thức không được trùng giữa các sheet và không trùng công thức bạn đã có trên hệ thống.",
            "11. Không cần xóa sheet 'MAU', hệ thống tự bỏ qua. Mỗi file tối đa "
                    + MAX_RECIPE_SHEETS + " công thức, dung lượng tối đa 5MB.",
            "12. Công thức sau khi import ở trạng thái DRAFT, hãy kiểm tra lại trên web trước khi publish.");

    private static final int[] STEP_COLUMN_WIDTHS = {16, 50, 12, 17, 26, 26, 12, 11, 22, 24, 11, 22};

    private static final String FONT_NAME = "Arial";
    private static final String WHITE = "FFFFFF";
    private static final String TEXT = "3B2F2A";
    private static final String MUTED = "8A7B70";
    private static final String GRID = "DDD0C3";
    private static final String BROWN = "6B4423";
    private static final String CREAM = "FBF6EF";
    private static final String STEP_ROW_FILL = "FBF1E3";
    private static final String MISSING_FILL = "F8CFC9";
    private static final String REQUIRED_RED = "C0392B";

    private static final int GUIDE_CHARS_PER_LINE = 125;
    private static final Set<Integer> REQUIRED_COLUMNS = Set.of(COL_STEP, COL_INSTRUCTION, COL_STEP_TYPE,
            COL_INGREDIENT_QUANTITY, COL_TOOL_QUANTITY);
    private static final Set<Integer> CENTERED_COLUMNS = Set.of(COL_STEP, COL_DURATION, COL_STEP_TYPE,
            COL_INGREDIENT_QUANTITY, COL_INGREDIENT_UNIT, COL_TOOL_QUANTITY);

    private static final List<String> QUICK_TIPS = List.of(
            "CÁCH ĐIỀN NHANH",
            "•  Cột có dấu * là bắt buộc. Số lượng bắt buộc khi đã có tên.",
            "•  Dòng có số bước được tô nền: đó là đầu một bước mới.",
            "•  Thêm nguyên liệu, dụng cụ: ghi dòng dưới, để trống cột A–E.",
            "•  Ô tô đỏ là ô còn thiếu dữ liệu.");

    private final RecipeCategoryRepository categoryRepository;
    private final IngredientRepository ingredientRepository;
    private final ToolRepository toolRepository;
    private final MeasurementUnitRepository unitRepository;

    @Transactional(readOnly = true)
    public byte[] buildTemplate() {
        return build(
                categoryRepository.findAllByOrderByNameAscIdAsc().stream().map(RecipeCategory::getName).toList(),
                ingredientRepository.findAllByStatusOrderByNameAscIdAsc(CatalogStatus.PUBLISHED).stream().map(Ingredient::getName).toList(),
                toolRepository.findAllByStatusOrderByNameAscIdAsc(CatalogStatus.PUBLISHED).stream().map(Tool::getName).toList(),
                unitRepository.findAllByStatusOrderByNameAscIdAsc(CatalogStatus.PUBLISHED).stream().map(MeasurementUnit::getName).toList());
    }

    public byte[] build(List<String> categories, List<String> ingredients, List<String> tools, List<String> units) {
        try (XSSFWorkbook workbook = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Styles styles = new Styles(workbook);
            XSSFSheet guide = workbook.createSheet(SHEET_GUIDE);
            XSSFSheet template = workbook.createSheet(SHEET_TEMPLATE);
            XSSFSheet masterData = workbook.createSheet(SHEET_MASTER_DATA);

            buildGuide(guide, styles);
            buildMasterData(workbook, masterData, styles, categories, ingredients, tools, units);
            buildRecipeSheet(template, styles, categories, ingredients, tools, units);

            int masterIndex = workbook.getSheetIndex(masterData);
            masterData.protectSheet(UUID.randomUUID().toString());
            workbook.setSheetHidden(masterIndex, true);
            int templateIndex = workbook.getSheetIndex(template);
            workbook.setActiveSheet(templateIndex);
            guide.setSelected(false);
            template.setSelected(true);

            workbook.write(out);
            return out.toByteArray();
        } catch (IOException exception) {
            throw new UncheckedIOException(exception);
        }
    }

    private static void buildGuide(XSSFSheet sheet, Styles styles) {
        sheet.setDisplayGridlines(false);
        sheet.setColumnWidth(0, 125 * 256);
        Row titleRow = sheet.createRow(0);
        titleRow.setHeightInPoints(36);
        Cell title = titleRow.createCell(0);
        title.setCellValue("HƯỚNG DẪN IMPORT CÔNG THỨC");
        title.setCellStyle(styles.banner);
        sheet.createRow(1).setHeightInPoints(8);
        for (int i = 0; i < GUIDE_LINES.size(); i++) {
            String line = GUIDE_LINES.get(i);
            Row row = sheet.createRow(i + 2);
            row.setHeightInPoints(line.length() > GUIDE_CHARS_PER_LINE ? 38 : 24);
            Cell cell = row.createCell(0);
            cell.setCellValue(line);
            cell.setCellStyle(i % 2 == 0 ? styles.guideOdd : styles.guideEven);
        }
        printSetup(sheet, 0);
    }

    private static void buildMasterData(XSSFWorkbook workbook, XSSFSheet sheet, Styles styles, List<String> categories,
                                        List<String> ingredients, List<String> tools, List<String> units) {
        addMasterColumn(workbook, sheet, styles, 0, RANGE_CATEGORIES, categories);
        addMasterColumn(workbook, sheet, styles, 1, RANGE_INGREDIENTS, ingredients);
        addMasterColumn(workbook, sheet, styles, 2, RANGE_TOOLS, tools);
        addMasterColumn(workbook, sheet, styles, 3, RANGE_DIFFICULTY,
                Arrays.stream(DifficultyEnum.values()).map(Enum::name).toList());
        addMasterColumn(workbook, sheet, styles, 4, RANGE_STEP_TYPE,
                Arrays.stream(RecipeStepType.values()).map(Enum::name).toList());
        addMasterColumn(workbook, sheet, styles, 5, RANGE_UNITS, units);
    }

    private static void addMasterColumn(XSSFWorkbook workbook, XSSFSheet sheet, Styles styles, int column,
                                        String rangeName, List<String> values) {
        Cell header = row(sheet, 0).createCell(column);
        header.setCellValue(rangeName);
        header.setCellStyle(styles.header);
        for (int i = 0; i < values.size(); i++) {
            row(sheet, i + 1).createCell(column).setCellValue(values.get(i));
        }
        sheet.setColumnWidth(column, 32 * 256);
        String letter = CellReference.convertNumToColString(column);
        int lastRow = Math.max(values.size(), 1) + 1;
        Name name = workbook.createName();
        name.setNameName(rangeName);
        name.setRefersToFormula("'" + SHEET_MASTER_DATA + "'!$" + letter + "$2:$" + letter + "$" + lastRow);
    }

    private static void buildRecipeSheet(XSSFSheet sheet, Styles styles, List<String> categories,
                                         List<String> ingredients, List<String> tools, List<String> units) {
        sheet.setDisplayGridlines(false);
        for (int c = 0; c < STEP_COLUMN_WIDTHS.length; c++) {
            sheet.setColumnWidth(c, STEP_COLUMN_WIDTHS[c] * 256);
        }

        band(sheet, INFO_TITLE_ROW, 0, STEP_COLUMN_COUNT - 1, INFO_TITLE, styles.banner);
        row(sheet, INFO_TITLE_ROW).setHeightInPoints(28);
        infoRow(sheet, styles, TITLE_ROW, LABEL_TITLE, "Bánh mì bơ tỏi", "Bắt buộc, không trùng tên công thức đã có");
        infoRow(sheet, styles, DESCRIPTION_ROW, LABEL_DESCRIPTION, "Công thức mẫu minh họa cách nhập liệu", "Có thể để trống");
        infoRow(sheet, styles, CATEGORY_ROW, LABEL_CATEGORY, first(categories, 0), "Bắt buộc, chọn trong danh sách");
        infoRow(sheet, styles, DIFFICULTY_ROW, LABEL_DIFFICULTY, DifficultyEnum.EASY.name(),
                "Bắt buộc: EASY = dễ, MEDIUM = vừa, HARD = khó");
        infoRow(sheet, styles, SERVINGS_ROW, LABEL_SERVINGS, null, "Bắt buộc, số nguyên lớn hơn 0");
        row(sheet, SERVINGS_ROW).getCell(VALUE_COLUMN).setCellValue(4);
        for (int i = 0; i < QUICK_TIPS.size(); i++) {
            band(sheet, TITLE_ROW + i, COL_INGREDIENT_QUANTITY, STEP_COLUMN_COUNT - 1, QUICK_TIPS.get(i),
                    i == 0 ? styles.tipTitle : styles.tip);
        }
        row(sheet, SERVINGS_ROW + 1).setHeightInPoints(8);

        listValidation(sheet, RANGE_CATEGORIES, new CellRangeAddressList(CATEGORY_ROW, CATEGORY_ROW, VALUE_COLUMN, VALUE_COLUMN), true);
        listValidation(sheet, RANGE_DIFFICULTY, new CellRangeAddressList(DIFFICULTY_ROW, DIFFICULTY_ROW, VALUE_COLUMN, VALUE_COLUMN), true);
        numberValidation(sheet, true, DataValidationConstraint.OperatorType.GREATER_THAN,
                new CellRangeAddressList(SERVINGS_ROW, SERVINGS_ROW, VALUE_COLUMN, VALUE_COLUMN),
                "Khẩu phần phải là số nguyên lớn hơn 0");

        band(sheet, STEPS_TITLE_ROW, COL_STEP, COL_STEP_NOTE, STEPS_TITLE, styles.stepGroup.band);
        band(sheet, STEPS_TITLE_ROW, COL_INGREDIENT, COL_INGREDIENT_NOTE, "NGUYÊN LIỆU", styles.ingredientGroup.band);
        band(sheet, STEPS_TITLE_ROW, COL_TOOL, COL_TOOL_NOTE, "DỤNG CỤ", styles.toolGroup.band);
        row(sheet, STEPS_TITLE_ROW).setHeightInPoints(24);
        Row header = row(sheet, STEP_HEADER_ROW);
        header.setHeightInPoints(34);
        for (int c = 0; c < STEP_HEADERS.size(); c++) {
            Cell cell = header.createCell(c);
            XSSFRichTextString text = new XSSFRichTextString(STEP_HEADERS.get(c));
            if (REQUIRED_COLUMNS.contains(c)) {
                text.applyFont(styles.bold);
                text.append(" *", styles.requiredMark);
            }
            cell.setCellValue(text);
            cell.setCellStyle(styles.group(c).header);
        }
        for (int r = STEP_FIRST_DATA_ROW; r <= STEP_LAST_INPUT_ROW; r++) {
            Row inputRow = row(sheet, r);
            for (int c = 0; c < STEP_COLUMN_COUNT; c++) {
                inputRow.createCell(c).setCellStyle(CENTERED_COLUMNS.contains(c) ? styles.inputCenter : styles.input);
            }
        }

        String ingredient1 = pick(ingredients, "bột mì", null);
        String ingredient2 = pick(ingredients, "men", ingredient1);
        String tool1 = pick(tools, "tô", null);
        String tool2 = pick(tools, "lò nướng", tool1);
        String unit = units.contains("g") ? "g" : "gram";
        Row step1 = row(sheet, STEP_FIRST_DATA_ROW);
        set(step1, COL_STEP, 1);
        set(step1, COL_INSTRUCTION, "Trộn đều bột và men nở trong âu lớn");
        set(step1, COL_DURATION, 15);
        set(step1, COL_STEP_TYPE, RecipeStepType.PREPARATION.name());
        set(step1, COL_STEP_NOTE, "Nhào tới khi mịn");
        if (ingredient1 != null) {
            set(step1, COL_INGREDIENT, ingredient1);
            set(step1, COL_INGREDIENT_QUANTITY, 300);
            set(step1, COL_INGREDIENT_UNIT, unit);
            set(step1, COL_INGREDIENT_NOTE, "Rây mịn");
        }
        if (tool1 != null) {
            set(step1, COL_TOOL, tool1);
            set(step1, COL_TOOL_QUANTITY, 1);
        }
        if (ingredient2 != null) {
            Row extra = row(sheet, STEP_FIRST_DATA_ROW + 1);
            set(extra, COL_INGREDIENT, ingredient2);
            set(extra, COL_INGREDIENT_QUANTITY, 5);
            set(extra, COL_INGREDIENT_UNIT, unit);
        }
        Row step2 = row(sheet, STEP_FIRST_DATA_ROW + 2);
        set(step2, COL_STEP, 2);
        set(step2, COL_INSTRUCTION, "Nướng ở 180°C");
        set(step2, COL_DURATION, 20);
        set(step2, COL_STEP_TYPE, RecipeStepType.COOKING.name());
        if (tool2 != null) {
            set(step2, COL_TOOL, tool2);
            set(step2, COL_TOOL_QUANTITY, 1);
            set(step2, COL_TOOL_NOTE, "Làm nóng trước");
        }
        listValidation(sheet, RANGE_STEP_TYPE, stepColumn(COL_STEP_TYPE), true);
        listValidation(sheet, RANGE_INGREDIENTS, stepColumn(COL_INGREDIENT), false);
        listValidation(sheet, RANGE_UNITS, stepColumn(COL_INGREDIENT_UNIT), false);
        listValidation(sheet, RANGE_TOOLS, stepColumn(COL_TOOL), true);
        numberValidation(sheet, true, DataValidationConstraint.OperatorType.GREATER_THAN, stepColumn(COL_STEP),
                "Số bước phải là số nguyên lớn hơn 0");
        numberValidation(sheet, true, DataValidationConstraint.OperatorType.GREATER_OR_EQUAL, stepColumn(COL_DURATION),
                "Thời gian phải là số nguyên lớn hơn hoặc bằng 0");
        numberValidation(sheet, false, DataValidationConstraint.OperatorType.GREATER_THAN,
                stepColumn(COL_INGREDIENT_QUANTITY), "Số lượng phải lớn hơn 0");
        numberValidation(sheet, false, DataValidationConstraint.OperatorType.GREATER_THAN,
                stepColumn(COL_TOOL_QUANTITY), "Số lượng phải lớn hơn 0");

        highlightMissing(sheet);
        highlightStepRows(sheet);
        sheet.createFreezePane(0, STEP_FIRST_DATA_ROW);
        sheet.setActiveCell(new CellAddress(TITLE_ROW, VALUE_COLUMN));
        printSetup(sheet, STEP_HEADER_ROW);
    }

    private static void highlightStepRows(XSSFSheet sheet) {
        SheetConditionalFormatting formatting = sheet.getSheetConditionalFormatting();
        String firstCell = "$A" + (STEP_FIRST_DATA_ROW + 1);
        ConditionalFormattingRule rule = formatting.createConditionalFormattingRule("LEN(TRIM(" + firstCell + "))>0");
        PatternFormatting fill = rule.createPatternFormatting();
        fill.setFillBackgroundColor(color(STEP_ROW_FILL));
        fill.setFillPattern(PatternFormatting.SOLID_FOREGROUND);
        BorderFormatting border = rule.createBorderFormatting();
        border.setBorderTop(BorderStyle.THIN);
        border.setTopBorderColor(color(BROWN));
        formatting.addConditionalFormatting(new CellRangeAddress[]{
                new CellRangeAddress(STEP_FIRST_DATA_ROW, STEP_LAST_INPUT_ROW, 0, STEP_COLUMN_COUNT - 1)}, rule);
    }

    private static void highlightMissing(XSSFSheet sheet) {
        int first = STEP_FIRST_DATA_ROW + 1;
        for (int r : new int[]{TITLE_ROW, CATEGORY_ROW, DIFFICULTY_ROW, SERVINGS_ROW}) {
            missingRule(sheet, "LEN(TRIM($B$" + (r + 1) + "))=0", new CellRangeAddress(r, r, VALUE_COLUMN, VALUE_COLUMN));
        }
        missingRule(sheet, "AND(LEN(TRIM($A" + first + "))>0,LEN(TRIM($B" + first + "))=0)", stepCells(COL_INSTRUCTION));
        missingRule(sheet, "AND(LEN(TRIM($A" + first + "))>0,LEN(TRIM($D" + first + "))=0)", stepCells(COL_STEP_TYPE));
        missingRule(sheet, "AND(LEN(TRIM($F" + first + "))>0,LEN(TRIM($G" + first + "))=0)", stepCells(COL_INGREDIENT_QUANTITY));
        missingRule(sheet, "AND(LEN(TRIM($J" + first + "))>0,LEN(TRIM($K" + first + "))=0)", stepCells(COL_TOOL_QUANTITY));
    }

    private static void missingRule(XSSFSheet sheet, String formula, CellRangeAddress range) {
        SheetConditionalFormatting formatting = sheet.getSheetConditionalFormatting();
        ConditionalFormattingRule rule = formatting.createConditionalFormattingRule(formula);
        PatternFormatting fill = rule.createPatternFormatting();
        fill.setFillBackgroundColor(color(MISSING_FILL));
        fill.setFillPattern(PatternFormatting.SOLID_FOREGROUND);
        formatting.addConditionalFormatting(new CellRangeAddress[]{range}, rule);
    }

    private static CellRangeAddress stepCells(int column) {
        return new CellRangeAddress(STEP_FIRST_DATA_ROW, STEP_LAST_INPUT_ROW, column, column);
    }

    private static CellRangeAddressList stepColumn(int column) {
        return new CellRangeAddressList(STEP_FIRST_DATA_ROW, STEP_LAST_INPUT_ROW, column, column);
    }

    private static void listValidation(Sheet sheet, String rangeName, CellRangeAddressList range, boolean strict) {
        DataValidationHelper helper = sheet.getDataValidationHelper();
        DataValidation validation = helper.createValidation(helper.createFormulaListConstraint(rangeName), range);
        validation.setSuppressDropDownArrow(true);
        validation.setShowErrorBox(true);
        validation.setErrorStyle(strict ? DataValidation.ErrorStyle.STOP : DataValidation.ErrorStyle.WARNING);
        validation.createErrorBox("Giá trị không có trong danh sách", strict
                ? "Hãy chọn một giá trị trong danh sách"
                : "Giá trị không có trong danh sách. Bạn vẫn có thể giữ nếu đây là tên gọi khác của nguyên liệu");
        sheet.addValidationData(validation);
    }

    private static void numberValidation(Sheet sheet, boolean integer, int operator, CellRangeAddressList range,
                                         String message) {
        DataValidationHelper helper = sheet.getDataValidationHelper();
        DataValidationConstraint constraint = integer
                ? helper.createIntegerConstraint(operator, "0", null)
                : helper.createDecimalConstraint(operator, "0", null);
        DataValidation validation = helper.createValidation(constraint, range);
        validation.setShowErrorBox(true);
        validation.setErrorStyle(DataValidation.ErrorStyle.STOP);
        validation.createErrorBox("Giá trị không hợp lệ", message);
        sheet.addValidationData(validation);
    }

    private static void infoRow(Sheet sheet, Styles styles, int rowIndex, String label, String value, String hint) {
        Row row = row(sheet, rowIndex);
        row.setHeightInPoints(21);
        Cell labelCell = row.createCell(LABEL_COLUMN);
        labelCell.setCellValue(label);
        labelCell.setCellStyle(styles.label);
        Cell valueCell = row.createCell(VALUE_COLUMN);
        valueCell.setCellStyle(styles.input);
        if (value != null) {
            valueCell.setCellValue(value);
        }
        band(sheet, rowIndex, VALUE_COLUMN + 1, COL_STEP_NOTE, hint, styles.hint);
    }

    /** Writes text into a merged run of cells on one row, styling every cell so borders and fill stay complete. */
    private static void band(Sheet sheet, int rowIndex, int firstColumn, int lastColumn, String text, CellStyle style) {
        Row row = row(sheet, rowIndex);
        for (int c = firstColumn; c <= lastColumn; c++) {
            row.createCell(c).setCellStyle(style);
        }
        row.getCell(firstColumn).setCellValue(text);
        sheet.addMergedRegion(new CellRangeAddress(rowIndex, rowIndex, firstColumn, lastColumn));
    }

    private static void printSetup(XSSFSheet sheet, int repeatRow) {
        sheet.getPrintSetup().setLandscape(true);
        sheet.getPrintSetup().setPaperSize(PaperSize.A4_PAPER);
        sheet.setFitToPage(true);
        sheet.getPrintSetup().setFitWidth((short) 1);
        sheet.getPrintSetup().setFitHeight((short) 0);
        sheet.setMargin(PageMargin.LEFT, 0.4);
        sheet.setMargin(PageMargin.RIGHT, 0.4);
        sheet.setRepeatingRows(new CellRangeAddress(repeatRow, repeatRow, -1, -1));
    }

    private static XSSFColor color(String hex) {
        return new XSSFColor(HexFormat.of().parseHex(hex));
    }

    private static void set(Row row, int column, String value) {
        cell(row, column).setCellValue(value);
    }

    private static void set(Row row, int column, double value) {
        cell(row, column).setCellValue(value);
    }

    private static Cell cell(Row row, int column) {
        Cell cell = row.getCell(column);
        return cell != null ? cell : row.createCell(column);
    }

    private static Row row(Sheet sheet, int index) {
        Row row = sheet.getRow(index);
        return row != null ? row : sheet.createRow(index);
    }

    private static String first(List<String> values, int index) {
        if (values.isEmpty()) {
            return null;
        }
        return values.size() > index ? values.get(index) : values.get(0);
    }

    /** The sample reads best with a matching item, so prefer one whose name starts with the keyword. */
    private static String pick(List<String> values, String keyword, String exclude) {
        List<String> candidates = values.stream().filter(value -> !value.equals(exclude)).toList();
        return candidates.stream()
                .filter(value -> value.toLowerCase(Locale.ROOT).startsWith(keyword))
                .findFirst()
                .orElseGet(() -> first(candidates, 0));
    }

    private record ColumnGroup(CellStyle band, CellStyle header) {
    }

    private static final class Styles {
        private final XSSFWorkbook workbook;
        private final XSSFFont bold;
        private final XSSFFont requiredMark;
        private final CellStyle banner;
        private final CellStyle header;
        private final CellStyle label;
        private final CellStyle hint;
        private final CellStyle tipTitle;
        private final CellStyle tip;
        private final CellStyle input;
        private final CellStyle inputCenter;
        private final CellStyle guideOdd;
        private final CellStyle guideEven;
        private final ColumnGroup stepGroup;
        private final ColumnGroup ingredientGroup;
        private final ColumnGroup toolGroup;

        Styles(XSSFWorkbook workbook) {
            this.workbook = workbook;
            XSSFFont normal = font(10, TEXT, false, false);
            bold = font(10, TEXT, true, false);
            requiredMark = font(10, REQUIRED_RED, true, false);

            banner = style(font(14, WHITE, true, false), BROWN, null, HorizontalAlignment.LEFT, 1);
            label = style(bold, "F3E7D9", GRID, HorizontalAlignment.LEFT, 1);
            hint = style(font(9, MUTED, false, true), null, null, HorizontalAlignment.LEFT, 1);
            tipTitle = style(font(10, BROWN, true, false), CREAM, null, HorizontalAlignment.LEFT, 1);
            tip = style(font(9, TEXT, false, false), CREAM, null, HorizontalAlignment.LEFT, 1);
            input = style(normal, null, GRID, HorizontalAlignment.LEFT, 0);
            inputCenter = style(normal, null, GRID, HorizontalAlignment.CENTER, 0);
            guideOdd = style(normal, CREAM, GRID, HorizontalAlignment.LEFT, 1);
            guideEven = style(normal, WHITE, GRID, HorizontalAlignment.LEFT, 1);

            stepGroup = group(BROWN, "F3E7D9");
            ingredientGroup = group("B5651D", "FBE6CC");
            toolGroup = group("56745A", "E1ECE0");
            header = stepGroup.header;
        }

        ColumnGroup group(int column) {
            if (column < COL_INGREDIENT) {
                return stepGroup;
            }
            return column < COL_TOOL ? ingredientGroup : toolGroup;
        }

        private ColumnGroup group(String bandColor, String headerColor) {
            return new ColumnGroup(
                    style(font(11, WHITE, true, false), bandColor, null, HorizontalAlignment.LEFT, 1),
                    style(bold, headerColor, GRID, HorizontalAlignment.CENTER, 0));
        }

        private XSSFFont font(int size, String hex, boolean isBold, boolean italic) {
            XSSFFont font = workbook.createFont();
            font.setFontName(FONT_NAME);
            font.setFontHeightInPoints((short) size);
            font.setColor(color(hex));
            font.setBold(isBold);
            font.setItalic(italic);
            return font;
        }

        private CellStyle style(XSSFFont font, String fill, String borderColor, HorizontalAlignment alignment, int indent) {
            XSSFCellStyle style = workbook.createCellStyle();
            style.setFont(font);
            style.setAlignment(alignment);
            style.setIndention((short) indent);
            style.setVerticalAlignment(VerticalAlignment.CENTER);
            style.setWrapText(true);
            if (fill != null) {
                style.setFillForegroundColor(color(fill));
                style.setFillPattern(FillPatternType.SOLID_FOREGROUND);
            }
            if (borderColor != null) {
                style.setBorderTop(BorderStyle.THIN);
                style.setBorderBottom(BorderStyle.THIN);
                style.setBorderLeft(BorderStyle.THIN);
                style.setBorderRight(BorderStyle.THIN);
                XSSFColor border = color(borderColor);
                style.setTopBorderColor(border);
                style.setBottomBorderColor(border);
                style.setLeftBorderColor(border);
                style.setRightBorderColor(border);
            }
            return style;
        }
    }
}
