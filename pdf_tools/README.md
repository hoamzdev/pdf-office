# PDF Tools Backend

Backend theo `DINH_HUONG_KIEN_TRUC_PROJECT.pdf`, dùng package hiện tại
`com.hoamzdev.pdf_tools`. Repository này là backend nên không tạo thêm thư mục
`backend-java/` bao ngoài.

Java 21, Spring Boot 3.5.16, MySQL 8.4, PDFBox 3.0.8, BouncyCastle 1.87,
JJWT 0.13.0 và Springdoc OpenAPI 2.10.1. Spring Boot quản lý phiên bản các
starter, MySQL driver, Flyway và Testcontainers qua dependency management.
LibreOffice là chương trình hệ điều hành, không phải dependency Maven.

## Phạm vi hiện tại

- Đã cấu hình dependencies, profiles, datasource, Flyway, JWT properties,
  Security stateless, BCrypt, CORS, Actuator, Swagger và thư mục tạm.
- Đã viết auth local/Google OAuth redirect, JWT filter, refresh cookie, CSRF,
  refresh rotation, thu hồi phiên, đổi mật khẩu và username theo contract FE.
- Migration tạo `users`, `refresh_tokens`, `oauth_identities`, `auth_sessions`;
  refresh token chỉ lưu hash. Logout và đổi mật khẩu thu hồi phiên phía server.
- Có status, app-config, login UI metadata, footer và proxy OAuth trong mẫu Nginx.
- Đã có các service xử lý PDF, chuyển đổi Office qua LibreOffice và phục vụ font.
- Không hỗ trợ chuyển đổi HTML ở cả hai chiều; không nhận HTML/HTM qua endpoint
  chuyển đổi Office. Frontend cần ẩn các lựa chọn HTML tương ứng.
- Crop với `removeDataOutsideCrop=true` dựng lại trang được chọn từ ảnh, tối đa
  200 DPI/24 MP mỗi trang, nên text trên trang đó không còn chọn được. AcroForm
  được flatten trước thao tác; tài liệu XFA trả 422.
- Đã loại bỏ auto split bằng QR (`/api/v1/misc/auto-split-pdf`); frontend cần
  ẩn chế độ chia theo tờ phân cách QR. Các chế độ tách PDF khác vẫn giữ.
- Đã loại bỏ PDF/A và tùy chọn chuyển attachment sang PDF/A-3b. Attachment
  chỉ xuất PDF thông thường; frontend cần bỏ tùy chọn PDF/A tương ứng.
- Không triển khai `enableLogin` hoặc API danh sách tính năng bật/tắt theo quyết
  định của project. Frontend dùng các API này cần được điều chỉnh khi tích hợp.
- `job_audit_logs` là tùy chọn trong PDF nên chưa tạo migration.

## Cây thư mục

```text
.
├── pom.xml
├── mvnw / mvnw.cmd
├── Dockerfile
├── compose.yml
├── .dockerignore
├── .env.example
├── scripts/init-env.sh
├── deploy/nginx/default.conf
└── src/
    ├── main/
    │   ├── java/com/hoamzdev/pdf_tools/
    │   │   ├── PdfToolsApplication.java
    │   │   ├── config/
    │   │   │   ├── SecurityConfig.java
    │   │   │   ├── CorsConfig.java
    │   │   │   ├── OpenApiConfig.java
    │   │   │   ├── PdfProcessingConfig.java
    │   │   │   └── properties/
    │   │   │       ├── JwtProperties.java
    │   │   │       ├── GoogleAuthProperties.java
    │   │   │       ├── CorsProperties.java
    │   │   │       ├── PdfProperties.java
    │   │   │       └── LibreOfficeProperties.java
    │   │   ├── auth/
    │   │   │   ├── controller/
    │   │   │   ├── dto/
    │   │   │   ├── entity/
    │   │   │   ├── google/
    │   │   │   ├── repository/
    │   │   │   ├── security/
    │   │   │   └── service/
    │   │   ├── system/
    │   │   │   ├── controller/
    │   │   │   └── dto/
    │   │   ├── pdf/
    │   │   │   ├── controller/
    │   │   │   ├── dto/
    │   │   │   ├── service/
    │   │   │   └── support/
    │   │   └── common/exception/
    │   └── resources/
    │       ├── application.yml
    │       ├── application-local.yml
    │       ├── application-prod.yml
    │       └── db/migration/
    │           ├── V1__init_auth.sql
    │           ├── V2__prepare_google_auth.sql
    │           └── V3__auth_sessions.sql
    └── test/
        ├── java/com/hoamzdev/pdf_tools/
        │   ├── PdfToolsApplicationTests.java
        │   └── config/ConfigurationPropertiesTests.java
        └── resources/application-test.yml
```

