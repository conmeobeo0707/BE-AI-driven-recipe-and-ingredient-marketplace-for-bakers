# API Hoàn tiền / Khiếu nại

Tài liệu cho frontend. Base URL: `/api/v1`

## 1. Tổng quan

| Khái niệm | Giá trị |
|---|---|
| `type` | `REFUND` (hoàn tiền), `COMPLAINT` (khiếu nại) |
| `status` | `PENDING` → `IN_PROGRESS` → `COMPLETED` hoặc `REJECTED` |
| `reason` của REFUND (hệ thống tự gán) | `CANCELLED_PAID`, `DELIVERY_RETURNED` |
| `reason` của COMPLAINT (FE gửi lên) | `LATE_DELIVERY` (giao trễ), `MISSING_ITEM` (thiếu hàng) |
| `cause` (khi tạo đơn bù) | `PACKING_MISSING` (không trừ kho), `LOST`, `DAMAGED` (trừ kho) |

- Mọi API đều cần đăng nhập, đúng role `CUSTOMER` hoặc `MANAGER`.
- Mọi response được bọc trong `ApiResponse`. Các ví dụ "Response" bên dưới là phần dữ liệu bên trong.

## 2. Kiểu dữ liệu

```ts
type SupportRequest = {
  id: string;
  orderId: string;
  type: 'REFUND' | 'COMPLAINT';
  reason: 'CANCELLED_PAID' | 'DELIVERY_RETURNED' | 'LATE_DELIVERY' | 'MISSING_ITEM';
  status: 'PENDING' | 'IN_PROGRESS' | 'COMPLETED' | 'REJECTED';

  // Hoàn tiền
  bankName: string | null;
  accountNumber: string | null;
  accountHolder: string | null;
  refundAmount: number | null;
  proofImageUrl: string | null;

  // Khiếu nại
  description: string | null;
  items: { orderItemId: string; quantity: number }[];
  evidenceUrls: string[];
  responseText: string | null;
  cause: 'PACKING_MISSING' | 'LOST' | 'DAMAGED' | null;
  replacementOrderId: string | null;

  // Xử lý
  rejectReason: string | null;
  claimedBy: UserSummary | null; // luôn null ở API của CUSTOMER
  claimedAt: string | null;
  createdAt: string;
  resolvedAt: string | null;
};
```

## 3. API cho CUSTOMER

### 3.1. Kiểm tra được hoàn tiền không
`GET /orders/{orderId}/refund-eligibility` → `boolean`

Trả `true` khi đơn `CANCELLED` hoặc `RETURNED`, đã thanh toán và chưa có yêu cầu hoàn tiền (yêu cầu bị từ chối không tính). Dùng để ẩn/hiện nút "Yêu cầu hoàn tiền".

### 3.2. Tạo yêu cầu hoàn tiền
`POST /orders/{orderId}/refund-requests` → `SupportRequest`

```json
{
  "bankName": "Vietcombank",
  "accountNumber": "0123456789",
  "accountHolder": "NGUYEN VAN A"
}
```

FE không gửi số tiền, hệ thống lấy theo tổng đơn.
Lỗi: `REFUND_NOT_ALLOWED`.

### 3.3. Upload ảnh bằng chứng
`POST /support-requests/evidences` → `string` (URL ảnh)

`multipart/form-data`, field `file`. Nhận JPG, PNG, WEBP, tối đa 5MB. Mỗi lần một ảnh.

### 3.4. Tạo khiếu nại
`POST /orders/{orderId}/complaints` → `SupportRequest`

Giao trễ:
```json
{ "reason": "LATE_DELIVERY", "description": "Quá giờ hẹn chưa nhận được bánh" }
```

Thiếu hàng (upload ảnh ở 3.3 trước, rồi gửi URL):
```json
{
  "reason": "MISSING_ITEM",
  "description": "Thiếu 1 bánh",
  "items": [{ "orderItemId": "<uuid>", "quantity": 1 }],
  "evidenceUrls": ["<url>"]
}
```

| | `LATE_DELIVERY` | `MISSING_ITEM` |
|---|---|---|
| Trạng thái đơn | `PENDING`, `CONFIRMED`, `READY_TO_SHIP`, `SHIPPING` | `DELIVERED` |
| Bắt buộc | `description` | `description`, `items`, `evidenceUrls` |
| Gửi lại | Khi không còn yêu cầu đang `PENDING`/`IN_PROGRESS` | Chỉ khi yêu cầu trước bị `REJECTED` |

