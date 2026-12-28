# Foodya Admin

Chạy `npm ci` rồi `npm run dev` trong thư mục `web`. Đăng nhập bằng tài khoản có vai trò `ADMIN` và trạng thái `ACTIVE`. Vite chuyển tiếp `/api` đến `http://localhost:8080`. Dùng biến môi trường `FOODYA_DEV_API_TARGET` khi backend chạy ở địa chỉ khác.

## Kiểm tra trước buổi demo

- `npm run build` kiểm tra TypeScript và tạo bản web trong `dist`. Nếu phục vụ bản build bằng máy chủ khác, cấu hình chuyển tiếp `/api` tới backend và trả về `index.html` cho các đường dẫn giao diện.
- `npm run check:api` đọc `/v3/api-docs` từ backend đang chạy. Có thể chỉ định URL bằng `npm run check:api -- http://127.0.0.1:8080/v3/api-docs`.
- Lệnh đối chiếu phương thức HTTP và đường dẫn trong `src/api` với các API admin đang hoạt động. Lệnh không gửi yêu cầu ghi dữ liệu. Kiểm thử backend và thao tác trên giao diện kiểm tra thêm trường dữ liệu, phân quyền và quy tắc nghiệp vụ.

## Đối soát ví

1. Trong **Delivery Batches**, admin có thể chạy điều phối cho các đơn đủ điều kiện. Tài xế nhận đơn qua quy trình giao hàng. Khi xác nhận lấy đơn, ví merchant nhận tiền hàng trừ hoa hồng. Với COD, ví ứng của tài xế bị trừ tổng thu hộ trừ thu nhập giao hàng. Giao thành công không phát sinh yêu cầu nộp COD. Giao thất bại sau khi lấy đơn sẽ hoàn tiền ứng và giữ nguyên khoản ghi có cho merchant.
2. Trong **Orders**, mở chi tiết đơn VNPay đã thanh toán và đã kết thúc để xử lý hoàn tiền nếu cần. Tiền vào ví khách hàng. Kiểm tra bút toán trong **Wallet Operations → Wallet balances → Ledger**.
3. Trong **Withdrawals**, chọn **Review** và đối chiếu số tiền cùng thông tin tài khoản. Bấm **Start processing** trước khi chuyển tiền bên ngoài. Nếu yêu cầu đã ở trạng thái `PROCESSING`, kiểm tra người xử lý và lịch sử ngân hàng trước khi làm tiếp để tránh chuyển trùng.
4. Khi ngân hàng xác nhận thành công, chọn **Already transferred** và nhập mã giao dịch ngân hàng. **Record transfer** lưu biên nhận. Chỉ chọn **Reject** nếu đã xác minh tiền chưa được chuyển. Nếu chưa rõ kết quả, giữ nguyên `PROCESSING` để đối soát.
5. Tra cứu biên nhận bằng bộ lọc `PAID`. **Settlement history** dành cho lịch sử quyết toán cũ. Hệ thống chặn thao tác quyết toán cũ để tránh chi trùng.