## Khởi tạo môi trường

Chạy tại thư mục gốc project, cần Bash và OpenSSL:

```bash
bash scripts/init-env.sh
```

Script sinh `.env` với quyền `600`, mật khẩu MySQL ngẫu nhiên và JWT secret
256 bit biểu diễn bằng hex. Không ghi đè nếu `.env` đã tồn tại. `.env` được bỏ
qua bởi Git và Docker build context; không in nội dung file ra log.

Nếu tự copy `.env.example`, cần điền `MYSQL_PASSWORD`, `MYSQL_ROOT_PASSWORD`,
`SPRING_DATASOURCE_PASSWORD` và `JWT_SECRET`. Hai mật khẩu cho user `pdfuser`
phải giống nhau. JWT secret tối thiểu 32 ký tự và phải được sinh ngẫu nhiên.
Thay đổi `MYSQL_PORT` thì sửa cả cổng trong URL datasource cho local.
Thông tin khởi tạo MySQL chỉ áp dụng khi volume còn trống.

## Chạy local

Cần JDK 21, Docker Compose và LibreOffice (`soffice` trong PATH). Maven Wrapper
đã có sẵn; lần đầu cần mạng để tải Maven và dependencies.

```bash
docker compose up -d --wait mysql
./mvnw spring-boot:run
```

Profile mặc định là `local`, tự đọc `.env` ở thư mục đang chạy project.
Trong IDE đặt JDK 21, working directory là thư mục gốc project.
Nếu dùng MySQL cài trực tiếp, tạo database `pdfapp` dùng `utf8mb4_unicode_ci`,
cấp quyền cho user và chỉnh datasource trong `.env`; bỏ bước chạy container MySQL.

- Backend: `http://localhost:8080`.
- Health: `http://localhost:8080/actuator/health`.
- Swagger local: `http://localhost:8080/swagger-ui.html`.
- API auth và account đã có code; các API xử lý PDF chưa triển khai.
- Không có tài khoản mặc định hoặc HTTP Basic. Đăng ký tạo user vai trò USER;
  đăng nhập Google lần đầu cũng tạo USER, không tự cấp ADMIN cho người đầu tiên.
- FE cần chạy mode proprietary/Spring auth. Adapter `enableLogin` ở FE vẫn là
  hạng mục tích hợp trong roadmap, chưa chỉnh source FE ở repository bên cạnh.

Flyway chạy migration khi khởi động. Hibernate dùng `ddl-auto: validate`, không
tự sửa schema. Không lưu file PDF vào MySQL.

## API auth đã viết

| Method | URL | Dữ liệu chính |
|---|---|---|
| GET | `/api/v1/auth/csrf` | Trả token và set cookie `XSRF-TOKEN` |
| POST | `/api/v1/auth/register` | JSON `username`, `email`, `password`; luôn tạo USER |
| POST | `/api/v1/auth/login` | JSON `username` (username hoặc email), `password` |
| GET | `/api/v1/auth/me` | Bearer JWT; trả `{user: ...}` |
| POST | `/api/v1/auth/refresh` | Đọc refresh cookie, nhận body rỗng/null hoặc `{}` |
| POST | `/api/v1/auth/logout` | Thu hồi phiên hiện tại và xóa refresh cookie |
| GET | `/api/v1/proprietary/ui-data/account` | Thông tin account theo DTO FE |
| POST | `/api/v1/user/change-password` | Multipart `currentPassword`, `newPassword` |
| POST | `/api/v1/user/change-password-on-login` | Thêm `confirmPassword` |
| POST | `/api/v1/user/change-username` | Multipart `currentPasswordChangeUsername`, `newUsername` |

Login/register/refresh/logout cần cookie `XSRF-TOKEN` và header `X-XSRF-TOKEN`
cùng giá trị. Có thể lấy cookie bằng GET `/api/v1/auth/csrf` hoặc GET login UI
metadata; interceptor proprietary của FE đã gửi header này. API chỉ dùng Bearer
không xác thực bằng cookie OAuth và không yêu cầu CSRF token cho PDF upload.

