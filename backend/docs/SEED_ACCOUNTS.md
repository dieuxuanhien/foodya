# Seed Accounts For API/OpenAPI Usage

This document lists deterministic seeded accounts available from Flyway seeds and how to get JWT tokens quickly for Swagger/OpenAPI testing.

## Purpose

- Convenient role-based login for manual API testing.
- Fast token generation for Swagger "Authorize" flow.
- Traceability to seed migrations.

## Seed Source Migrations

- `backend/src/main/resources/db/migration/V10__seed_test_data_hcmc.sql`
- `backend/src/main/resources/db/migration/V12__seed_api_route_smoke_data.sql`
- `backend/src/main/java/db/migration/V49__seed_demo_wallets.java`

## Credentials

All accounts below use the same password:

- `Strong@123`

## V12 API Smoke Accounts (Recommended For OpenAPI)

| Role | Username | Email | User ID |
| --- | --- | --- | --- |
| ADMIN | `api_admin` | `api_admin@foodya.local` | `12121212-1212-1212-1212-121212121212` |
| MERCHANT | `api_merchant` | `api_merchant@foodya.local` | `13131313-1313-1313-1313-131313131313` |
| DELIVERY | `api_delivery` | `api_delivery@foodya.local` | `14141414-1414-1414-1414-141414141414` |
| CUSTOMER | `api_customer` | `api_customer@foodya.local` | `15151515-1515-1515-1515-151515151515` |

## V10 HCMC Demo Accounts

| Role | Username | Email | User ID |
| --- | --- | --- | --- |
| ADMIN | `admin_foodya` | `admin@foodya.local` | `11111111-1111-1111-1111-111111111111` |
| MERCHANT | `merchant_pho` | `merchant_pho@foodya.local` | `22222222-2222-2222-2222-222222222222` |
| MERCHANT | `merchant_pizza` | `merchant_pizza@foodya.local` | `33333333-3333-3333-3333-333333333333` |
| MERCHANT | `merchant_sushi` | `merchant_sushi@foodya.local` | `44444444-4444-4444-4444-444444444444` |
| DELIVERY | `delivery_user` | `delivery@foodya.local` | `55555555-5555-5555-5555-555555555555` |
| CUSTOMER | `customer_alice` | `alice@foodya.local` | `66666666-6666-6666-6666-666666666666` |
| CUSTOMER | `customer_bob` | `bob@foodya.local` | `77777777-7777-7777-7777-777777777777` |
| CUSTOMER | `customer_carol` | `carol@foodya.local` | `88888888-8888-8888-8888-888888888888` |
| CUSTOMER | `customer_david` | `david@foodya.local` | `99999999-9999-9999-9999-999999999999` |

## Demo ví và đối soát từ V49

Khi khởi động backend từ thư mục `backend/`, Spring Boot đọc `.env` và Flyway chạy migration còn thiếu. V49 chạy một lần cho bộ tài khoản V10/V12 gốc nếu các tài khoản còn hoạt động và chưa có ví. Khởi động lại không đặt lại số dư hoặc tạo thêm yêu cầu. Dùng `spring.flyway.placeholders.walletdemo=false` trước lần chạy V49 nếu muốn bỏ qua dữ liệu ví demo. Các mã bắt đầu bằng `DEMO49-` và tài khoản ngân hàng `DEMO-*` chỉ dùng để mô phỏng.

| Tài khoản | Ví | Số dư khả dụng ngay sau V49 |
| --- | --- | ---: |
| `api_merchant` | Merchant | 127.800 đ |
| `api_delivery` | Chính | 10.000 đ |
| `api_delivery` | Ứng | 396.000 đ |
| `api_customer` | Khách hàng | 25.000 đ |
| `delivery_user` | Chính | 0 đ |
| `delivery_user` | Ứng | 50.000 đ |