Với `MISSING_ITEM`: đơn bù không được khiếu nại tiếp, `orderItemId` không được trùng và `quantity` không vượt số đã mua.

Vi phạm điều kiện trả về `INVALID_REQUEST_STATE`.

### 3.5. Xem yêu cầu của một đơn
`GET /orders/{orderId}/support-requests` → `SupportRequest[]`, mới nhất trước.

## 4. API cho MANAGER

### 4.1. Danh sách
`GET /support-requests?status=PENDING&page=0&size=10&sort=createdAt,desc`

`status` không bắt buộc. Response là một trang (`content`, `totalElements`, `totalPages`...). Nên luôn truyền `sort`.

### 4.2. Nhận xử lý
`PATCH /support-requests/{id}/claim` (không có body)

Chỉ yêu cầu `PENDING`. Sau khi nhận, chỉ người nhận được xử lý tiếp.

### 4.3. Nút nào hiện khi nào

| Điều kiện | Hành động |
|---|---|
| `PENDING` | Nhận xử lý |
| `IN_PROGRESS`, của mình, `type = REFUND` | Xác nhận hoàn tiền, Từ chối |
| `IN_PROGRESS`, của mình, `LATE_DELIVERY` | Phản hồi, Từ chối |
| `IN_PROGRESS`, của mình, `MISSING_ITEM` | Tạo đơn bù, Từ chối |
| `COMPLETED`, `REJECTED` hoặc của người khác | Chỉ xem |

### 4.4. Xác nhận đã hoàn tiền
1. `POST /support-requests/proofs` (giống 3.3) → URL ảnh chuyển khoản.
2. `PATCH /support-requests/{id}/complete`

```json
{ "proofImageUrl": "<url>" }
```

Hệ thống tự tạo phiếu chi, nên hỏi xác nhận trước khi gọi.

### 4.5. Từ chối
`PATCH /support-requests/{id}/reject`
```json
{ "reason": "Ảnh không rõ" }
```

### 4.6. Phản hồi giao trễ
`PATCH /support-requests/{id}/reply`
```json
{ "responseText": "Shop xin lỗi, đơn đang trên đường giao." }
```
Yêu cầu chuyển sang `COMPLETED`.

### 4.7. Tạo đơn giao bù (`MISSING_ITEM`)
1. `GET /support-requests/{id}/shipping-rates` → danh sách giá ship.
2. Manager chọn một giá và nguyên nhân.
3. `POST /support-requests/{id}/replacement`

```json
{ "cause": "PACKING_MISSING", "rateId": "<rateId lấy ở bước 1>" }
```

Yêu cầu chuyển sang `COMPLETED`, response có `replacementOrderId`. Khách không phải trả tiền.

## 5. Mã lỗi

### Yêu cầu hoàn tiền / khiếu nại

| Mã | HTTP | Ý nghĩa | FE nên làm |
|---|---|---|---|
| `SUPPORT_REQUEST_NOT_FOUND` | 404 | Không có yêu cầu | Tải lại danh sách |
| `REFUND_NOT_ALLOWED` | 409 | Đơn không đủ điều kiện hoàn tiền | Tải lại trạng thái đơn |
| `INVALID_REQUEST_STATE` | 409 | Sai trạng thái, sai loại hoặc sai điều kiện | Báo lỗi và tải lại dữ liệu |
| `NOT_CLAIMED_BY_YOU` | 403 | Người khác đang xử lý | Tải lại, chuyển sang chỉ xem |

### Upload và URL ảnh

| Mã | HTTP | Ý nghĩa | FE nên làm |
|---|---|---|---|
| `FILE_REQUIRED` | 400 | Chưa gửi file | Yêu cầu chọn ảnh |
| `FILE_TOO_LARGE` | 400 | File quá lớn (tối đa 5MB) | Kiểm tra dung lượng trước khi upload |
| `INVALID_FILE_TYPE` | 400 | Không phải JPG, PNG, WEBP | Giới hạn bằng `accept="image/jpeg,image/png,image/webp"` |
| `FILE_STORAGE_FAILED` | 500 | Server không lưu được file | Cho phép thử lại |
| `INVALID_FILE_URL` | 400 | URL ảnh không hợp lệ | Chỉ gửi URL do API upload trả về |

### Từ phần đơn hàng

| Mã | Ý nghĩa | FE nên làm |
|---|---|---|
| `ORDER_NOT_FOUND` | Không có đơn, hoặc đơn của người khác | Báo không tìm thấy đơn |
| `CUSTOMER_NOT_FOUND` | Tài khoản chưa có hồ sơ khách | Báo lỗi tài khoản |