Login/register/refresh trả `user` và `session: {access_token, expires_in}`;
refresh token được gửi riêng trong cookie HttpOnly `pdf_refresh`, không trả
trong JSON. JWT chứa ID phiên; server kiểm tra user/phiên trên mỗi request để
logout hoặc khóa user có hiệu lực với access token đang còn hạn.

Refresh token xoay vòng trong cùng phiên có hạn tuyệt đối theo
`JWT_REFRESH_TOKEN_TTL`. Dùng lại token đã xoay sẽ thu hồi cả phiên. Đổi mật
khẩu thu hồi mọi phiên và yêu cầu đăng nhập lại; đổi username giữ phiên hiện tại.
Password tối thiểu 8 ký tự và tối đa 72 UTF-8 bytes theo giới hạn BCrypt.
Google trùng email với tài khoản chưa liên kết sẽ bị từ chối, không tự gộp user.

FE hiện chưa nối self-registration local; `/register` là API sẵn để tích hợp.
MFA, admin management và reset password qua email chưa thuộc phần auth này.
Source main đã compile với target Java 21. Chưa chạy test theo yêu cầu hiện tại.

## Chuẩn bị đăng nhập Google

Giữ cả đăng nhập tài khoản/mật khẩu và Google. Sau khi đọc FE thực tế,
luồng được chọn là OAuth2 authorization code/OIDC phía backend:

1. FE điều hướng đến `/oauth2/authorization/google`.
2. Google trả authorization code về `/login/oauth2/code/google`.
3. BE đổi code, kiểm tra state/nonce và Google identity, tìm hoặc tạo user đúng
   chính sách liên kết, rồi cấp JWT của ứng dụng và refresh cookie.
4. BE redirect về `${FRONTEND_URL}/auth/callback#access_token=<application-jwt>`
   theo contract FE hiện tại. Refresh token không đưa vào URL.

Đã viết registration, security chain, handlers, JWT và refresh cookie. Handshake
OAuth dùng session tạm 5 phút cho state/nonce; session này bị hủy sau callback.
Các API chỉ nhận JWT ứng dụng và không dùng session OAuth để xác thực.
Hướng Google ID-token POST trước đó đã được thay bằng luồng redirect này.

Điền thông tin OAuth client loại **Web application** vào `.env`:

```dotenv
GOOGLE_CLIENT_ID=your-web-client-id.apps.googleusercontent.com
GOOGLE_CLIENT_SECRET=<client-secret>
GOOGLE_REDIRECT_URI=http://localhost:5173/login/oauth2/code/google
FRONTEND_URL=http://localhost:5173
AUTH_COOKIE_SECURE=false
```

Đăng ký nguyên giá trị `GOOGLE_REDIRECT_URI` trong **Authorized redirect URIs**
của Google Cloud. Với local, FE cổng 5173 dùng proxy Vite để chuyển callback BE.
`/auth/callback` là route FE, khác callback BE `/login/oauth2/code/google`.
Authorized JavaScript origins có thể giữ `http://localhost` và
`http://localhost:5173`. Cấu hình branding/consent và Test users khi cần.

Khi deploy, đổi biến môi trường, không sửa code Java:

```dotenv
GOOGLE_REDIRECT_URI=https://pdf.example.com/login/oauth2/code/google
FRONTEND_URL=https://pdf.example.com
AUTH_COOKIE_SECURE=true
```

Thay `pdf.example.com` bằng domain thật, đăng ký URI tương ứng trong Google
Cloud, cấu hình CORS và reverse proxy theo public origin. Profile prod yêu cầu
URL được cung cấp qua môi trường. Mẫu Nginx proxy `/api/`, `/oauth2/` và
`/login/oauth2/`, còn `/auth/callback` về SPA. Khi deploy HTTPS phải dùng
`AUTH_COOKIE_SECURE=true`; `.env` local hiện dùng false để cookie hoạt động qua HTTP.
Không lưu client secret trong source hoặc gửi cho FE.

Migration V2 giữ nguyên V1 và thêm:

- `users.password_hash` nullable cho tài khoản chỉ dùng Google; đăng nhập mật khẩu
  phải từ chối user chưa có hash. `username` vẫn bắt buộc và cần được backend sinh
  duy nhất cho user Google mới.
- `oauth_identities` lưu `provider`, `provider_subject` (Google `sub`) và `user_id`;
  ràng buộc unique chống gán cùng identity cho hai user. Một user có thể có cả
  mật khẩu local và một Google identity.
