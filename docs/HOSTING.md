# Đưa Quản Lý Quán Ăn lên mạng

Nhánh triển khai là [deploy](https://github.com/nguyenthanhbinh888/quan_ly_quan_an_2.0/tree/deploy). Vercel phục vụ giao diện, Render chạy API và Aiven lưu MySQL cùng ảnh món ăn. Chỉ backend có thông tin kết nối database.

## 1. Chuyển dữ liệu vào MySQL có sẵn trên Aiven

1. Trong [Aiven Console](https://console.aiven.io/), mở đúng dịch vụ MySQL. Tạo một database **trống** dành riêng cho app, ví dụ `restaurant_management`. Giữ nguyên các database khác. Ghi lại Host, Port, User và tải chứng chỉ CA của dự án từ trang Overview. Nếu dịch vụ giới hạn IP, cho phép máy chuyển dữ liệu và IP đi ra của dịch vụ Render.
2. Tạm dừng ghi đơn trên máy cũ trong lúc chuyển. Kiểm tra bản sao lưu. Chuyển dữ liệu **trước khi chạy backend Render** vì lần khởi động đầu tiên sẽ chạy Flyway.
3. Dùng PowerShell 7 ở thư mục gốc, với `mysql.exe` và `mysqldump.exe` của MySQL 8 trong PATH. Lệnh dưới đây hỏi thông tin Aiven. Chọn đúng database trống và đường dẫn đến chứng chỉ đã tải.

```powershell
./scripts/Copy-MySqlToAiven.ps1 -DbHost (Read-Host 'Host') -DbPort (Read-Host 'Port') -Database (Read-Host 'Database') -Username (Read-Host 'User') -CaFile (Read-Host 'Duong dan ca.pem')
```

Script đọc cấu hình MySQL nguồn từ `.env`, hỏi mật khẩu Aiven trong ô ẩn rồi kết nối bằng TLS có [xác minh chứng chỉ và tên máy chủ](https://aiven.io/docs/platform/concepts/tls-ssl-certificates). Script từ chối đích đã có bảng, sao chép toàn bộ bảng gồm cả lịch sử Flyway, đối chiếu số dòng và kiểm tra nội dung các tệp `/api/uploads/` được thực đơn tham chiếu. Bản SQL tạm được xóa khi lệnh kết thúc. Dữ liệu nguồn vẫn còn trên máy. Nếu lệnh bị gián đoạn sau khi tạo bảng, kiểm tra database đó và dùng database trống khác để thử lại.

Không đưa `.env`, chứng chỉ, tệp SQL, dữ liệu khách hay mật khẩu lên GitHub. Không chạy bộ kiểm thử Maven trên database đang sử dụng vì test sửa dữ liệu tài khoản và đơn hàng.

## 2. Giao diện trên Vercel

- Trong [Vercel](https://vercel.com/new), import kho GitHub, chọn **Root Directory** là `frontend` và framework **Vite**. [vercel.json](../frontend/vercel.json) đặt lệnh build và thư mục `dist`.
- Trong **Settings → Environments → Production → Branch Tracking**, chọn [nhánh sản xuất](https://vercel.com/docs/git) là `deploy`. Lấy domain Production cố định, ví dụ `https://ten-quan.vercel.app`. Bước 4 sẽ kết nối giao diện với API.
- Nếu Vercel import từ `main` ban đầu, tạo deployment mới từ nhánh `deploy` sau khi đổi Branch Tracking.

## 3. API trên Render

Trong [Render Dashboard](https://dashboard.render.com/), chọn **New → Blueprint**, kết nối cùng kho, chọn nhánh `deploy` và dùng [render.yaml](../render.yaml) ở gốc. Render build Docker từ `backend`, tự cấp cổng `PORT`, tạo `JWT_SECRET` một lần và kiểm tra `/api/health`. [Blueprint](https://render.com/docs/blueprint-spec) yêu cầu nhập các giá trị sau khi tạo lần đầu.

| Biến | Giá trị |
|---|---|
| `DB_HOST`, `DB_PORT` | Host và Port từ Aiven, bỏ giao thức và đường dẫn |
| `DB_NAME` | Tên database vừa nhận dữ liệu |
| `DB_USERNAME`, `DB_PASSWORD` | Tài khoản MySQL có quyền quản lý bảng của database này |
| `AIVEN_CA_CERT` | Toàn bộ nội dung `ca.pem`, gồm cả dòng BEGIN và END, giữ nguyên xuống dòng |
| `CORS_ALLOWED_ORIGINS` | Domain Production Vercel có `https://`, bỏ dấu `/` cuối và đường dẫn. Phân cách các domain tin cậy bằng dấu phẩy |
| `INITIAL_ADMIN_PASSWORD`, `INITIAL_STAFF_PASSWORD` | Hai mật khẩu mới khác nhau cho `admin` và `staff01`, tối thiểu 12 ký tự, tối đa 72 byte UTF-8 |

Khi chạy lần đầu, backend chỉ thay mật khẩu mẫu, kể cả mật khẩu mẫu do test trên máy tạo lại. Tài khoản đã có mật khẩu riêng giữ nguyên. Sau khi xác nhận đăng nhập thành công, xóa hai biến `INITIAL_*` khỏi Render và lưu mật khẩu trong trình quản lý mật khẩu. Khởi động lại không đặt lại mật khẩu riêng. Khi Aiven thay CA, cập nhật `AIVEN_CA_CERT` và triển khai lại.

## 4. Kết nối và nghiệm thu

1. Mở `https://ten-api.onrender.com/api/health` và kiểm tra `data.status` là `UP`. Thay tên miền ví dụ bằng URL Render thực tế.
2. Trên Vercel, đặt `VITE_API_BASE_URL=https://ten-api.onrender.com/api` cho Production rồi **Redeploy** nhánh `deploy`. Chỉ đưa giá trị công khai vào [biến VITE_*](https://vercel.com/docs/frameworks/frontend/vite).
3. Mở `/#/thuc-don`, kiểm tra món và ảnh. Đăng nhập, đối chiếu lịch sử đơn, doanh thu và giờ hiển thị với máy cũ. Chỉ chuyển sang ghi đơn trên web sau khi xác nhận dữ liệu. Các thay đổi giữa hai database không tự đồng bộ.

Blueprint dùng [Render Free](https://render.com/docs/free) ở Singapore để thử nghiệm. Dịch vụ có thể ngủ sau 15 phút và cần khoảng một phút để khởi động lại. Ảnh mới lưu trong bảng `uploaded_images`, cần theo dõi dung lượng Aiven. Nếu dùng để kinh doanh, chọn gói Render phù hợp với vận hành liên tục và xem [điều kiện sử dụng Vercel](https://vercel.com/legal/terms) vì Hobby dành cho mục đích cá nhân, phi thương mại.
