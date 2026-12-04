# HVH PDF Backend

Backend Java 21 / Spring Boot, dùng MySQL 8.4, Flyway, PDFBox và LibreOffice.
Frontend nằm trong [`../frontend`](../frontend/README.md).
Xem [README gốc](../README.md) để setup cả FE và BE.

Các lệnh trong tài liệu này chạy từ thư mục **`pdf_tools/`**.

## 1. Khởi tạo cấu hình

Cần Bash và OpenSSL:

```bash
bash scripts/init-env.sh
```

Script sinh `.env` từ `.env.example`, tạo mật khẩu MySQL và JWT secret ngẫu nhiên,
đặt quyền file `600`. Nếu `.env` đã tồn tại, script không ghi đè.
Giữ cấu hình đang có nếu database đã được khởi tạo.

Nếu tự copy `.env.example`, cần điền các giá trị sau:

| Biến | Ý nghĩa |
| --- | --- |
| `MYSQL_PASSWORD` | Mật khẩu user MySQL `pdfuser` do Compose tạo |
| `MYSQL_ROOT_PASSWORD` | Mật khẩu root MySQL |
| `SPRING_DATASOURCE_PASSWORD` | Mật khẩu khi Java chạy trên host; phải khớp `MYSQL_PASSWORD` nếu dùng MySQL Compose |
| `JWT_SECRET` | Secret ngẫu nhiên tối thiểu 32 ký tự; script tạo chuỗi hex từ 32 byte ngẫu nhiên |

Giá trị trong `.env` để không có dấu nháy để dùng được với cả Compose và Spring
properties import. `.env` không được commit. Không cần cấu hình Google để chạy
đăng nhập tài khoản/mật khẩu.

## 2. Chọn cách chạy backend

### Cách A: Docker cho cả backend và MySQL

Cần Docker và Docker Compose v2:

```bash
docker compose up -d --build --wait
docker compose ps
docker compose logs -f backend
```

Image backend đã cài Java runtime, LibreOffice Writer/Calc/Impress, qpdf và font.
Máy host không cần cài các thành phần này. Backend trong Docker dùng profile
`prod`, lấy cấu hình qua environment của Compose; Swagger tắt ở profile này.

Cổng mặc định trên host:

- Backend: **http://localhost:8080**.
- MySQL: **127.0.0.1:3306**, database `pdfapp`, user `pdfuser`.
- MySQL và backend chỉ bind cổng vào loopback của máy host.

Compose chỉ chứa hai service `mysql` và `backend`. Chạy frontend riêng:

```bash
cd ../frontend
npm ci
npm run dev
```

### Cách B: Java trên host + MySQL Docker

Cần JDK 21, Docker Compose, LibreOffice và qpdf. Ví dụ cài các công cụ xử lý
trên Ubuntu/Debian:

```bash
sudo apt-get update
sudo apt-get install -y openjdk-21-jdk libreoffice-writer libreoffice-calc libreoffice-impress qpdf fonts-noto-core fonts-noto-cjk fonts-liberation fonts-dejavu-core
```

Kiểm tra môi trường:

```bash
java -version
./mvnw -version
soffice --version
qpdf --version
```

Đảm bảo cả Java và Maven Wrapper dùng JDK 21. Sau đó:

```bash
docker compose up -d --wait mysql
./mvnw spring-boot:run
```

Nếu backend Docker đang chạy, dừng bằng `docker compose stop backend` trước khi
chạy Java trực tiếp để tránh trùng cổng.

Profile mặc định là `local`; Spring tự đọc `.env` từ working directory hiện tại.
Khi chạy trong IDE, chọn JDK 21, main class
`com.hoamzdev.pdf_tools.PdfToolsApplication`, working directory là `pdf_tools/`.
Maven Wrapper tải Maven và dependencies trong lần chạy đầu.
Nếu wrapper chưa có quyền thực thi, dùng `chmod +x mvnw`.

### Dùng MySQL đã cài sẵn

Bỏ bước chạy service `mysql`. Tạo database `pdfapp` với charset `utf8mb4`,
collation `utf8mb4_unicode_ci`, cấp quyền cho user ứng dụng rồi chỉnh `.env`:

```dotenv
SPRING_DATASOURCE_URL=jdbc:mysql://localhost:3306/pdfapp?connectionTimeZone=UTC
SPRING_DATASOURCE_USERNAME=pdfuser
SPRING_DATASOURCE_PASSWORD=<mat-khau-user-mysql>
```

Flyway tự tạo bảng bằng migration khi backend khởi động. Hibernate dùng
`ddl-auto: validate`, không tự sửa schema. File PDF không được lưu trong MySQL.

## 3. Kiểm tra backend và frontend

```bash
curl http://localhost:8080/actuator/health
curl http://localhost:8080/api/v1/info/status
```

Cả hai trả JSON có `"status":"UP"`. Khi FE chạy, kiểm tra thêm proxy:

```bash
curl http://localhost:5173/api/v1/info/status
```