- Không tự liên kết vào user local chỉ vì trùng email. Nếu email đã tồn tại mà
  chưa có identity, yêu cầu đăng nhập tài khoản hiện có rồi thực hiện bước liên
  kết riêng có xác thực. Cập nhật user và identity trong cùng transaction.

Hướng dẫn Google: [OpenID Connect và authorization code flow](https://developers.google.com/identity/openid-connect/openid-connect).

## Build và kiểm tra

```bash
./mvnw clean verify
java -jar target/pdf-backend.jar
```

Test validation properties không cần DB. `PdfToolsApplicationTests` dùng
Testcontainers MySQL 8.4 để kiểm tra migration, user Google không mật khẩu,
liên kết identity/xóa theo user, khởi tạo Spring, health, Security
và CORS; nhóm này tự skip nếu Docker không khả dụng. Cần Docker để xác minh đủ
phần tích hợp. Chạy JAR local vẫn cần MySQL và `.env` như ở trên.

## Chạy backend và MySQL bằng Docker

```bash
docker compose up -d --build --wait
docker compose logs -f backend
```

Compose hiện có hai service `mysql` và `backend` vì repository chưa có frontend.
Backend dùng profile `prod`, nhận biến môi trường từ Compose, tắt Swagger,
chạy user thường và có LibreOffice Writer/Calc/Impress cùng font tiếng Việt.
MySQL có volume `mysql_data`; cả hai cổng chỉ bind vào localhost.

Mẫu `deploy/nginx/default.conf` dành cho container frontend khi ghép FE sau này:
phục vụ `dist`, fallback SPA, proxy `/api/` sang `backend:8080`, giới hạn request
100 MB và timeout proxy 180 giây. Container FE cần chung network với backend.
Chỉnh `CORS_ALLOWED_ORIGINS` theo địa chỉ FE thực tế; cấu hình HTTPS tại reverse
proxy khi triển khai. Chưa tạo một service frontend trỏ tới source không tồn tại.

## Quy ước cho bước viết nghiệp vụ

- Giữ URL `/api/v1/...` theo hợp đồng FE; không đặt context path toàn ứng dụng
  thành `/api/v1` để tránh lặp prefix ở controller.
- API dùng `Authorization: Bearer <token>` qua JWT filter, kiểm tra user còn
  enabled và session chưa thu hồi. Refresh dùng cookie với CSRF; session OAuth
  chỉ tồn tại trong handshake và không xác thực được các API nghiệp vụ.
- `JwtProperties` kiểm tra secret và thời hạn token khi khởi động. DB chỉ giữ
  SHA-256 hash của refresh token, không lưu token thô.
- CORS mặc định cho `http://localhost:5173`, hỗ trợ header `Authorization` và
  expose `Content-Disposition` để FE lấy tên file tải xuống.
- Giới hạn 100 MB cho mỗi file và toàn bộ multipart request; nhiều file cộng
  lại phải nằm trong giới hạn này, có tính cả phần form và multipart overhead.
- `app.pdf.temp-directory` được tạo và kiểm tra quyền ghi khi khởi động. Mỗi job
  cần workspace riêng; xóa file, output và profile LibreOffice trong `finally`.
- Dùng bean `libreOfficeSemaphore`, mặc định 2 permit, tối đa cấu hình 4; chờ
  permit tối đa 30 giây, trả permit trong `finally` khi đã acquire thành công.
- Bộ chạy LibreOffice phải dùng `ProcessBuilder` với từng argument riêng,
  profile `-env:UserInstallation=<URI workspace lo-UUID>`, timeout mặc định 90
  giây, xử lý stdout/stderr để tránh đầy pipe, kiểm tra exit code và output,
  hủy tiến trình con khi timeout. Những hành vi này chưa được triển khai.
- PDFBox xử lý trang, bảo mật, ảnh, text và nén cơ bản. LibreOffice dùng cho
  chuyển đổi Office; khả năng xuất PDF sang Word/PowerPoint cần thử nghiệm bằng
  file mẫu trước khi cam kết API. Ghostscript chỉ thêm khi cần nén sâu.

## Nguồn đối chiếu phiên bản

- [Spring Boot 3.5: Java và Maven](https://docs.spring.io/spring-boot/3.5/system-requirements.html)
- [PDFBox và JBIG2 ImageIO](https://pdfbox.apache.org/download)
- [Bouncy Castle Java](https://www.bouncycastle.org/download/bouncy-castle-java/)
- [JJWT releases](https://github.com/jwtk/jjwt/releases)
- [Springdoc v2 và tương thích Spring Boot 3](https://springdoc.org/v2/)
