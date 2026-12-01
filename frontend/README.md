# HVH PDF Frontend

Frontend React/TypeScript dùng Vite, kết nối backend Spring Boot ở
[`../pdf_tools`](../pdf_tools/README.md). Hướng dẫn chạy cả hệ thống nằm ở
[README gốc](../README.md).

## Setup và chạy web

Cần Node.js 22.12 trở lên và npm. Chạy các lệnh trong thư mục `frontend/`:

```bash
node --version
npm --version
npm ci
npm run dev
```

Mở **http://localhost:5173**. Backend cần chạy ở **http://localhost:8080**.
Script `dev` dùng `vite --mode proprietary --port 5173`, bật Spring auth cho
đăng ký, đăng nhập tài khoản/mật khẩu và Google nếu BE đã cấu hình.

Không cần tạo `.env.local` nếu dùng các cổng mặc định. `npm ci` cài dependency
theo `package-lock.json`; sau khi chủ động cập nhật dependency bằng `npm install`,
commit cả `package.json` và lockfile.

## Biến môi trường

| File | Mục đích |
| --- | --- |
| `.env` | Cấu hình chung đã có trong repo |
| `.env.proprietary` | Cấu hình bổ sung cho mode web mặc định |
| `.env.local` | Ghi đè riêng trên máy, không commit |
| `.env.proprietary.local` | Ghi đè riêng cho mode proprietary, không commit |
| `.env.desktop` / `.env.desktop.local` | Cấu hình desktop Tauri |

Vite nạp file theo mode; file theo mode ưu tiên hơn file chung. Biến môi trường
đã truyền từ shell có ưu tiên cao nhất. Restart Vite sau khi sửa `.env`.

Cấu hình web mặc định trong `.env`:

```dotenv
VITE_API_BASE_URL=/
BACKEND_URL=http://localhost:8080
VITE_INCLUDE_PORTAL=false
```

- `VITE_API_BASE_URL=/`: browser gọi API cùng origin với FE.
- `BACKEND_URL`: đích proxy phía Vite, dùng cho cả `dev` và `preview`.
- `VITE_EDITOR_URL=/` trong `.env.proprietary`: editor chạy ở đường dẫn gốc.
- Các tích hợp feedback, analytics và Google Drive để trống khi chưa dùng.
  Google Drive credentials khác với cấu hình đăng nhập Google ở backend.

Ví dụ BE chạy ở cổng 8081: thêm hoặc sửa dòng sau trong `.env.local`:

```dotenv
BACKEND_URL=http://localhost:8081
```

Giữ `VITE_API_BASE_URL=/` khi dùng proxy. Không đặt thành `/api/v1`, vì request
trong source đã có prefix này. Không đưa mật khẩu MySQL, JWT secret hoặc Google
client secret vào FE; biến `VITE_*` được đưa vào mã browser khi build.

## Proxy tới backend

Vite chuyển tiếp các đường dẫn sau tới `BACKEND_URL`:

```text
/api
/oauth2
/login/oauth2
/swagger-ui
/v3/api-docs
/actuator
```

Các route giao diện như `/login`, `/signup` và `/auth/callback` do FE xử lý.
Google redirect URI local là `http://localhost:5173/login/oauth2/code/google`;
đường dẫn này đi qua Vite tới BE, rồi BE đưa người dùng về `/auth/callback`.

Kiểm tra khi FE và BE đang chạy:

```bash
curl http://localhost:5173/api/v1/info/status
```

Kết quả có `"status":"UP"`. Nếu báo `ECONNREFUSED` hoặc HTTP 5xx từ proxy,
kiểm tra BE đã chạy và `BACKEND_URL` khớp cổng thực tế.

## Build và kiểm tra

Chạy trong `frontend/`:

```bash
npm run typecheck
npm test
npm run build
npm run preview
```

Build xuất vào `frontend/dist/`. Preview phục vụ bản build ở cổng 5173 và vẫn
proxy tới BE; dừng dev server trước để tránh trùng cổng.

Ví dụ chỉ chạy nhóm test auth:

```bash
npx vitest run --project proprietary src/editor/proprietary/auth/springAuthClient.test.ts src/editor/proprietary/services/apiClientSetup.test.ts src/editor/proprietary/routes/Login.test.tsx
```

## Triển khai bản web

Đưa nội dung `dist/` lên web server. Proxy của Vite chỉ áp dụng khi chạy Vite;
web server triển khai cần cấu hình reverse proxy tới BE và SPA fallback về
`index.html` cho route giao diện.

Có mẫu [Nginx](../pdf_tools/deploy/nginx/default.conf) proxy API, OAuth và font
tới `backend:8080`. Hostname này chỉ dùng được khi Nginx cùng Docker network
với service backend. Đổi upstream nếu chạy Nginx trực tiếp trên máy.
Compose hiện tại chỉ có MySQL và BE, chưa có service đóng gói FE.

## Desktop Tauri

Desktop là cách chạy riêng, không cần để sử dụng bản web. Cần Rust/Cargo và
các thư viện hệ điều hành mà Tauri yêu cầu. Sau khi chuẩn bị môi trường Tauri:

```bash
npm run desktop:typecheck
npm run desktop:dev
```

Build desktop bằng `npm run desktop:build`. Bản desktop hiện kết nối backend
ngoài; vẫn cần khởi động BE. URL mặc định trong `.env.desktop` là:

```dotenv
VITE_DESKTOP_BACKEND_URL=http://localhost:8080
```

Đổi riêng trên máy bằng `.env.desktop.local`, hoặc chọn server trong giao diện
desktop. Repo hiện dùng các script npm trong `package.json`, không có các lệnh
`task frontend:*` hoặc `task desktop:*` được nhắc trong hướng dẫn upstream cũ.

## Lỗi thường gặp

| Hiện tượng | Kiểm tra |
| --- | --- |
| Vite báo Node không hỗ trợ | Dùng Node.js 22.12 trở lên, chạy lại `npm ci` |
| Cổng 5173 bận | Dừng process cũ hoặc chạy `npm run dev -- --strictPort` để xác định lỗi |
| API gọi sai cổng | Kiểm tra `BACKEND_URL` trong shell và các file `.env*`, restart Vite |
| Google quay về sai địa chỉ | Đồng bộ cổng FE với `FRONTEND_URL`, `CORS_ALLOWED_ORIGINS`, `GOOGLE_REDIRECT_URI` ở BE |
| Đổi cấu hình nhưng không thấy hiệu lực | Restart dev server; với bản build cần build và triển khai lại |
