# Ví hoàn tiền của khách hàng

Đơn SePay đã thu tiền được hoàn toàn bộ vào ví Foodya nếu bị hủy hoặc giao thất bại. Admin có thể hoàn tiền đơn đã giao bằng `POST /api/v1/admin/orders/{orderId}/refund`. Đơn đang xử lý cần đóng trước khi hoàn. Kiểm tra `data.refunded`.

Mỗi khoản thu chỉ được hoàn một lần. Nếu IPN checkout xác nhận sau khi đơn đóng hoặc đã thu COD, khoản thu đó được hoàn vào ví. Với QR ngân hàng trực tiếp, webhook sai số tiền, đến sau khi đóng đơn hoặc ghi nhận khoản thứ hai được lưu để đối chiếu thủ công. Xem [hướng dẫn SePay Sandbox](SEPAY_SANDBOX.md).

## API cho ứng dụng

Gửi token của khách hàng trong `Authorization: Bearer <token>`. Backend xác định chủ ví từ phiên đăng nhập. Các đường dẫn sau có tiền tố `/api/v1/customer/wallet`.

| Phương thức | Đường dẫn | Dữ liệu trả về trong `data` |
| --- | --- | --- |
| GET | Đường dẫn gốc | Danh sách ví. Dùng `balance` của ví `CUSTOMER` làm số dư có thể rút. Trước lần ghi sổ đầu tiên, số dư bằng 0 và `walletId` có thể trống. |
| GET | `/transactions?limit=50` | Các bút toán mới nhất, giới hạn từ 1 đến 200. `CUSTOMER_REFUND` có `transactionId`, `orderId` và `paymentTransactionId` của lần thanh toán gốc. |
| POST | `/withdrawals` | Yêu cầu rút tiền, gồm `requestId` và trạng thái. |
| GET | `/withdrawals` | Lịch sử yêu cầu, lý do từ chối hoặc biên nhận khi đã chuyển. |
| POST | `/withdrawals/{id}/cancel` | Hủy yêu cầu của chính khách khi còn `PENDING`. |

Khi tạo yêu cầu, gửi số tiền nguyên dương theo VND. Giữ số tài khoản ở dạng chuỗi để bảo toàn số 0 ở đầu.

```json
{
  "amount": 50000,
  "bankCode": "DEMO",
  "bankName": "Ngân hàng mẫu",
  "accountName": "NGUYEN VAN A",
  "accountNumber": "0012345678"
}
```

Tạo một `Idempotency-Key` cho mỗi lần khách xác nhận rút, tối đa 80 ký tự. Gửi lại đúng khóa và nội dung khi mất kết nối để nhận lại yêu cầu cũ. Dùng lại khóa với nội dung khác sẽ bị từ chối. Header này là tùy chọn để tương thích với các client cũ. Khi thiếu khóa, mỗi lần gửi có thể tạo một yêu cầu mới.

## Số dư và chứng từ

Ví dụ, khách được hoàn 120.000đ và yêu cầu rút 50.000đ. Số dư khả dụng ngay sau yêu cầu là 70.000đ.

- `PENDING` giữ 50.000đ. Khách hủy hoặc admin từ chối thì số dư trở về 120.000đ.
- `PROCESSING` khóa quyền hủy của khách khi admin bắt đầu chuyển tiền bên ngoài Foodya. Nếu ngân hàng xác nhận chuyển thất bại, admin từ chối kèm lý do để trả lại số tiền đã giữ.
- `PAID` ghi nhận chuyển khoản thành công. Số dư vẫn là 70.000đ. Biên nhận có `receiptId`, `bankTransactionId`, số tiền, thông tin người nhận, ngân hàng, tài khoản và thời điểm ghi nhận.

Khoản hoàn vào ví có mã bút toán nội bộ. Mã giao dịch ngân hàng chỉ phát sinh khi admin xác nhận chuyển khoản. Các giao dịch đã mang trạng thái `REFUNDED` từ trước khi có ví không được tự động cộng lại.
