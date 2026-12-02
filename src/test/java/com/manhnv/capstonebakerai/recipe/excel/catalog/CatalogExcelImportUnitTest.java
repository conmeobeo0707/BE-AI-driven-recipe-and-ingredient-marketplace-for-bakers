package com.manhnv.capstonebakerai.recipe.excel.catalog;

import com.manhnv.capstonebakerai.recipe.entity.Ingredient;
import com.manhnv.capstonebakerai.recipe.entity.RecipeCategory;
import com.manhnv.capstonebakerai.recipe.entity.Tool;
import com.manhnv.capstonebakerai.recipe.enums.CatalogStatus;
import com.manhnv.capstonebakerai.recipe.excel.ExcelImportValidationException;
import com.manhnv.capstonebakerai.recipe.excel.dto.ImportError;
import com.manhnv.capstonebakerai.recipe.excel.catalog.dto.CatalogImportResultResponse;
import com.manhnv.capstonebakerai.recipe.ingredientalias.entity.IngredientAlias;
import com.manhnv.capstonebakerai.recipe.ingredientalias.repository.IngredientAliasRepository;
import com.manhnv.capstonebakerai.recipe.ingredientalias.service.IngredientNormalizer;
import com.manhnv.capstonebakerai.recipe.repository.IngredientRepository;
import com.manhnv.capstonebakerai.recipe.repository.RecipeCategoryRepository;
import com.manhnv.capstonebakerai.recipe.repository.ToolRepository;
import com.manhnv.capstonebakerai.recipe.unit.entity.MeasurementUnit;
import com.manhnv.capstonebakerai.recipe.unit.entity.MeasurementUnitAlias;
import com.manhnv.capstonebakerai.recipe.unit.repository.MeasurementUnitAliasRepository;
import com.manhnv.capstonebakerai.recipe.unit.repository.MeasurementUnitRepository;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.mock.web.MockMultipartFile;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyIterable;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class CatalogExcelImportUnitTest {

    private final IngredientNormalizer normalizer = new IngredientNormalizer();
    private final CatalogImportPlanner planner = new CatalogImportPlanner(normalizer);

    private final IngredientRepository ingredientRepository = mock(IngredientRepository.class);
    private final IngredientAliasRepository ingredientAliasRepository = mock(IngredientAliasRepository.class);
    private final MeasurementUnitRepository unitRepository = mock(MeasurementUnitRepository.class);
    private final MeasurementUnitAliasRepository unitAliasRepository = mock(MeasurementUnitAliasRepository.class);
    private final ToolRepository toolRepository = mock(ToolRepository.class);
    private final RecipeCategoryRepository categoryRepository = mock(RecipeCategoryRepository.class);

    private final IngredientExcelService ingredientService =
            new IngredientExcelService(ingredientRepository, ingredientAliasRepository, normalizer, planner);
    private final MeasurementUnitExcelService unitService =
            new MeasurementUnitExcelService(unitRepository, unitAliasRepository, normalizer, planner);
    private final ToolExcelService toolService = new ToolExcelService(toolRepository, planner);
    private final RecipeCategoryExcelService categoryService = new RecipeCategoryExcelService(categoryRepository, planner);

    private final Ingredient flour = Ingredient.builder().id(UUID.randomUUID()).name("Bột mì").build();
    private final Ingredient vanilla = Ingredient.builder().id(UUID.randomUUID()).name("Vani")
            .status(CatalogStatus.AI_GENERATED).build();
    private final Ingredient sugar = Ingredient.builder().id(UUID.randomUUID()).name("Đường").build();
    private final MeasurementUnit gram = MeasurementUnit.builder().id(UUID.randomUUID()).name("g").build();
    private final MeasurementUnit cup = MeasurementUnit.builder().id(UUID.randomUUID()).name("cốc").build();
    private final Tool bowl = Tool.builder().id(UUID.randomUUID()).name("Tô trộn").build();
    private final Tool whisk = Tool.builder().id(UUID.randomUUID()).name("Phới lồng").status(CatalogStatus.AI_GENERATED).build();
    private final RecipeCategory bread = RecipeCategory.builder().id(UUID.randomUUID()).name("Bánh mì").build();

    @BeforeEach
    void setUp() {
        when(ingredientRepository.findAllByOrderByNameAscIdAsc()).thenReturn(List.of(flour, sugar, vanilla));
        when(ingredientAliasRepository.findAll()).thenReturn(List.of(
                ingredientAlias(flour, "flour"), ingredientAlias(sugar, "sugar")));
        when(ingredientRepository.saveAndFlush(any())).thenAnswer(inv -> withId(inv.getArgument(0)));
        when(unitRepository.findAllByOrderByNameAscIdAsc()).thenReturn(List.of(gram, cup));
        when(unitAliasRepository.findAll()).thenReturn(List.of(unitAlias(gram, "gram")));
        when(unitRepository.saveAndFlush(any())).thenAnswer(inv -> inv.getArgument(0));
        when(toolRepository.findAllByOrderByNameAscIdAsc()).thenReturn(List.of(bowl, whisk));
        when(toolRepository.saveAndFlush(any())).thenAnswer(inv -> inv.getArgument(0));
        when(categoryRepository.findAllByOrderByNameAscIdAsc()).thenReturn(List.of(bread));
        when(categoryRepository.saveAndFlush(any())).thenAnswer(inv -> inv.getArgument(0));
    }

    @Test
    void IngredientTemplate_UTCID01() throws IOException {
        try (Workbook workbook = open(ingredientService.buildTemplate())) {
            assertThat(sheetNames(workbook)).containsExactly(
                    CatalogExcelSupport.SHEET_GUIDE, CatalogExcelSupport.SHEET_INPUT, CatalogExcelSupport.SHEET_EXISTING);
            assertThat(workbook.getActiveSheetIndex()).isEqualTo(1);
            assertThat(rowValues(workbook.getSheet(CatalogExcelSupport.SHEET_INPUT).getRow(0)))
                    .containsExactly(CatalogExcelSupport.HEADER_NAME, CatalogExcelSupport.HEADER_ALIASES);
            Sheet existing = workbook.getSheet(CatalogExcelSupport.SHEET_EXISTING);
            assertThat(rowValues(existing.getRow(0))).containsExactly(CatalogExcelSupport.HEADER_NAME,
                    CatalogExcelSupport.HEADER_ALIASES, CatalogExcelSupport.HEADER_STATUS);
            assertThat(rowValues(existing.getRow(1))).containsExactly("Bột mì", "flour", "Đã duyệt");
            assertThat(rowValues(existing.getRow(3))).containsExactly("Vani", "", "Chờ duyệt");
            assertThat(existing.getProtect()).isTrue();
        }
    }

    @Test
    void ToolTemplate_UTCID01() throws IOException {
        try (Workbook workbook = open(toolService.buildTemplate())) {
            assertThat(rowValues(workbook.getSheet(CatalogExcelSupport.SHEET_INPUT).getRow(0)))
                    .containsExactly(CatalogExcelSupport.HEADER_NAME);
            assertThat(rowValues(workbook.getSheet(CatalogExcelSupport.SHEET_EXISTING).getRow(2)))
                    .containsExactly("Phới lồng", "Chờ duyệt");
        }
    }

    @Test
    void CategoryTemplate_UTCID01() throws IOException {
        try (Workbook workbook = open(categoryService.buildTemplate())) {
            Sheet existing = workbook.getSheet(CatalogExcelSupport.SHEET_EXISTING);
            assertThat(rowValues(existing.getRow(0))).containsExactly(CatalogExcelSupport.HEADER_NAME);
            assertThat(rowValues(existing.getRow(1))).containsExactly("Bánh mì");
        }
    }

    @Test
    void ImportIngredient_UTCID01() throws IOException {
        CatalogImportResultResponse result = ingredientService.importFile(file(
                row("Bơ", "butter; bơ lạt"),
                row("bot mi", "all purpose flour; flour"),
                row("Vani", null)), false);

        assertThat(result.dryRun()).isFalse();
        assertThat(result.createdCount()).isEqualTo(1);
        assertThat(result.skippedCount()).isEqualTo(1);
        assertThat(result.publishedCount()).isEqualTo(1);
        assertThat(result.aliasesAddedCount()).isEqualTo(3);
        assertThat(result.rows()).extracting(row -> row.name() + ":" + row.action() + ":" + row.aliasesAdded())
                .containsExactly("Bơ:CREATED:[butter, bơ lạt]",
                        "Bột mì:SKIPPED:[all purpose flour]",
                        "Vani:PUBLISHED:[]");

        verify(ingredientAliasRepository).lockNameRegistry();
        ArgumentCaptor<Ingredient> saved = ArgumentCaptor.forClass(Ingredient.class);
        verify(ingredientRepository, times(2)).saveAndFlush(saved.capture());
        assertThat(saved.getAllValues()).extracting(Ingredient::getName).containsExactly("Bơ", "Vani");
        assertThat(saved.getAllValues()).allMatch(ingredient -> ingredient.getStatus() == CatalogStatus.PUBLISHED);

        List<IngredientAlias> aliases = capturedIngredientAliases();
        assertThat(aliases).extracting(IngredientAlias::getAlias).containsExactly("butter", "bơ lạt", "all purpose flour");
        assertThat(aliases).extracting(IngredientAlias::getNormalizedAlias).containsExactly("butter", "bo lat", "all purpose flour");
        assertThat(aliases.get(2).getIngredient()).isSameAs(flour);
    }

    @Test
    void ImportIngredient_UTCID02() throws IOException {
        CatalogImportResultResponse result = ingredientService.importFile(file(row("Bơ", "butter")), true);

        assertThat(result.dryRun()).isTrue();
        assertThat(result.createdCount()).isEqualTo(1);
        verify(ingredientRepository, never()).saveAndFlush(any());
        verify(ingredientAliasRepository, never()).saveAll(anyIterable());
    }

    @Test
    void ImportIngredient_UTCID03() {
        assertErrors(() -> ingredientService.importFile(file(
                        row("Bơ", null),
                        row("bo", null),
                        row("Sữa", "sugar"),
                        row("flour", null),
                        row("Trứng", "egg; egg"),
                        row("Kem", "Bơ"),
                        row("x".repeat(151), null),
                        row("!!!", null)), false),
                "NhapLieu:3:A:Tên 'bo' bị trùng với dòng 2",
                "NhapLieu:4:B:Alias 'sugar' đã thuộc về nguyên liệu 'Đường'",
                "NhapLieu:5:A:Tên 'flour' đang là tên gọi khác của nguyên liệu 'Bột mì'",
                "NhapLieu:6:B:Alias 'egg' bị lặp lại trong cùng dòng",
                "NhapLieu:7:B:Alias 'Bơ' bị trùng với dòng 2",
                "NhapLieu:8:A:Tên '" + "x".repeat(151) + "' không hợp lệ: phải có chữ hoặc số và tối đa 150 ký tự",
                "NhapLieu:9:A:Tên '!!!' không hợp lệ: phải có chữ hoặc số và tối đa 150 ký tự");
        verify(ingredientRepository, never()).saveAndFlush(any());
    }

    @Test
    void ImportIngredient_UTCID04() {
        assertErrors(() -> ingredientService.importFile(file(row(null, "butter"), row("Bơ", null)), false),
                "NhapLieu:2:A:Thiếu tên nguyên liệu");
        verify(ingredientAliasRepository, never()).lockNameRegistry();
    }

    @Test
    void ImportIngredient_UTCID05() {
        doThrow(new DataIntegrityViolationException("duplicate")).when(ingredientRepository).saveAndFlush(any());

        assertErrors(() -> ingredientService.importFile(file(row("Bơ", null)), false),
                "null:null:null:Dữ liệu vừa bị thay đổi bởi người khác nên chưa lưu được, hãy thử lại");
    }

    @Test
    void ImportFile_UTCID01() {
        assertErrors(() -> ingredientService.importFile(new MockMultipartFile("file", "a.xls", null, new byte[]{1}), false),
                "null:null:null:Chỉ hỗ trợ file Excel định dạng .xlsx");
        assertErrors(() -> ingredientService.importFile(new MockMultipartFile("file", "a.xlsx", null, new byte[0]), false),
                "null:null:null:File rỗng hoặc chưa được chọn");
        assertErrors(() -> ingredientService.importFile(new MockMultipartFile("file", "a.xlsx", null, new byte[]{1, 2}), false),
                "null:null:null:File không đúng định dạng Excel (.xlsx) hoặc đã bị hỏng");
    }

    @Test
    void ImportFile_UTCID02() throws IOException {
        MockMultipartFile wrongSheet = workbookFile("Sheet1", List.of());
        assertErrors(() -> ingredientService.importFile(wrongSheet, false),
                "null:null:null:Không tìm thấy sheet 'NhapLieu', hãy dùng file mẫu tải từ hệ thống");
        assertErrors(() -> ingredientService.importFile(file(), false),
                "null:null:null:Sheet 'NhapLieu' chưa có dòng dữ liệu nào");
    }

    @Test
    void ImportFile_UTCID03() {
        Object[][] rows = new Object[CatalogExcelSupport.MAX_ROWS + 1][];
        for (int i = 0; i < rows.length; i++) {
            rows[i] = row("Nguyên liệu " + i, null);
        }
        assertErrors(() -> ingredientService.importFile(file(rows), false),
                "null:null:null:Mỗi lần chỉ nhập tối đa " + CatalogExcelSupport.MAX_ROWS + " dòng");
    }

    @Test
    void ImportUnit_UTCID01() throws IOException {
        CatalogImportResultResponse result = unitService.importFile(file(
                row("ml", "mililit; ML"),
                row("G", "gam")), false);

        assertThat(result.rows()).extracting(row -> row.name() + ":" + row.action() + ":" + row.aliasesAdded())
                .containsExactly("ml:CREATED:[mililit]", "g:SKIPPED:[gam]");
        verify(unitAliasRepository).lockNameRegistry();
        verify(unitRepository, times(1)).saveAndFlush(any());
        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<MeasurementUnitAlias>> captor = ArgumentCaptor.forClass(List.class);
        verify(unitAliasRepository, times(2)).saveAll(captor.capture());
        assertThat(captor.getAllValues().get(1)).singleElement()
                .satisfies(alias -> assertThat(alias.getUnit()).isSameAs(gram));
    }

    @Test
    void ImportUnit_UTCID02() {
        assertErrors(() -> unitService.importFile(file(row("ly", "cốc"), row("x".repeat(51), null)), false),
                "NhapLieu:2:B:Alias 'cốc' đã thuộc về đơn vị 'cốc'",
                "NhapLieu:3:A:Tên '" + "x".repeat(51) + "' không hợp lệ: phải có chữ hoặc số và tối đa 50 ký tự");
    }

    @Test
    void ImportTool_UTCID01() throws IOException {
        CatalogImportResultResponse result = toolService.importFile(file(
                row("Khuôn tròn", "ignored"),
                row("to tron", null),
                row("Phới Lồng", null)), false);

        assertThat(result.rows()).extracting(row -> row.name() + ":" + row.action() + ":" + row.aliasesAdded())
                .containsExactly("Khuôn tròn:CREATED:[]", "Tô trộn:SKIPPED:[]", "Phới lồng:PUBLISHED:[]");
        ArgumentCaptor<Tool> saved = ArgumentCaptor.forClass(Tool.class);
        verify(toolRepository, times(2)).saveAndFlush(saved.capture());
        assertThat(saved.getAllValues()).extracting(Tool::getName).containsExactly("Khuôn tròn", "Phới lồng");
        assertThat(saved.getAllValues()).allMatch(tool -> tool.getStatus() == CatalogStatus.PUBLISHED);
    }

    @Test
    void ImportCategory_UTCID01() throws IOException {
        CatalogImportResultResponse result = categoryService.importFile(file(
                row("Bánh quy", null),
                row("BÁNH MÌ", null)), false);

        assertThat(result.createdCount()).isEqualTo(1);
        assertThat(result.skippedCount()).isEqualTo(1);
        ArgumentCaptor<RecipeCategory> saved = ArgumentCaptor.forClass(RecipeCategory.class);
        verify(categoryRepository).saveAndFlush(saved.capture());
        assertThat(saved.getValue().getName()).isEqualTo("Bánh quy");
    }

    @Test
    void ImportCategory_UTCID02() {
        doThrow(new DataIntegrityViolationException("duplicate")).when(categoryRepository).saveAndFlush(any());

        assertErrors(() -> categoryService.importFile(file(row("Bánh quy", null)), false),
                "null:null:null:Dữ liệu vừa bị thay đổi bởi người khác nên chưa lưu được, hãy thử lại");
    }

    @Test
    void SplitAliases_UTCID01() {
        assertThat(CatalogExcelSupport.splitAliases(" a ;; b ; ")).containsExactly("a", "b");
        assertThat(CatalogExcelSupport.splitAliases(null)).isEmpty();
    }

    private List<IngredientAlias> capturedIngredientAliases() {
        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<IngredientAlias>> captor = ArgumentCaptor.forClass(List.class);
        verify(ingredientAliasRepository, times(3)).saveAll(captor.capture());
        return captor.getAllValues().stream().flatMap(List::stream).toList();
    }

    private static void assertErrors(ThrowingCallable call, String... expected) {
        assertThatThrownBy(call)
                .isInstanceOf(ExcelImportValidationException.class)
                .satisfies(exception -> assertThat(((ExcelImportValidationException) exception).getErrors())
                        .extracting(CatalogExcelImportUnitTest::describe)
                        .containsExactly(expected));
    }

    private static String describe(ImportError error) {
        return error.sheetName() + ":" + error.rowNumber() + ":" + error.column() + ":" + error.message();
    }

    private static Object[] row(String name, String aliases) {
        return new Object[]{name, aliases};
    }

    private static MockMultipartFile file(Object[]... rows) {
        try {
            return workbookFile(CatalogExcelSupport.SHEET_INPUT, List.of(rows));
        } catch (IOException exception) {
            throw new IllegalStateException(exception);
        }
    }

    private static MockMultipartFile workbookFile(String sheetName, List<Object[]> rows) throws IOException {
        try (XSSFWorkbook workbook = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Sheet sheet = workbook.createSheet(sheetName);
            Row header = sheet.createRow(0);
            header.createCell(0).setCellValue(CatalogExcelSupport.HEADER_NAME);
            header.createCell(1).setCellValue(CatalogExcelSupport.HEADER_ALIASES);
            for (int i = 0; i < rows.size(); i++) {
                Row row = sheet.createRow(i + 1);
                Object[] values = rows.get(i);
                for (int column = 0; column < values.length; column++) {
                    if (values[column] != null) {
                        row.createCell(column).setCellValue(values[column].toString());
                    }
                }
            }
            workbook.write(out);
            return new MockMultipartFile("file", "catalog.xlsx", null, out.toByteArray());
        }
    }

    private static Workbook open(byte[] bytes) throws IOException {
        return new XSSFWorkbook(new ByteArrayInputStream(bytes));
    }

    private static List<String> sheetNames(Workbook workbook) {
        List<String> names = new ArrayList<>();
        for (int i = 0; i < workbook.getNumberOfSheets(); i++) {
            names.add(workbook.getSheetName(i));
        }
        return names;
    }

    private static List<String> rowValues(Row row) {
        List<String> values = new ArrayList<>();
        for (int i = 0; i < row.getLastCellNum(); i++) {
            values.add(row.getCell(i) == null ? null : row.getCell(i).getStringCellValue());
        }
        return values;
    }

    private static Ingredient withId(Ingredient ingredient) {
        if (ingredient.getId() == null) {
            ingredient.setId(UUID.randomUUID());
        }
        return ingredient;
    }

    private static IngredientAlias ingredientAlias(Ingredient ingredient, String name) {
        IngredientAlias alias = new IngredientAlias();
        alias.setId(UUID.randomUUID());
        alias.setIngredient(ingredient);
        alias.setAlias(name);
        alias.setNormalizedAlias(name);
        return alias;
    }

    private static MeasurementUnitAlias unitAlias(MeasurementUnit unit, String name) {
        MeasurementUnitAlias alias = new MeasurementUnitAlias();
        alias.setId(UUID.randomUUID());
        alias.setUnit(unit);
        alias.setAlias(name);
        alias.setNormalizedAlias(name);
        return alias;
    }
}