- **Rút tiền** — Dùng `api_admin` mở Wallet Operations. Có ba yêu cầu chờ xử lý của merchant, tài xế và khách hàng, một yêu cầu đang xử lý, ba biên nhận đã trả, một yêu cầu bị từ chối và một yêu cầu đã hủy. Các khoản chờ đã được trừ khỏi số dư khả dụng. Khi ghi nhận đã chuyển, nhập mã giao dịch mô phỏng mới để tránh trùng.
- **SePay** — Đơn `DEMO49-ONLINE` đã giao và thanh toán 104.000 đ, có thể thử hoàn tiền trên trang Orders. Đơn `DEMO49-REFUND` giao thất bại sau khi lấy hàng và đã hoàn 60.000 đ vào ví khách.
- **COD** — Đơn `DEMO49-COD` thu 104.000 đ, tài xế đã ứng 89.000 đ và giữ 15.000 đ tiền giao hàng. Đơn `DEMO49-COD-FAILED` đã trả lại 45.000 đ vào ví ứng, merchant vẫn giữ 38.250 đ.
- **Thử lấy đơn** — `api_delivery` đủ ứng 89.000 đ cho `API-SMOKE-ASSIGNED-001`. `delivery_user` thiếu 136.000 đ để ứng 186.000 đ cho `ORD20260331002`. V49 chỉ gán tài xế nếu hai đơn mẫu này vẫn là COD chưa thu tiền, còn ở trạng thái `ASSIGNED`, chưa có tài xế và chưa thuộc chuyến ghép.

## Quick Token Retrieval

Example login request:

```bash
curl -s -X POST http://localhost:8080/api/v1/auth/login \
  -H 'Content-Type: application/json' \
  -d '{"usernameOrEmail":"api_customer","password":"Strong@123"}'
```

Response path to use in Swagger Authorize:

- `$.data.accessToken`

## V50 · Gợi ý món và điều phối

Flyway thêm dữ liệu minh họa khi nâng cấp từ V49. Cấu hình `spring.flyway.placeholders.walletdemo=false` bỏ qua cả hai nhóm dữ liệu của V50. Khi chạy lại ứng dụng, Flyway giữ nguyên dữ liệu đã có.

**Gợi ý món ăn.** Tại API Smoke Bistro của `api_merchant` có thêm bốn món mẫu. Có thể tìm theo vị trí 10.775, 106.700 rồi hỏi tiếp về một vị trí trong danh sách vừa nhận, chẳng hạn “Có món nào rẻ hơn món thứ hai không?”. Giá so sánh lấy từ thực đơn hiện tại. Thứ tự gợi ý thực tế phụ thuộc câu hỏi và cấu hình truy xuất.

| Món | Giá mỗi phần | Thông tin phục vụ bộ lọc dị ứng |
|---|---:|---|
| Phở gà xé | 42.000 đ | Cá |
| Phở bò tái | 58.000 đ | Đậu nành, gluten |
| Phở bò trộn | 68.000 đ | Đậu phộng, đậu nành, gluten |
| Phở gà đặc biệt | 79.000 đ | Chưa xác định |

Khi khách khai báo dị ứng đậu phộng, cả phở bò trộn và phở gà đặc biệt đều bị loại. V50 cung cấp văn bản tìm kiếm và thông tin món. Migration không gọi mô hình để tạo véc-tơ.

**Điều phối.** Mở **Delivery Batches** và tìm chuyến `50000000-0050-4050-8050-000000000010` của `api_delivery`. Chuyến mẫu có trạng thái `PARTIAL`. Lộ trình dự kiến gồm lấy và giao đơn `DEMO49-COD`, sau đó lấy và giao đơn `DEMO50-CANCELLED`. Đơn thứ hai bị hủy trước khi lấy nên hai mốc thực tế để trống. Đây là dữ liệu minh họa, không dùng để đánh giá thuật toán.

Chuyến chỉ được tạo nếu đơn `DEMO49-COD` gốc còn phù hợp và chưa thuộc chuyến khác. Phiên tài xế đã kết thúc. V50 giữ nguyên các số dư và biên nhận, không tạo yêu cầu rút tiền hoặc phiên trực tuyến.

## Swagger/OpenAPI Workflow

1. Open `http://localhost:8080/swagger-ui.html`.
2. Call `POST /api/v1/auth/login` with a seeded account.
3. Copy `data.accessToken` from response.
4. Click `Authorize` and paste the token value.
5. Execute secured APIs by role:
   - Customer routes: `api_customer`
   - Merchant routes: `api_merchant`
   - Delivery routes: `api_delivery`
   - Admin routes: `api_admin`

## Notes

- Tokens are JWT and expire based on `foodya.security.access-token-minutes`.
- Refresh flow is available at `POST /api/v1/auth/refresh` using `data.refreshToken`.
- For stable manual API route coverage, prefer the V12 `api_*` accounts.

Xem [hướng dẫn SePay Sandbox](SEPAY_SANDBOX.md) để duyệt rút tiền TPBank thử nghiệm trên trang Wallet Operations.
