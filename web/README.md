# Foodya Admin

Chạy `npm ci` rồi `npm run dev` trong thư mục `web`. Đăng nhập bằng tài khoản có vai trò `ADMIN` và trạng thái `ACTIVE`. Vite chuyển tiếp `/api` đến `http://localhost:8080`. Dùng biến môi trường `FOODYA_DEV_API_TARGET` khi backend chạy ở địa chỉ khác.

## Kiểm tra trước buổi demo

- `npm test` chạy kiểm thử đối chiếu chứng từ và thứ tự điểm dừng với Node.js 22.6 trở lên.
- `npm run build` kiểm tra TypeScript và tạo bản web trong `dist`. Nếu phục vụ bản build bằng máy chủ khác, cấu hình chuyển tiếp `/api` tới backend và trả về `index.html` cho các đường dẫn giao diện.
- `npm run check:api` đọc `/v3/api-docs` từ backend đang chạy. Có thể chỉ định URL bằng `npm run check:api -- http://127.0.0.1:8080/v3/api-docs`.
- Lệnh đối chiếu phương thức HTTP và đường dẫn trong `src/api` với các API admin đang hoạt động. Lệnh không gửi yêu cầu ghi dữ liệu. Kiểm thử backend và thao tác trên giao diện kiểm tra thêm trường dữ liệu, phân quyền và quy tắc nghiệp vụ.

## Đối soát ví

1. Trong **Delivery Batches**, admin có thể chạy điều phối cho các đơn đủ điều kiện. Đơn `ACCEPTED` và `PREPARING` đều được xét nếu chưa có tài xế và chưa thuộc chuyến nào. Trong **Details**, cột **Stop** đánh số theo lộ trình chung. Chuyến cũ thiếu thứ tự chung hiển thị thứ tự lấy và giao riêng. Khi xác nhận lấy đơn, ví merchant nhận tiền hàng trừ hoa hồng. Với COD, ví ứng của tài xế bị trừ tổng thu hộ trừ thu nhập giao hàng. Giao thành công không phát sinh yêu cầu nộp COD. Giao thất bại sau khi lấy đơn sẽ hoàn tiền ứng và giữ nguyên khoản ghi có cho merchant.
2. Trong **Orders**, mở chi tiết đơn SePay đã thanh toán và đã kết thúc để xử lý hoàn tiền nếu cần. Tiền vào ví khách hàng. Kiểm tra bút toán trong **Wallet Operations → Wallet balances → Ledger**.
3. Trong **Withdrawals**, chọn **Review** và đối chiếu số tiền cùng thông tin tài khoản. Bấm **Start processing** trước khi chuyển tiền bên ngoài. Nếu yêu cầu đã ở trạng thái `PROCESSING`, kiểm tra người xử lý và lịch sử ngân hàng trước khi làm tiếp để tránh chuyển trùng.
4. Khi ngân hàng xác nhận thành công, chọn **Already transferred**. Nhập mã ngân hàng, số tài khoản gồm cả số 0 ở đầu, tên chủ tài khoản, số tiền nguyên đồng và mã giao dịch theo chứng từ. **Record transfer** lưu biên nhận. Nếu không khớp hoặc chưa rõ kết quả, giữ nguyên `PROCESSING` và kiểm tra lại sao kê. Không chuyển lần thứ hai. Chỉ chọn **Reject** sau khi xác minh tiền chưa được chuyển.
5. Tra cứu biên nhận bằng bộ lọc `PAID`. **Settlement history** dành cho lịch sử quyết toán cũ. Hệ thống chặn thao tác quyết toán cũ để tránh chi trùng.

## Dữ liệu gửi từ web quản trị

- `POST /api/v1/admin/wallet-withdrawals/{id}/pay` nhận `bankTransactionId`, `bankCode`, `accountNumber`, `accountName`, `amount` và trường tùy chọn `note`. Backend kiểm tra chứng từ do admin nhập với yêu cầu đang khóa. Tên chủ tài khoản có thể viết không dấu. Mã giao dịch ngân hàng chỉ được gắn với một yêu cầu. Gửi lại cùng chứng từ cho chính yêu cầu đó trả về biên nhận đã lưu.
- `POST /api/v1/admin/wallet-withdrawals/{id}/reject` nhận `reason`. Khi trạng thái là `PROCESSING`, admin phải xác nhận `noTransferConfirmed=true` để hoàn khoản đã giữ.
- Việc đối chiếu dựa trên thông tin admin nhập từ chứng từ. Hệ thống không kết nối trực tiếp với ngân hàng để chuyển tiền hoặc xác minh sao kê.

Xem [hướng dẫn SePay Sandbox](../backend/docs/SEPAY_SANDBOX.md) để duyệt rút tiền TPBank thử nghiệm trên trang Wallet Operations.