Với profile `local`, mở Swagger tại **http://localhost:8080/swagger-ui.html**;
OpenAPI JSON ở `/v3/api-docs`. Profile `prod` tắt Swagger.

FE mặc định chạy ở `http://localhost:5173`, dùng mode `proprietary` với Spring
auth. Đăng ký từ giao diện FE hoặc API `/api/v1/auth/register`. Không có user
hay mật khẩu mặc định; user mới có vai trò USER, kể cả người đăng ký đầu tiên.

## 4. Cấu hình cổng và URL

Cấu hình mặc định trong `.env.example`:

```dotenv
MYSQL_PORT=3306
BACKEND_PORT=8080
SPRING_DATASOURCE_URL=jdbc:mysql://localhost:3306/pdfapp?connectionTimeZone=UTC
FRONTEND_URL=http://localhost:5173
CORS_ALLOWED_ORIGINS=http://localhost:5173,http://tauri.localhost,tauri://localhost
GOOGLE_REDIRECT_URI=http://localhost:5173/login/oauth2/code/google
AUTH_COOKIE_SECURE=false
LIBREOFFICE_EXECUTABLE=soffice
```

| Trường hợp | Cách thay đổi |
| --- | --- |
| Đổi cổng backend Docker | Sửa `BACKEND_PORT`, chạy lại `docker compose up -d backend`; cổng bên trong container vẫn là 8080 |
| Đổi cổng Java trên host | Thêm `SERVER_PORT` vào `.env`, restart Java; `BACKEND_PORT` không đổi cổng của Java |
| Đổi cổng MySQL Docker | Sửa `MYSQL_PORT`; nếu Java chạy trên host, sửa cả cổng trong `SPRING_DATASOURCE_URL` |
| Đổi cổng frontend | Sửa `FRONTEND_URL`, `CORS_ALLOWED_ORIGINS` và `GOOGLE_REDIRECT_URI` theo origin mới, restart BE |
| Đổi đường dẫn LibreOffice trên host | Sửa `LIBREOFFICE_EXECUTABLE` tới executable thực tế |

Ví dụ BE trên host dùng 8081: thêm `SERVER_PORT=8081` ở BE và
`BACKEND_URL=http://localhost:8081` vào `frontend/.env.local`, rồi restart cả hai.
Giữ `VITE_API_BASE_URL=/` ở FE; không thêm `/api/v1` vào base URL.

Trong Compose, datasource của backend luôn trỏ tới `mysql:3306`, không dùng
`localhost` hoặc cổng publish của host. Các biến từ environment thực tế được ưu
tiên hơn `.env` khi chạy Spring local.

## 5. Đăng nhập Google (tùy chọn)

Trong `.env`, điền OAuth client loại Web application và giữ URL local như sau:

```dotenv
GOOGLE_CLIENT_ID=<web-client-id>.apps.googleusercontent.com
GOOGLE_CLIENT_SECRET=<client-secret>
GOOGLE_REDIRECT_URI=http://localhost:5173/login/oauth2/code/google
FRONTEND_URL=http://localhost:5173
AUTH_COOKIE_SECURE=false
```

Đăng ký chính xác `GOOGLE_REDIRECT_URI` trong Authorized redirect URIs của
Google Cloud; thêm tài khoản vào Test users nếu ứng dụng đang ở chế độ testing.
Restart BE sau khi sửa cấu hình. Với Docker, chạy lại
`docker compose up -d backend` để áp dụng environment mới.

Luồng đăng nhập:

1. FE mở `/oauth2/authorization/google`, Vite chuyển tiếp tới BE.
2. Google gọi `/login/oauth2/code/google` qua cổng FE; Vite proxy callback tới BE.
3. BE xác thực Google, tạo/tìm user rồi redirect về
   `${FRONTEND_URL}/auth/callback#access_token=<application-jwt>`.
4. FE nhận JWT; refresh token nằm trong cookie HttpOnly, không nằm trong URL.

Không nhầm callback BE `/login/oauth2/code/google` với route FE `/auth/callback`.
Nếu Google trùng email với user local chưa liên kết, backend từ chối tự gộp tài
khoản. Google client secret chỉ đặt ở BE.

## 6. Build và test

```bash
./mvnw clean verify
java -jar target/pdf-backend.jar
```

Lệnh `verify` build và chạy test. Test tích hợp dùng Testcontainers MySQL 8.4;
nhóm này tự skip nếu không có Docker, nên cần Docker để kiểm tra đầy đủ.
Chạy JAR từ `pdf_tools/` để profile local đọc đúng `.env`; vẫn cần MySQL.

Chỉ đóng gói, bỏ qua test:

```bash
./mvnw package -DskipTests
```

## 7. API và giới hạn hiện tại

