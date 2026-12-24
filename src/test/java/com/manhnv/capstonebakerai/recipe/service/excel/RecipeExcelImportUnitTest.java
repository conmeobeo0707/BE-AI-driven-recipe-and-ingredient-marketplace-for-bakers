package com.manhnv.capstonebakerai.recipe.service.excel;

import com.manhnv.capstonebakerai.common.excel.ExcelImportLimits;
import com.manhnv.capstonebakerai.common.excel.ExcelImportValidationException;
import com.manhnv.capstonebakerai.recipe.dto.request.RecipeRequest;
import com.manhnv.capstonebakerai.recipe.dto.response.RecipeResponse;
import com.manhnv.capstonebakerai.catalog.entity.Ingredient;
import com.manhnv.capstonebakerai.catalog.entity.RecipeCategory;
import com.manhnv.capstonebakerai.catalog.entity.Tool;
import com.manhnv.capstonebakerai.recipe.enums.RecipeStatus;
import com.manhnv.capstonebakerai.common.excel.ImportError;
import com.manhnv.capstonebakerai.recipe.service.excel.dto.ImportResultResponse;
import com.manhnv.capstonebakerai.catalog.entity.IngredientAlias;
import com.manhnv.capstonebakerai.catalog.repository.IngredientAliasRepository;
import com.manhnv.capstonebakerai.catalog.service.IngredientNormalizer;
import com.manhnv.capstonebakerai.catalog.service.UnitConverter;
import com.manhnv.capstonebakerai.recipe.service.excel.dto.ParsedRecipe;
import com.manhnv.capstonebakerai.recipe.helper.RecipeUnitConversionHelper;
import com.manhnv.capstonebakerai.catalog.repository.IngredientRepository;
import com.manhnv.capstonebakerai.catalog.repository.RecipeCategoryRepository;
import com.manhnv.capstonebakerai.recipe.repository.RecipeRepository;
import com.manhnv.capstonebakerai.catalog.repository.ToolRepository;
import com.manhnv.capstonebakerai.catalog.enums.CatalogStatus;
import com.manhnv.capstonebakerai.catalog.service.CatalogItemResolver;
import com.manhnv.capstonebakerai.catalog.entity.MeasurementUnit;
import com.manhnv.capstonebakerai.catalog.repository.MeasurementUnitAliasRepository;
import com.manhnv.capstonebakerai.catalog.repository.MeasurementUnitRepository;
import com.manhnv.capstonebakerai.recipe.service.RecipeService;
import com.manhnv.capstonebakerai.testsupport.TestAuth;
import com.manhnv.capstonebakerai.user.service.UserSummaryService;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.multipart.MultipartFile;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class RecipeExcelImportUnitTest {

    private final RecipeService recipeService = mock(RecipeService.class);
    private final RecipeRepository recipeRepository = mock(RecipeRepository.class);
    private final RecipeCategoryRepository categoryRepository = mock(RecipeCategoryRepository.class);
    private final IngredientRepository ingredientRepository = mock(IngredientRepository.class);
    private final IngredientAliasRepository aliasRepository = mock(IngredientAliasRepository.class);
    private final ToolRepository toolRepository = mock(ToolRepository.class);
    private final IngredientNormalizer normalizer = new IngredientNormalizer();
    private final MeasurementUnitRepository unitRepository = mock(MeasurementUnitRepository.class);
    private final CatalogItemResolver catalogItemResolver = new CatalogItemResolver(ingredientRepository, toolRepository,
            unitRepository, mock(MeasurementUnitAliasRepository.class), normalizer);
    private final MeasurementUnit gram = MeasurementUnit.builder().id(UUID.randomUUID()).name("g").build();
    private final MeasurementUnit kilogram = MeasurementUnit.builder().id(UUID.randomUUID()).name("kg").build();
    private final MeasurementUnit millilitre = MeasurementUnit.builder().id(UUID.randomUUID()).name("ml").build();
    private final RecipeExcelParser parser = new RecipeExcelParser(
            new RecipeUnitConversionHelper(new UnitConverter(normalizer), catalogItemResolver));
    private final RecipeExcelImportService importService = new RecipeExcelImportService(parser, recipeService, recipeRepository,
            categoryRepository, ingredientRepository, aliasRepository, toolRepository, normalizer, catalogItemResolver,
            mock(UserSummaryService.class));

    private final UUID userId = UUID.randomUUID();
    private final RecipeCategory cake = RecipeCategory.builder().id(UUID.randomUUID()).name("Bánh ngọt").build();
    private final Ingredient flour = Ingredient.builder().id(UUID.randomUUID()).name("Bột mì").build();
    private final Tool bowl = Tool.builder().id(UUID.randomUUID()).name("Tô trộn").build();
    private IngredientAlias flourAlias;

    @BeforeEach
    void setUp() {
        TestAuth.login(userId, "ROLE_CUSTOMER");
        flourAlias = new IngredientAlias();
        flourAlias.setId(UUID.randomUUID());
        flourAlias.setIngredient(flour);
        flourAlias.setAlias("flour");
        flourAlias.setNormalizedAlias("flour");
        when(categoryRepository.findAll()).thenReturn(List.of(cake));
        when(ingredientRepository.findAllByStatusOrderByNameAscIdAsc(CatalogStatus.PUBLISHED)).thenReturn(List.of(flour));
        when(unitRepository.findAllByStatusOrderByNameAscIdAsc(CatalogStatus.PUBLISHED)).thenReturn(List.of(gram));
        when(aliasRepository.findAll()).thenReturn(List.of(flourAlias));
        when(toolRepository.findAllByStatusOrderByNameAscIdAsc(CatalogStatus.PUBLISHED)).thenReturn(List.of(bowl));
        when(recipeRepository.findTitlesByUserId(userId)).thenReturn(List.of());
        when(recipeService.create(any())).thenAnswer(inv -> RecipeResponse.builder()
                .title(((RecipeRequest) inv.getArgument(0)).getTitle()).build());
    }

    @AfterEach
    void tearDown() {
        TestAuth.reset();
    }

    private RecipeImportMasterData masterData() {
        return RecipeImportMasterData.of(List.of(cake), List.of(flour), List.of(flourAlias), List.of(bowl),
                Map.of("g", gram, "kg", kilogram, "ml", millilitre), normalizer);
    }

    private static Object[] row(Object... values) {
        Object[] cells = new Object[12];
        System.arraycopy(values, 0, cells, 0, values.length);
        return cells;
    }

    private static final List<Object[]> VALID_STEPS = List.of(
            row(1, "Trộn bột", 10, "PREPARATION", null, "Bột mì", 200, "g", null, "Tô trộn", 1, null),
            row(2, "Nướng bánh", 20, "COOKING"));

    private static void set(Row row, int column, Object value) {
        if (value instanceof Number number) {
            row.createCell(column).setCellValue(number.doubleValue());
        } else if (value != null) {
            row.createCell(column).setCellValue(value.toString());
        }
    }

    private static void recipeSheet(Workbook workbook, String name, String title, String category, String difficulty,
                                    Object servings, List<Object[]> steps) {
        Sheet sheet = workbook.createSheet(name);
        String[][] info = {{"THÔNG TIN", null}, {"Tên công thức", title}, {"Mô tả", "Ngon"}, {"Danh mục", category},
                {"Độ khó", difficulty}};
        for (int r = 0; r < info.length; r++) {
            Row row = sheet.createRow(r);
            set(row, 0, info[r][0]);
            set(row, 1, info[r][1]);
        }
        Row servingsRow = sheet.createRow(5);
        set(servingsRow, 0, "Khẩu phần");
        set(servingsRow, 1, servings);
        set(sheet.createRow(7), 0, "CÁC BƯỚC");
        Row header = sheet.createRow(8);
        for (int c = 0; c < RecipeSheetLayout.STEP_HEADERS.size(); c++) {
            set(header, c, RecipeSheetLayout.STEP_HEADERS.get(c));
        }
        for (int i = 0; i < steps.size(); i++) {
            Row row = sheet.createRow(9 + i);
            for (int c = 0; c < 12; c++) set(row, c, steps.get(i)[c]);
        }
    }

    private static void validSheet(Workbook workbook, String name, String title) {
        recipeSheet(workbook, name, title, "Bánh ngọt", "EASY", 4, VALID_STEPS);
    }

    private static void systemSheets(Workbook workbook) {
        workbook.createSheet("HuongDan");
        workbook.createSheet("MAU");
        workbook.createSheet("MasterData");
    }

    private static byte[] bytes(Workbook workbook) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        workbook.write(out);
        workbook.close();
        return out.toByteArray();
    }

    private static MultipartFile xlsx(Workbook workbook) throws IOException {
        return new MockMultipartFile("file", "recipes.xlsx", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", bytes(workbook));
    }

    private static MultipartFile sized(Workbook workbook, long size) throws IOException {
        byte[] content = bytes(workbook);
        MultipartFile file = mock(MultipartFile.class);
        when(file.isEmpty()).thenReturn(false);
        when(file.getOriginalFilename()).thenReturn("recipes.xlsx");
        when(file.getSize()).thenReturn(size);
        when(file.getInputStream()).thenAnswer(inv -> new ByteArrayInputStream(content));
        return file;
    }

    private static List<String> messages(ThrowingCallable call) {
        List<String> messages = new ArrayList<>();
        assertThatThrownBy(call).isInstanceOf(ExcelImportValidationException.class)
                .satisfies(e -> ((ExcelImportValidationException) e).getErrors().forEach(err -> messages.add(err.message())));
        return messages;
    }

    private XSSFWorkbook twoRecipes() {
        XSSFWorkbook workbook = new XSSFWorkbook();
        systemSheets(workbook);
        validSheet(workbook, "Flan", "Bánh flan");
        validSheet(workbook, "Bo", "Bánh bông lan");
        return workbook;
    }

    // UTCID01
    @Test
    void importRecipesFromExcel_dryRun_shouldCountRecipesWithoutSaving() throws IOException {
        ImportResultResponse result = importService.importRecipes(xlsx(twoRecipes()), true);
        assertThat(result.dryRun()).isTrue();
        assertThat(result.importedCount()).isEqualTo(2);
        verify(recipeService, never()).create(any());
    }

    // UTCID02
    @Test
    void importRecipesFromExcel_twoValidRecipes_shouldSaveBothAsDraft() throws IOException {
        ImportResultResponse result = importService.importRecipes(xlsx(twoRecipes()), false);
        assertThat(result.dryRun()).isFalse();
        assertThat(result.importedCount()).isEqualTo(2);
        ArgumentCaptor<RecipeRequest> requests = ArgumentCaptor.forClass(RecipeRequest.class);
        verify(recipeService, times(2)).create(requests.capture());
        assertThat(requests.getAllValues()).allSatisfy(r -> assertThat(r.getRecipeStatus()).isEqualTo(RecipeStatus.DRAFT));
    }

    // UTCID03
    @Test
    void importRecipesFromExcel_oneValidRecipe_shouldSaveIt() throws IOException {
        XSSFWorkbook workbook = new XSSFWorkbook();
        validSheet(workbook, "Flan", "Bánh flan");
        ImportResultResponse result = importService.importRecipes(xlsx(workbook), false);
        assertThat(result.importedCount()).isEqualTo(1);
        verify(recipeService).create(any());
    }

    // UTCID04
    @Test
    void importRecipesFromExcel_fileOfExactlyMaxSize_shouldBeAccepted() throws IOException {
        XSSFWorkbook workbook = new XSSFWorkbook();
        validSheet(workbook, "Flan", "Bánh flan");
        ImportResultResponse result = importService.importRecipes(sized(workbook, ExcelImportLimits.MAX_FILE_SIZE_BYTES), true);
        assertThat(result.importedCount()).isEqualTo(1);
        verify(recipeService, never()).create(any());
    }

    // UTCID05
    @Test
    void importRecipesFromExcel_emptyOrNullFile_shouldThrowFileRequired() {
        assertThat(messages(() -> importService.importRecipes(new MockMultipartFile("file", "recipes.xlsx", null, new byte[0]), false)))
                .containsExactly("File rỗng hoặc chưa được chọn");
        assertThat(messages(() -> importService.importRecipes(null, false))).containsExactly("File rỗng hoặc chưa được chọn");
        verify(recipeService, never()).create(any());
    }

    // UTCID06
    @Test
    void importRecipesFromExcel_xlsFile_shouldThrowOnlyXlsxSupported() throws IOException {
        XSSFWorkbook workbook = new XSSFWorkbook();
        validSheet(workbook, "Flan", "Bánh flan");
        MultipartFile file = new MockMultipartFile("file", "recipes.xls", null, bytes(workbook));
        assertThat(messages(() -> importService.importRecipes(file, false))).containsExactly("Chỉ hỗ trợ file Excel định dạng .xlsx");
        verify(recipeService, never()).create(any());
    }

    // UTCID07
    @Test
    void importRecipesFromExcel_fileOverMaxSize_shouldThrowFileTooLarge() throws IOException {
        XSSFWorkbook workbook = new XSSFWorkbook();
        validSheet(workbook, "Flan", "Bánh flan");
        MultipartFile file = sized(workbook, ExcelImportLimits.MAX_FILE_SIZE_BYTES + 1);
        assertThat(messages(() -> importService.importRecipes(file, false))).containsExactly("Dung lượng file tối đa 5MB");
        verify(recipeService, never()).create(any());
    }

    // UTCID08
    @Test
    void importRecipesFromExcel_notAnExcelFile_shouldThrowInvalidFormat() {
        MultipartFile file = new MockMultipartFile("file", "recipes.xlsx", null, "not an excel file".getBytes());
        assertThat(messages(() -> importService.importRecipes(file, false)))
                .containsExactly("File không đúng định dạng Excel (.xlsx) hoặc đã bị hỏng");
        verify(recipeService, never()).create(any());
    }

    // UTCID09
    @Test
    void importRecipesFromExcel_missingTitleAndUnknownCategory_shouldReportBothErrors() throws IOException {
        XSSFWorkbook workbook = new XSSFWorkbook();
        recipeSheet(workbook, "Loi", null, "Pizza", "EASY", 4, VALID_STEPS);
        MultipartFile file = xlsx(workbook);
        assertThat(messages(() -> importService.importRecipes(file, false)))
                .contains("Tên công thức không được để trống", "Danh mục 'Pizza' không tồn tại trong hệ thống");
        verify(recipeService, never()).create(any());
    }

    // UTCID10
    @Test
    void importRecipesFromExcel_sameTitleOnTwoSheets_shouldThrowDuplicateTitle() throws IOException {
        XSSFWorkbook workbook = new XSSFWorkbook();
        validSheet(workbook, "Flan1", "Bánh flan");
        validSheet(workbook, "Flan2", "Bánh flan");
        MultipartFile file = xlsx(workbook);
        assertThat(messages(() -> importService.importRecipes(file, false)))
                .containsExactly("Tên công thức 'Bánh flan' bị trùng với sheet 'Flan1'");
        verify(recipeService, never()).create(any());
    }

    // UTCID11
    @Test
    void importRecipesFromExcel_saveFailsMidway_shouldThrowSaveError() throws IOException {
        org.mockito.Mockito.doAnswer(inv -> RecipeResponse.builder().title("ok").build())
                .doThrow(new DataAccessResourceFailureException("db down"))
                .when(recipeService).create(any());
        MultipartFile file = xlsx(twoRecipes());
        assertThat(messages(() -> importService.importRecipes(file, false)))
                .containsExactly("Không lưu được công thức: lỗi dữ liệu khi lưu, hãy thử lại");
    }

    // UTCID12
    @Test
    void importRecipesFromExcel_titleOfExistingOwnRecipe_shouldThrowTitleAlreadyOwned() throws IOException {
        when(recipeRepository.findTitlesByUserId(userId)).thenReturn(List.of(" bánh FLAN "));
        MultipartFile file = xlsx(twoRecipes());
        assertThat(messages(() -> importService.importRecipes(file, false))).containsExactly("Bạn đã có công thức tên 'Bánh flan'");
        verify(recipeService, never()).create(any());
    }

    private RecipeExcelParser.ParseResult parse(Workbook workbook) {
        return parser.parse(workbook, masterData());
    }

    private static List<String> errors(RecipeExcelParser.ParseResult result) {
        return result.errors().stream().map(ImportError::message).toList();
    }

    // UTCID01
    @Test
    void parseRecipeWorkbook_validSheetWithSystemSheets_shouldParseRecipeAndTimes() {
        XSSFWorkbook workbook = new XSSFWorkbook();
        systemSheets(workbook);
        validSheet(workbook, "Flan", "Bánh flan");
        RecipeExcelParser.ParseResult result = parse(workbook);
        assertThat(result.errors()).isEmpty();
        assertThat(result.recipes()).hasSize(1);
        assertThat(result.recipes().get(0).prepTimeMinutes()).isEqualTo(10);
        assertThat(result.recipes().get(0).cookTimeMinutes()).isEqualTo(20);
    }

    // UTCID02
    @Test
    void parseRecipeWorkbook_twoValidSheets_shouldParseBoth() {
        XSSFWorkbook workbook = new XSSFWorkbook();
        validSheet(workbook, "A", "Bánh A");
        validSheet(workbook, "B", "Bánh B");
        RecipeExcelParser.ParseResult result = parse(workbook);
        assertThat(result.errors()).isEmpty();
        assertThat(result.recipes()).hasSize(2);
    }

    // UTCID03
    @Test
    void parseRecipeWorkbook_fiftySheets_shouldParseAll() {
        XSSFWorkbook workbook = new XSSFWorkbook();
        for (int i = 1; i <= 50; i++) validSheet(workbook, "R" + i, "Bánh " + i);
        RecipeExcelParser.ParseResult result = parse(workbook);
        assertThat(result.errors()).isEmpty();
        assertThat(result.recipes()).hasSize(50);
    }

    // UTCID04
    @Test
    void parseRecipeWorkbook_ingredientAlias_shouldResolveToIngredient() {
        XSSFWorkbook workbook = new XSSFWorkbook();
        recipeSheet(workbook, "Flan", "Bánh flan", "Bánh ngọt", "EASY", 4,
                List.<Object[]>of(row(1, "Trộn", 10, "PREPARATION", null, "flour", 200, "g")));
        RecipeExcelParser.ParseResult result = parse(workbook);
        assertThat(result.errors()).isEmpty();
        assertThat(result.recipes().get(0).ingredients().get(0).ingredient().getName()).isEqualTo("Bột mì");
    }

    // UTCID05
    @Test
    void parseRecipeWorkbook_onlySystemSheets_shouldReportNoRecipe() {
        XSSFWorkbook workbook = new XSSFWorkbook();
        systemSheets(workbook);
        RecipeExcelParser.ParseResult result = parse(workbook);
        assertThat(result.recipes()).isEmpty();
        assertThat(errors(result)).containsExactly("File không có công thức nào để import");
    }

    // UTCID06
    @Test
    void parseRecipeWorkbook_fiftyOneSheets_shouldReportTooManyRecipes() {
        XSSFWorkbook workbook = new XSSFWorkbook();
        for (int i = 1; i <= 51; i++) validSheet(workbook, "R" + i, "Bánh " + i);
        RecipeExcelParser.ParseResult result = parse(workbook);
        assertThat(result.recipes()).isEmpty();
        assertThat(errors(result)).containsExactly("File có 51 công thức, mỗi lần chỉ import tối đa 50 công thức");
    }

    // UTCID07
    @Test
    void parseRecipeWorkbook_unknownCategory_shouldReportCategoryNotFound() {
        XSSFWorkbook workbook = new XSSFWorkbook();
        recipeSheet(workbook, "Flan", "Bánh flan", "Pizza", "EASY", 4, VALID_STEPS);
        assertThat(errors(parse(workbook))).contains("Danh mục 'Pizza' không tồn tại trong hệ thống");
    }

    // UTCID08
    @Test
    void parseRecipeWorkbook_invalidDifficulty_shouldReportInvalidDifficulty() {
        XSSFWorkbook workbook = new XSSFWorkbook();
        recipeSheet(workbook, "Flan", "Bánh flan", "Bánh ngọt", "RẤT KHÓ", 4, VALID_STEPS);
        assertThat(errors(parse(workbook))).anyMatch(m -> m.startsWith("Độ khó 'RẤT KHÓ' không hợp lệ"));
    }

    // UTCID09
    @Test
    void parseRecipeWorkbook_zeroServings_shouldReportInvalidServings() {
        XSSFWorkbook workbook = new XSSFWorkbook();
        recipeSheet(workbook, "Flan", "Bánh flan", "Bánh ngọt", "EASY", 0, VALID_STEPS);
        assertThat(errors(parse(workbook))).contains("Khẩu phần phải là số nguyên lớn hơn 0");
    }

    // UTCID10
    @Test
    void parseRecipeWorkbook_gapInStepNumbers_shouldReportNotContinuous() {
        XSSFWorkbook workbook = new XSSFWorkbook();
        recipeSheet(workbook, "Flan", "Bánh flan", "Bánh ngọt", "EASY", 4, List.of(
                row(1, "Trộn", 10, "PREPARATION"), row(3, "Nướng", 20, "COOKING")));
        assertThat(errors(parse(workbook))).anyMatch(m -> m.startsWith("Số bước phải liên tục và tăng dần từ 1"));
    }

    // UTCID11
    @Test
    void parseRecipeWorkbook_unknownIngredient_shouldReportIngredientNotFound() {
        XSSFWorkbook workbook = new XSSFWorkbook();
        recipeSheet(workbook, "Flan", "Bánh flan", "Bánh ngọt", "EASY", 4, List.<Object[]>of(
                row(1, "Trộn", 10, "PREPARATION", null, "Phô mai", 100, "g")));
        assertThat(errors(parse(workbook))).contains("Nguyên liệu 'Phô mai' không tồn tại trong hệ thống");
    }

    // UTCID12
    @Test
    void parseRecipeWorkbook_gramAndKilogramOfOneIngredient_shouldConvertToGram() {
        // 200 g and 0.3 kg of one ingredient: the recipe line takes the smaller unit (g) and the steps follow it.
        XSSFWorkbook workbook = new XSSFWorkbook();
        recipeSheet(workbook, "Flan", "Bánh flan", "Bánh ngọt", "EASY", 4, List.of(
                row(1, "Trộn", 10, "PREPARATION", null, "Bột mì", 200, "g"),
                row(2, "Trộn tiếp", 5, "PREPARATION", null, "Bột mì", 0.3, "kg")));
        RecipeExcelParser.ParseResult result = parse(workbook);
        assertThat(result.errors()).isEmpty();
        ParsedRecipe recipe = result.recipes().get(0);
        assertThat(recipe.ingredients().get(0).quantity()).isEqualByComparingTo("500");
        assertThat(recipe.ingredients().get(0).unit()).isSameAs(gram);
        assertThat(recipe.steps().get(1).ingredients().get(0).quantity()).isEqualByComparingTo("300");
        assertThat(recipe.steps().get(1).ingredients().get(0).unit()).isSameAs(gram);
    }

    // UTCID13
    @Test
    void parseRecipeWorkbook_sameUnitEverywhere_shouldKeepThatUnit() {
        // The same unit everywhere is kept as it is, even a large one.
        XSSFWorkbook workbook = new XSSFWorkbook();
        recipeSheet(workbook, "Flan", "Bánh flan", "Bánh ngọt", "EASY", 4, List.of(
                row(1, "Trộn", 10, "PREPARATION", null, "Bột mì", 0.2, "kg"),
                row(2, "Trộn tiếp", 5, "PREPARATION", null, "Bột mì", 0.3, "kg")));
        RecipeExcelParser.ParseResult result = parse(workbook);
        assertThat(result.errors()).isEmpty();
        assertThat(result.recipes().get(0).ingredients().get(0).quantity()).isEqualByComparingTo("0.5");
        assertThat(result.recipes().get(0).ingredients().get(0).unit()).isSameAs(kilogram);
    }

    // UTCID14
    @Test
    void parseRecipeWorkbook_unitsThatCannotConvert_shouldReportIncompatibleUnits() {
        // g and ml cannot be added up.
        XSSFWorkbook workbook = new XSSFWorkbook();
        recipeSheet(workbook, "Flan", "Bánh flan", "Bánh ngọt", "EASY", 4, List.of(
                row(1, "Trộn", 10, "PREPARATION", null, "Bột mì", 200, "g"),
                row(2, "Trộn tiếp", 5, "PREPARATION", null, "Bột mì", 100, "ml")));
        RecipeExcelParser.ParseResult result = parse(workbook);
        assertThat(result.recipes()).isEmpty();
        assertThat(errors(result)).anyMatch(m -> m.startsWith("Nguyên liệu 'Bột mì' dùng các đơn vị không quy đổi được với nhau"));
    }

    // ---- RecipeExcelTemplateService.buildTemplate ----

    private final RecipeExcelTemplateService templateService = new RecipeExcelTemplateService(categoryRepository,
            ingredientRepository, toolRepository, unitRepository);
    private final Ingredient sugar = Ingredient.builder().id(UUID.randomUUID()).name("Đường").build();
    private final Tool oven = Tool.builder().id(UUID.randomUUID()).name("Lò nướng").build();

    private static XSSFWorkbook open(byte[] bytes) throws IOException {
        return new XSSFWorkbook(new ByteArrayInputStream(bytes));
    }

    private static List<String> masterColumn(XSSFWorkbook workbook, int column) {
        Sheet sheet = workbook.getSheet(RecipeSheetLayout.SHEET_MASTER_DATA);
        List<String> values = new ArrayList<>();
        for (int r = 1; r <= sheet.getLastRowNum(); r++) {
            Row row = sheet.getRow(r);
            if (row != null && row.getCell(column) != null) {
                values.add(row.getCell(column).getStringCellValue());
            }
        }
        return values;
    }

    private static String cell(XSSFWorkbook workbook, int row, int column) {
        Row r = workbook.getSheet(RecipeSheetLayout.SHEET_TEMPLATE).getRow(row);
        return r == null || r.getCell(column) == null ? null : r.getCell(column).toString();
    }

    // UTCID01
    @Test
    void buildRecipeExcelTemplate_always_shouldHaveGuideTemplateAndHiddenMasterData() throws IOException {
        when(categoryRepository.findAllByOrderByNameAscIdAsc()).thenReturn(List.of(cake));
        try (XSSFWorkbook workbook = open(templateService.buildTemplate())) {
            assertThat(workbook.getNumberOfSheets()).isEqualTo(3);
            assertThat(workbook.getSheetName(0)).isEqualTo(RecipeSheetLayout.SHEET_GUIDE);
            assertThat(workbook.getSheetName(1)).isEqualTo(RecipeSheetLayout.SHEET_TEMPLATE);
            assertThat(workbook.getSheetName(2)).isEqualTo(RecipeSheetLayout.SHEET_MASTER_DATA);
            assertThat(workbook.getActiveSheetIndex()).isEqualTo(1);
            assertThat(workbook.isSheetHidden(2)).isTrue();
            assertThat(workbook.getSheet(RecipeSheetLayout.SHEET_MASTER_DATA).getProtect()).isTrue();
        }
    }

    // UTCID02
    @Test
    void buildRecipeExcelTemplate_masterData_shouldListPublishedCatalogItems() throws IOException {
        when(categoryRepository.findAllByOrderByNameAscIdAsc()).thenReturn(List.of(cake));
        try (XSSFWorkbook workbook = open(templateService.buildTemplate())) {
            assertThat(masterColumn(workbook, 0)).containsExactly("Bánh ngọt");
            assertThat(masterColumn(workbook, 1)).containsExactly("Bột mì");
            assertThat(masterColumn(workbook, 2)).containsExactly("Tô trộn");
            assertThat(masterColumn(workbook, 5)).containsExactly("g");
            assertThat(workbook.getName(RecipeSheetLayout.RANGE_INGREDIENTS).getRefersToFormula())
                    .isEqualTo("'MasterData'!$B$2:$B$2");
        }
        verify(ingredientRepository).findAllByStatusOrderByNameAscIdAsc(CatalogStatus.PUBLISHED);
        verify(toolRepository).findAllByStatusOrderByNameAscIdAsc(CatalogStatus.PUBLISHED);
        verify(unitRepository).findAllByStatusOrderByNameAscIdAsc(CatalogStatus.PUBLISHED);
    }

    // UTCID03
    @Test
    void buildRecipeExcelTemplate_catalogItems_shouldPrefillSampleRows() throws IOException {
        when(categoryRepository.findAllByOrderByNameAscIdAsc()).thenReturn(List.of(cake));
        when(ingredientRepository.findAllByStatusOrderByNameAscIdAsc(CatalogStatus.PUBLISHED)).thenReturn(List.of(flour, sugar));
        when(toolRepository.findAllByStatusOrderByNameAscIdAsc(CatalogStatus.PUBLISHED)).thenReturn(List.of(bowl, oven));
        try (XSSFWorkbook workbook = open(templateService.buildTemplate())) {
            int first = RecipeSheetLayout.STEP_FIRST_DATA_ROW;
            assertThat(cell(workbook, RecipeSheetLayout.CATEGORY_ROW, RecipeSheetLayout.VALUE_COLUMN)).isEqualTo("Bánh ngọt");
            assertThat(cell(workbook, first, RecipeSheetLayout.COL_INGREDIENT)).isEqualTo("Bột mì");
            assertThat(cell(workbook, first + 1, RecipeSheetLayout.COL_INGREDIENT)).isEqualTo("Đường");
            assertThat(cell(workbook, first, RecipeSheetLayout.COL_TOOL)).isEqualTo("Tô trộn");
            assertThat(cell(workbook, first + 2, RecipeSheetLayout.COL_TOOL)).isEqualTo("Lò nướng");
        }
    }

    // UTCID04
    @Test
    void buildRecipeExcelTemplate_emptyCatalog_shouldLeaveSampleCellsEmpty() throws IOException {
        when(categoryRepository.findAllByOrderByNameAscIdAsc()).thenReturn(List.of());
        when(ingredientRepository.findAllByStatusOrderByNameAscIdAsc(CatalogStatus.PUBLISHED)).thenReturn(List.of());
        when(toolRepository.findAllByStatusOrderByNameAscIdAsc(CatalogStatus.PUBLISHED)).thenReturn(List.of());
        when(unitRepository.findAllByStatusOrderByNameAscIdAsc(CatalogStatus.PUBLISHED)).thenReturn(List.of());
        try (XSSFWorkbook workbook = open(templateService.buildTemplate())) {
            int first = RecipeSheetLayout.STEP_FIRST_DATA_ROW;
            assertThat(masterColumn(workbook, 1)).isEmpty();
            assertThat(cell(workbook, RecipeSheetLayout.CATEGORY_ROW, RecipeSheetLayout.VALUE_COLUMN)).isNullOrEmpty();
            assertThat(cell(workbook, first, RecipeSheetLayout.COL_INGREDIENT)).isNullOrEmpty();
            assertThat(cell(workbook, first, RecipeSheetLayout.COL_TOOL)).isNullOrEmpty();
            assertThat(cell(workbook, RecipeSheetLayout.TITLE_ROW, RecipeSheetLayout.VALUE_COLUMN)).isEqualTo("Bánh mì bơ tỏi");
            assertThat(workbook.getName(RecipeSheetLayout.RANGE_INGREDIENTS).getRefersToFormula())
                    .isEqualTo("'MasterData'!$B$2:$B$2");
        }
    }

    // UTCID05
    @Test
    void buildRecipeExcelTemplate_guideSheet_shouldListNumberedInstructions() throws IOException {
        when(categoryRepository.findAllByOrderByNameAscIdAsc()).thenReturn(List.of(cake));
        try (XSSFWorkbook workbook = open(templateService.buildTemplate())) {
            Sheet guide = workbook.getSheet(RecipeSheetLayout.SHEET_GUIDE);
            assertThat(guide.getRow(0).getCell(0).getStringCellValue()).isEqualTo("HƯỚNG DẪN IMPORT CÔNG THỨC");
            assertThat(guide.getRow(2).getCell(0).getStringCellValue()).startsWith("1. ");
            assertThat(guide.getRow(13).getCell(0).getStringCellValue()).startsWith("12. ");
        }
    }
}
