# HVH PDF

Ứng dụng chỉnh sửa và xử lý PDF gồm frontend React/Vite và backend Spring Boot.

```text
.
├── frontend/     # Giao diện web và mã nguồn desktop Tauri
├── pdf_tools/    # Backend Java, MySQL, xử lý PDF và chuyển đổi Office
└── README.md     # Setup và chạy cả hệ thống
```

## Yêu cầu

- Node.js 22.12 trở lên và npm.
- Docker Engine hoặc Docker Desktop, kèm Docker Compose v2 (`docker compose`).
- Bash và OpenSSL để tạo cấu hình backend.
- Nếu chạy backend trực tiếp trên máy: JDK 21, LibreOffice và qpdf.
  Maven Wrapper đã có trong `pdf_tools/`, không cần cài Maven riêng.
- Lần setup đầu cần mạng để tải npm packages, Maven dependencies và Docker images.

## Chạy nhanh: backend Docker + frontend local

Các lệnh dưới đây bắt đầu từ thư mục chứa file README này. Với đường dẫn có
khoảng trắng, dùng dấu nháy khi `cd`, ví dụ `cd "/duong/dan/pdf office"`.

### 1. Khởi tạo và chạy backend

Mở terminal thứ nhất:

```bash
cd pdf_tools
bash scripts/init-env.sh
docker compose up -d --build --wait
docker compose logs -f backend
```

Script tạo `pdf_tools/.env` với mật khẩu MySQL và JWT secret ngẫu nhiên.
Nếu `.env` đã tồn tại, script giữ nguyên cấu hình. Không cần Google credentials
để đăng ký và đăng nhập bằng tài khoản/mật khẩu.

Compose chạy cả MySQL và backend, đồng thời cài sẵn LibreOffice, qpdf và font
trong image backend. Cách này không yêu cầu cài Java/LibreOffice trên máy host.

### 2. Chạy frontend

Mở terminal thứ hai, từ thư mục gốc:

```bash
cd frontend
npm ci
npm run dev
```

Truy cập **http://localhost:5173**. Tạo tài khoản ở trang đăng ký rồi đăng nhập.
Không có tài khoản admin mặc định; tài khoản đăng ký mới có vai trò USER.
`npm run dev` đã dùng mode `proprietary` để bật Spring auth.

### 3. Kiểm tra kết nối

```bash
curl http://localhost:8080/actuator/health
curl http://localhost:5173/api/v1/info/status
```

Kết quả tương ứng có `"status":"UP"`. Lệnh thứ hai kiểm tra đường đi từ Vite
qua proxy tới backend; cần cả FE và BE đang chạy.

| Thành phần | Địa chỉ mặc định |
| --- | --- |
| Frontend | http://localhost:5173 |
| Backend | http://localhost:8080 |
| MySQL trên máy host | localhost:3306, database `pdfapp`, user `pdfuser` |
| Swagger | http://localhost:8080/swagger-ui.html, chỉ bật khi BE chạy profile `local` |

## Chạy backend trực tiếp để phát triển

Cài JDK 21, LibreOffice, qpdf và font. Ví dụ trên Ubuntu/Debian:

```bash
sudo apt-get update
sudo apt-get install -y openjdk-21-jdk libreoffice-writer libreoffice-calc libreoffice-impress qpdf fonts-noto-core fonts-noto-cjk fonts-liberation fonts-dejavu-core
```

Từ thư mục gốc, chạy:

```bash
cd pdf_tools
bash scripts/init-env.sh
docker compose up -d --wait mysql
./mvnw spring-boot:run
```

Nếu đã chạy backend bằng Docker, dừng service đó trước bằng
`docker compose stop backend` để giải phóng cổng 8080. Frontend vẫn chạy như trên.
Chi tiết: [Backend README](pdf_tools/README.md).

## Cấu hình URL và cổng

FE gọi API bằng đường dẫn tương đối (`VITE_API_BASE_URL=/`). Vite proxy các
đường dẫn `/api`, `/oauth2`, `/login/oauth2`, `/swagger-ui`, `/v3/api-docs` và
`/actuator` tới `BACKEND_URL`, mặc định `http://localhost:8080`.
Không thêm `/api/v1` vào base URL vì các request đã chứa prefix này.

Ví dụ đổi backend sang cổng **8081**:

1. Nếu chạy Docker, sửa `BACKEND_PORT=8081` trong `pdf_tools/.env`, rồi chạy lại
   `docker compose up -d backend` từ `pdf_tools/`.
2. Nếu chạy Java trực tiếp, thêm `SERVER_PORT=8081` vào `pdf_tools/.env`, rồi
   khởi động lại Java. `BACKEND_PORT` chỉ đổi cổng publish của Docker.
3. Thêm hoặc sửa dòng này trong `frontend/.env.local`, rồi restart Vite:

   ```dotenv
   BACKEND_URL=http://localhost:8081
   ```

Nếu đổi cổng FE, cập nhật `FRONTEND_URL`, `CORS_ALLOWED_ORIGINS` và
`GOOGLE_REDIRECT_URI` trong cấu hình BE theo origin mới, rồi restart BE.
Vite có thể tự chọn cổng khác nếu 5173 bận; có thể dùng
`npm run dev -- --strictPort` để báo lỗi thay vì đổi cổng.

## Dừng và chạy lại

- FE hoặc BE chạy trực tiếp: `Ctrl+C` trong terminal tương ứng.
- Docker: chạy `docker compose down` trong `pdf_tools/`. Volume MySQL được giữ lại.
- Chạy lại Docker: `docker compose up -d --wait`.
- Sau khi sửa mã backend Docker: `docker compose up -d --build --wait backend`.

## Hướng dẫn chi tiết

- [Frontend: môi trường, build, test và proxy](frontend/README.md)
- [Backend: MySQL, Java, Docker, Google OAuth và xử lý lỗi](pdf_tools/README.md)
