# Ingredient catalog, alias và recipe suggestion

## Phạm vi

- Nguyên liệu (`ingredients`) là danh mục chung, có trạng thái `PUBLISHED` hoặc `AI_GENERATED` (do AI tạo, chờ duyệt). Code ở module `catalog`.
- Alias là các cách gọi khác của một nguyên liệu (`ingredient_aliases`), dùng khi tra cứu và khi khớp tên nhận diện từ ảnh.
- Recipe suggestion (module `suggestion`) tìm recipe từ các `ingredientId` Customer đã chọn, bằng cách gõ tay hoặc nhận diện ảnh.
- Không sinh alias bằng AI, không lưu alias khi Customer chọn nguyên liệu.

Chi tiết request/response đầy đủ xem `API_REFERENCE.md` §20 (nguyên liệu), §34 (alias, đơn vị đo) và §35 (recipe suggestion).

## Database

Bảng `ingredient_catalog` (V39) và trigger chống trùng tên của V40 đã bị xoá ở `V52__drop_ingredient_catalog.sql`. Dữ liệu catalog được gộp vào bảng `ingredients`, và `ingredient_aliases.ingredient_id` giờ trỏ thẳng tới `ingredients`. Các migration sau đó chuyển đơn vị và số lượng sang `recipe_ingredients` (V53, V55, V62) và thêm cột `status` (V64).

Việc chống trùng giữa tên nguyên liệu và alias nằm ở tầng ứng dụng (`IngredientAliasService`): mọi thao tác đổi tên hoặc thêm/sửa alias đều khoá bảng tên trong transaction rồi kiểm tra tên đã chuẩn hoá (bỏ dấu, chữ thường).

## Quyền

| Nhóm API | Role |
| --- | --- |
| `GET /api/v1/ingredients`, `GET /api/v1/ingredients/{id}` | Public, không cần đăng nhập; chỉ ADMIN, MANAGER, BAKER_STAFF xem được nguyên liệu `AI_GENERATED` |
| Tạo, sửa, duyệt, xoá, import nguyên liệu | ADMIN, MANAGER, BAKER_STAFF |
| `GET /api/v1/ingredients/{id}/aliases` | Mọi người dùng đã đăng nhập |
| Thêm, sửa, xoá alias | ADMIN, MANAGER, BAKER_STAFF |
| `/api/v1/recipe-suggestions/**` | CUSTOMER |

## 1. Quản lý nguyên liệu

```http
GET    /api/v1/ingredients?status=PUBLISHED&search=bot&page=0&size=10
GET    /api/v1/ingredients/{ingredientId}
POST   /api/v1/ingredients
PUT    /api/v1/ingredients/{ingredientId}
PATCH  /api/v1/ingredients/{ingredientId}/approve
DELETE /api/v1/ingredients/{ingredientId}
GET    /api/v1/ingredients/import-template
POST   /api/v1/ingredients/import?dryRun=true
```

- Tạo trùng tên với một nguyên liệu `AI_GENERATED` thì nguyên liệu đó được chuyển sang `PUBLISHED`, không tạo bản mới.
- `PATCH .../approve` duyệt nguyên liệu `AI_GENERATED`, có thể đổi tên khi duyệt.
- Nguyên liệu đang được recipe dùng không xoá được (409 `INGREDIENT_IN_USE`).
- Import Excel chỉ thêm mới: tên đã có thì bỏ qua nhưng vẫn thêm alias mới, có lỗi ở bất kỳ dòng nào thì không lưu gì.

## 2. Alias

```http
GET    /api/v1/ingredients/{ingredientId}/aliases
POST   /api/v1/ingredients/{ingredientId}/aliases
PUT    /api/v1/ingredients/{ingredientId}/aliases/{aliasId}
DELETE /api/v1/ingredients/{ingredientId}/aliases/{aliasId}
```

```json
{ "alias": "Bột mì đa dụng", "languageCode": "vi" }
```