| Method | Endpoint | Mục đích |
| --- | --- | --- |
| GET | `/api/v1/auth/csrf` | Lấy CSRF token và cookie `XSRF-TOKEN` |
| POST | `/api/v1/auth/register` | Đăng ký: JSON `username`, `email`, `password` |
| POST | `/api/v1/auth/login` | Đăng nhập: JSON `username` (hoặc email), `password` |
| GET | `/api/v1/auth/me` | Lấy user bằng Bearer JWT |
| POST | `/api/v1/auth/refresh` | Xoay refresh token bằng cookie |
| POST | `/api/v1/auth/logout` | Thu hồi phiên và xóa refresh cookie |
| GET | `/api/v1/config/app-config` | Cấu hình ứng dụng cho FE |
| GET | `/api/v1/proprietary/ui-data/login` | Metadata đăng nhập và provider Google |

Login/register/refresh/logout cần cookie `XSRF-TOKEN` và header `X-XSRF-TOKEN`
cùng giá trị. FE đã có xử lý này. Nếu tự gọi API, lấy cookie từ endpoint CSRF
trước. Login/register/refresh trả `user` và `session: {access_token, expires_in}`;
API nghiệp vụ dùng `Authorization: Bearer <access_token>`. Refresh cookie tên
`pdf_refresh`. Logout và đổi mật khẩu thu hồi phiên phía backend.

Đã có API xử lý trang PDF, bảo mật, nội dung, attachment, chuyển đổi và font.
Xem controller hoặc Swagger local để lấy contract chi tiết. Giới hạn:

- Mỗi file và tổng multipart request tối đa 100 MB, có tính overhead của form.
- Chuyển đổi Office cần LibreOffice; linearize PDF cần qpdf.
- Không hỗ trợ chuyển đổi HTML/HTM, PDF/A, auto split bằng tờ phân cách QR hoặc
  dịch vụ chuyển đổi Office cloud bên ngoài.
- Crop với `removeDataOutsideCrop=true` dựng lại trang được chọn từ ảnh; text
  trên trang đó không còn chọn được. AcroForm được flatten; XFA bị từ chối.
- MFA, quản trị user và reset password qua email chưa thuộc phần auth hiện tại.
- Không có API `enableLogin` hay danh sách feature toggles kiểu backend upstream.

## 8. Dừng, khởi động lại và xử lý lỗi

```bash
docker compose logs --tail=100 backend
docker compose logs --tail=100 mysql
docker compose down
docker compose up -d --wait
```

`docker compose down` giữ volume `mysql_data`. Không dùng `down -v` nếu cần giữ
user và dữ liệu. Mật khẩu khởi tạo MySQL chỉ áp dụng khi volume trống; đổi
`MYSQL_PASSWORD` trong `.env` không tự đổi mật khẩu trong database đã tồn tại.

| Lỗi | Cách kiểm tra |
| --- | --- |
| `Unsupported class file` hoặc Java sai phiên bản | Kiểm tra `java -version`, `./mvnw -version`, `JAVA_HOME` và JDK trong IDE |
| Port 3306/8080 đã được dùng | Dừng service trùng hoặc đổi cổng theo mục cấu hình |
| Không kết nối MySQL | Kiểm tra container healthy, datasource URL và mật khẩu user trong DB |
| Thiếu JWT secret/datasource password | Chạy init script nếu chưa có `.env`; kiểm tra working directory là `pdf_tools/` |
| Office conversion không chạy | Kiểm tra `soffice --version`, `LIBREOFFICE_EXECUTABLE`, log backend và quyền ghi thư mục tạm |
| Linearize PDF thất bại do thiếu công cụ | Cài qpdf trên host, hoặc dùng image Docker đã có sẵn |
| FE báo proxy `ECONNREFUSED` | Kiểm tra BE chạy, cổng publish và `BACKEND_URL` của FE |
| Login/refresh lỗi CSRF hoặc cookie | Dùng cùng hostname `localhost`, kiểm tra cookie/header CSRF và `AUTH_COOKIE_SECURE=false` khi chạy HTTP local |
| Google báo redirect URI không hợp lệ | So khớp nguyên URL trong `.env` với Google Cloud, kể cả cổng và path |

## 9. Triển khai sau reverse proxy

Build FE bằng `npm run build` trong `frontend/`, phục vụ `frontend/dist/` và
proxy API/OAuth/font tới BE. Mẫu [Nginx](deploy/nginx/default.conf) dùng upstream
`backend:8080`; Nginx phải cùng Docker network với backend, hoặc đổi upstream
phù hợp môi trường. Compose hiện chưa đóng gói service frontend.

Với HTTPS, cấu hình public origin thực tế:

```dotenv
FRONTEND_URL=https://pdf.example.com
CORS_ALLOWED_ORIGINS=https://pdf.example.com
GOOGLE_REDIRECT_URI=https://pdf.example.com/login/oauth2/code/google
AUTH_COOKIE_SECURE=true
```

Thay domain mẫu bằng domain của bạn và đăng ký lại Google redirect URI tương
ứng. Route `/auth/callback` phải fallback về SPA; `/oauth2/` và `/login/oauth2/`
phải tới BE. Profile `prod` nhận cấu hình qua environment, không tự import file
`.env` như profile local; Compose đã truyền các biến cần thiết.
