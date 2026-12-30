# Foodya và SePay Sandbox

## Chạy thử

Dùng JDK 21, Maven, Python 3, SePay CLI đã đăng nhập Test mode và Cloudflare Tunnel trỏ đến `http://127.0.0.1:8080`. Từ thư mục `backend/`, chạy

```bash
scripts/sepay-demo.sh
```

Script dùng cơ sở dữ liệu H2 trong bộ nhớ và seed giỏ hàng của `api_customer`. Khoảng cách mẫu là 1,2 km, không tính thời tiết. Khi khởi động lại, H2 tạo lại dữ liệu. **Các giao dịch, số dư và hạn mức SePay vẫn giữ nguyên**. Link của phiên trước không còn tra được trên backend mới.

1. Mở [trang demo cục bộ](http://127.0.0.1:8080/sepay-demo) rồi bấm **Tạo đơn thanh toán**.
2. Chọn **Thanh toán trên SePay**. Trên trang SePay Sandbox, chọn thẻ, chuyển khoản hoặc NAPAS tùy phương thức khả dụng. Chỉ dùng thông tin thử nghiệm do cổng thanh toán cung cấp. Không dùng thẻ hoặc tiền thật.
3. Giữ trang Foodya để theo dõi kết quả. Trang quay về chỉ hiển thị trạng thái đã lưu. IPN từ SePay mới có thể xác nhận khoản thu của checkout.
4. Nếu muốn trình diễn webhook ngân hàng ACB, chọn ô mô phỏng QR trước khi tạo đơn rồi bấm **Mô phỏng chuyển khoản**. Đây là luồng riêng, có đối chiếu giao dịch qua CLI khi webhook chậm.

## Thiết lập và giữ bí mật

Giữ các biến trong `backend/.env` với quyền `600`. Không đưa secret vào client. Khi chuyển máy, dùng đúng phiên CLI và cấu hình Sandbox tương ứng. Các biến mẫu nằm trong [.env.example](../.env.example). Không dùng cơ sở dữ liệu có giao dịch thật.

- `FOODYA_SEPAY_MERCHANT_ID` và `FOODYA_SEPAY_SECRET_KEY` dùng ký form checkout. Chỉ chấp nhận thông tin merchant thử nghiệm. Các API trong demo dùng phiên CLI, không cần truyền API key sang trình duyệt.
- `python3 scripts/setup-sepay.py` kiểm tra tài khoản ACB, mã FD và webhook nhận tiền. Lần đầu script tạo `FOODYA_SEPAY_ACCOUNT`, `FOODYA_SEPAY_BANK_ID`, `FOODYA_SEPAY_WEBHOOK_SECRET`.
- `python3 scripts/setup-sepay-checkout.py` đặt IPN trên merchant Sandbox, tạo khóa riêng cho IPN và webhook chi tiền, đăng ký sáu tài khoản TPBank giả lập và số dư ban đầu. Script kiểm tra nhãn tài khoản và nội dung giao dịch seed để tránh nạp trùng. Khi đổi máy cần khôi phục khóa HMAC tương ứng với webhook đã đăng ký.
- Demo H2 bật sandbox riêng. Backend thông thường dùng `FOODYA_SEPAY_SANDBOX_ENABLED`, mặc định tắt khi chưa đặt biến. Chỉ bật trên dữ liệu thử. Nút rút tiền cần CLI ở máy chạy backend. Kiểm tra hạn mức bằng `sepay --env sandbox --no-input quota --json`.

## API thanh toán cho nhóm tích hợp

Dùng token Bearer của chủ đơn. Gửi `POST /api/v1/customer/orders` với địa chỉ, tọa độ và header `Idempotency-Key`. Lấy `data.orderId`. Đơn mới có trạng thái `COD / UNPAID` đến khi thanh toán online thành công.

Gọi `POST /api/v1/customer/orders/{orderId}/pay` với `{"paymentMethod":"SEPAY"}`. Số tiền được lấy trên server. Gọi lại khi giao dịch còn chờ sẽ trả lại cùng phiên. Một đơn chỉ có một luồng đang chờ.

| paymentMethod | Cách dùng data.paymentUrl |
| --- | --- |
| SEPAY | Mở trang SePay để khách tự chọn phương thức |
| SEPAY_CARD | Chọn trước thẻ quốc tế |
| SEPAY_BANK_TRANSFER | Chọn trước chuyển khoản |
| SEPAY_NAPAS | Chọn trước NAPAS VietQR |
| SEPAY_QR | Hiển thị ảnh QR ACB cho luồng mô phỏng riêng |

- Gửi link ngắn của checkout bằng `https://foodyahook.xuanhien.io.vn/api/v1/payments/sepay/checkout/{transactionRef}`. Mã bắt đầu bằng `FDG`. Nếu giao dịch đã kết thúc, link mở trang trạng thái. URL trả về không nhận địa chỉ chuyển hướng tùy ý từ client.
- Kiểm tra `GET /api/v1/customer/orders/{orderId}/payment-status`. Chỉ báo thành công khi đúng `transactionRef`, `orderPaymentStatus=PAID`, `transactionStatus=COMPLETED`, `paymentMethod=SEPAY`. Đơn chưa được merchant nhận có thể tự hủy sau 10 phút theo cấu hình mặc định.
- Riêng demo QR cục bộ dùng mã `FDO` và `POST /api/v1/customer/orders/{orderId}/sepay-simulation` với `{"transactionRef":"<mã vừa nhận>"}`. HTTP 202 chưa xác nhận tiền. Mã `FDW` dành cho `POST /api/v1/delivery/wallet/advance/top-ups`.
- Cổng thanh toán dùng [form có chữ ký](https://developer.sepay.vn/vi/cong-thanh-toan/API/don-hang/form-thanh-toan) và [IPN](https://developer.sepay.vn/vi/cong-thanh-toan/IPN). Tiền hoàn đã xác nhận vào [ví Foodya](CUSTOMER_WALLET.md).

Cả ba callback nhận POST JSON trên `https://foodyahook.xuanhien.io.vn`.

| Đường dẫn | Xác thực và xử lý |
| --- | --- |
| `/api/v1/payments/sepay/ipn` | X-Secret-Key riêng. Kiểm tra ORDER_PAID, CAPTURED, thanh toán APPROVED, mã hóa đơn, tiền tệ và số tiền |
| `/api/v1/payments/sepay/callback` | HMAC trên timestamp và body gốc. Đối chiếu ACB, mã, chiều tiền và số tiền |
| `/api/v1/payouts/sepay/callback` | HMAC riêng. Ghi nhận thông báo tiền ra và tiền vào của cặp giao dịch thử |

## Duyệt rút tiền

Chạy `npm run dev -- --host 127.0.0.1` từ `web/`. Đăng nhập [Wallet Operations](http://127.0.0.1:5173/wallets) bằng [api_admin](SEED_ACCOUNTS.md). Chọn yêu cầu TPBank mẫu của tài xế hoặc merchant, mở **Review** rồi bấm **Approve · SePay Sandbox**. API admin là `POST /api/v1/admin/wallet-withdrawals/{id}/sepay`.

Foodya kiểm tra người nhận và số dư nguồn. Mỗi lượt rút tạo hai [giao dịch mô phỏng](https://developer.sepay.vn/vi/tien-ich-khac/test-mode/mo-phong-giao-dich), một khoản trừ tại Foodya Platform và một khoản cộng tại tài khoản thử của người nhận. Đây là hai bản ghi độc lập, không chuyển tiền thật. Backend tra lại cả hai, lưu biên nhận và thông báo cho người nhận. Khi gián đoạn, tiền vẫn được giữ, chọn **Reconcile SePay** để tiếp tục. Không chuyển thủ công hoặc tạo yêu cầu mới cho cùng khoản. Truy vết bằng `sepay_payout_jobs` và `wallet_transfer_receipts`.

| FOODYA_PAYOUT_MODE | Hành vi |
| --- | --- |
| MANUAL | Admin ghi nhận chứng từ thủ công |
| SEMI_AUTO | Admin duyệt, tác vụ định kỳ thử lại phần chưa hoàn tất |
| AUTO | Tự xử lý thêm các yêu cầu TPB phù hợp của tài xế và merchant trong hạn mức |

Bản demo chọn `SEMI_AUTO`. Cấu hình theo `FOODYA_PAYOUT_AUTO_LIMIT` (500.000 đ), `FOODYA_PAYOUT_INTERVAL_MS` (15.000 ms), `FOODYA_PAYOUT_MAX_RETRIES` (tối đa 3 lượt gồm lần đầu). AUTO cần UUID admin đang hoạt động tại `FOODYA_PAYOUT_ACTOR`. H2 dùng admin seed. Không bật AUTO khi muốn trình diễn bước duyệt thủ công.

[Hạn mức Test mode](https://developer.sepay.vn/vi/tien-ich-khac/test-mode/han-muc) cho phép 500 giao dịch mô phỏng mỗi ngày. Mỗi lượt rút thành công sử dụng hai giao dịch. Dùng `mvn test` để kiểm tra lỗi, gửi lặp và phục hồi mà không tốn hạn mức.