- `alias` bắt buộc, tối đa 150 ký tự. `languageCode` tuỳ chọn, tối đa 10 ký tự.
- Trùng alias của chính nguyên liệu này trả 409 `ALIAS_ALREADY_EXISTS`. Trùng tên hoặc alias của nguyên liệu khác trả 409 `NAME_ALREADY_IN_USE`.
- Xoá alias chỉ làm tên đó không còn được nhận diện, recipe không bị ảnh hưởng.

## 3. Tra cứu nguyên liệu (Customer)

```http
GET /api/v1/recipe-suggestions/ingredients?keyword=potatoo&limit=10
```

- Chỉ tìm trong nguyên liệu `PUBLISHED`, theo cả tên lẫn alias, mỗi nguyên liệu xuất hiện một lần.
- `keyword` tối đa 150 ký tự. Bỏ trống thì trả danh sách theo tên (`matchType=null`, `similarity=0`). `limit` mặc định 10, từ 1 đến 20.
- Thứ tự ưu tiên EXACT → PARTIAL → FUZZY. Fuzzy dùng normalized Levenshtein, ngưỡng 0.75, chỉ áp dụng khi keyword dài từ 3 ký tự.
- `similarity` là độ giống tên, không phải xác suất nhận diện đúng. Candidate không tự được chọn: người dùng phải chọn `ingredientId`.

```json
{
  "ingredientId": "33333333-3333-4333-8333-333333333333",
  "ingredientName": "Khoai tây",
  "matchedName": "Potato",
  "similarity": 0.857,
  "matchType": "FUZZY"
}
```

## 4. Nhận diện ảnh

```http
POST /api/v1/recipe-suggestions/images/recognize
```

- Form-data field `file`, JPEG/PNG, tối đa 5 MB và 16 triệu pixel. Ảnh không được lưu lên R2.
- Mỗi Customer tối đa 5 ảnh/ngày (reset 0h giờ Việt Nam), hết lượt trả 429. Mỗi lần tốn điểm thưởng, thiếu điểm trả 402.
- Mỗi item có `matched`. Item matched có `ingredientId`, `allergens` và `myAllergenWarnings`. Item chưa matched có `candidates` để người dùng chọn, hoặc tìm thêm qua API tra cứu ở mục 3.

## 5. Tìm recipe

```http
POST /api/v1/recipe-suggestions
Content-Type: application/json
```

```json
{
  "ingredientIds": ["33333333-3333-4333-8333-333333333333"],
  "limit": 3
}
```

- `ingredientIds` bắt buộc, 1–20 UUID. ID trùng được gộp, ID không tồn tại trả 400. `limit` mặc định 3, tối đa 5. Không gọi AI.
- Chỉ trả recipe `PUBLISHED`, xếp theo `coverage` = số loại nguyên liệu có / tổng số loại nguyên liệu của recipe. Không so số lượng, nên hiển thị "Khớp 3/5 loại nguyên liệu", không nói "đủ nguyên liệu để làm".
- Dị ứng chỉ cảnh báo, không ẩn món: recipe và từng nguyên liệu đã chọn đều có `allergens` và `myAllergenWarnings`; khi có chất trùng với dị ứng của Customer, `warnings` có thêm câu nhắc.

## Kiểm tra thủ công

1. CUSTOMER gọi API tạo/sửa nguyên liệu hoặc alias phải bị 403. ADMIN/MANAGER/BAKER_STAFF gọi được.
2. Thêm alias trùng tên một nguyên liệu khác: 409 `NAME_ALREADY_IN_USE`.
3. Đổi tên nguyên liệu: tra cứu bằng alias cũ vẫn ra cùng `ingredientId`.
4. Tra cứu bằng tên gõ sai: trả FUZZY nếu đạt ngưỡng; nguyên liệu `AI_GENERATED` không xuất hiện.
5. Tìm recipe với một ID không tồn tại: 400.
6. Cùng một nguyên liệu lặp nhiều dòng trong recipe chỉ tính một loại trong coverage.
