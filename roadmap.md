# Roadmap backend tương thích frontend hiện tại

Ngày đối chiếu: 2026-11-29.

Frontend đã đọc: `/home/hoadv/work_myself/pdf/Stirling-PDF/local-projects/frontend`.
Đường dẫn `/work_myself/...` trong yêu cầu được hiểu là thư mục này vì đường dẫn
đó không tồn tại trên máy. Backend: `/home/hoadv/work_myself/pdf_tools`.

Mục tiêu: thay backend Stirling-PDF bằng Java/Spring Boot + PDFBox + LibreOffice,
giữ nguyên phần lớn FE. Tài liệu này là kế hoạch triển khai, chưa phải danh sách
endpoint đã hoạt động. Không chỉnh source FE trong lần khảo sát này.

## 1. Kết luận sau khi đọc source

1. Không thể chỉ khớp URL trong PDF: cần khớp multipart fields, response JSON,
   cookie, mã lỗi, kiểu PDF/ZIP và các endpoint hỗ trợ mà FE thực sự gọi.
2. Có **28 core tool đang hiển thị** sau bộ lọc trong registry, không còn 29 như
   PDF: OCR hiện cũng đã bị ẩn. Cần giữ cách lọc này, không triển khai tất cả
   endpoint chỉ vì chúng xuất hiện trong file type được generate.
3. Convert vẫn chứa **23 URL chuyển đổi khác nhau**, nhiều hơn bộ tính năng
   PDFBox + LibreOffice tối thiểu. Giữ nguyên toàn bộ lựa chọn Convert đồng nghĩa
   phải triển khai và kiểm thử các engine bổ sung; không thể hứa chỉ hai thư viện
   là đáp ứng hết.
4. FE auth hiện tại dùng **JWT access token + refresh cookie**, không gửi refresh
   token trong JSON. Response login/refresh phải chứa `user` và
   `session.access_token`, không phải một object `accessToken` tự thiết kế.
5. Google ở FE hiện tại là **OAuth2 redirect**, không gọi
   `POST /api/v1/auth/google` bằng Google Identity Services. Để giữ FE, backend
   cần luồng `/oauth2/authorization/google` → `/login/oauth2/code/google` →
   `/auth/callback#access_token=...`.
6. `auto-rotate-pdf` trong UI dùng `dryRun=true` và nhận **báo cáo JSON**. FE tự
   áp dụng góc xoay bằng PDFium. Trả PDF ở nhánh này sẽ làm hỏng FE.
7. Split, Remove Blanks và Extract Images có response handler giải ZIP. Đặc biệt
   Remove Blanks không được trả một PDF đơn dù tên tool là xóa trang trắng.
8. PDF có bảo vệ dùng thêm `prepare-pdf-session` và `restore-pdf-protection`.
   Đây là phần PDF không liệt kê nhưng source FE đang gọi.
9. Viewer/Text Editor cần file font tại `/fonts/**`. Cài font cho LibreOffice
   trong Docker chưa đồng nghĩa đã phục vụ được font cho trình duyệt.
10. Sau bước triển khai auth, backend đã có controller, entity/repository,
    JWT/session/refresh/cookie/CSRF và Google OAuth handlers. Các file tạo sẵn
    `package-info.java` trong auth đã xóa. Phần nghiệp vụ PDF chưa triển khai.
    Test auth được để sau theo yêu cầu; chưa đánh dấu nghiệm thu runtime.

Nguồn chính: [S01], [S02], [S03], [S04], [S05], [S06], [S07], [S08].

## 2. Các quyết định cần giữ và cách hạn chế sửa FE

### 2.1. Auth bắt buộc, không làm hệ thống bật/tắt tính năng

Yêu cầu đã chốt: bỏ cấu hình `enableLogin` và API danh sách tính năng bật/tắt
ở backend. Không tự khôi phục chúng chỉ để nói rằng FE không cần sửa.

Tuy nhiên FE vẫn đọc `config.enableLogin`, gọi `endpoints-availability`,
`endpoint-enabled` và có helper `group-enabled`. Một số chỗ dùng `=== true`,
một số dùng `!== false`; chỉ bỏ field khỏi JSON không đủ nhất quán.

Phương án mặc định theo yêu cầu đã chốt: sửa tập trung ở
`src/editor/core/api/config.ts` khi đến bước tích hợp, giữ nguyên các component:

- `fetchAppConfig()`: chuẩn hóa kết quả bằng `enableLogin: true` **tại FE**,
  vì sản phẩm luôn yêu cầu đăng nhập. BE không cần cấu hình bật/tắt login.
- `fetchEndpointsAvailability()`, `fetchEndpointEnabled()`,
  `fetchGroupEnabled()`: bỏ gọi API bật/tắt; đọc catalog khả năng tĩnh của bản
  build, dùng đúng các key mà registry/Convert đang dùng.
- Key của thao tác chạy trong trình duyệt vẫn được đánh dấu có sẵn: `sign`,
  `add-image`, `view-pdf`, `text-editor-pdf`, `remove-annotations`.
- Danh sách định dạng chưa hỗ trợ phải được phản ánh đúng trong catalog;
  nếu yêu cầu giữ mọi lựa chọn thì cần hoàn thành cả các nhánh chuyển đổi tương ứng.

Đây là adapter tương thích của FE, không thêm màn hình quản trị feature flags.
Không dựa vào fallback khi 404 để coi như hoàn tất: hook availability hiện
fallback thành enabled nhưng vẫn tạo request lỗi và không giải quyết đủ các
trường hợp `endpoint-enabled`.

Phương án khác nếu sau này chốt tuyệt đối không sửa FE: backend trả các giá trị
tương thích cố định ở bốn API config trên và `enableLogin: true`. Phương án này
khác quyết định bỏ API trước đó, nên chỉ là lựa chọn được ghi nhận, chưa áp dụng.

### 2.2. Dùng đúng bản FE có auth

- Build/chạy `--mode proprietary` để alias `@editor/*` lấy lớp Spring auth.
- `--mode core` dùng interceptor không gắn JWT và session stub; không phù hợp
  với backend bắt buộc auth dù các PDF tools vẫn dùng chung code.
- Dùng mode Spring/self-hosted; không kéo Supabase/SaaS/desktop/processor vào
  phạm vi backend PDF này. Cần xác nhận cấu hình build thực tế khi tích hợp.

Nguồn: `vite.config.ts`, `tsconfig.proprietary.vite.json`, [S04], [S05].

### 2.3. Sửa lại hướng Google đã chuẩn bị trước khi đọc FE

Khung trước đó chuẩn bị Google ID-token POST và chỉ có `GOOGLE_CLIENT_ID`.
Hướng đó vẫn khả thi nếu sửa UI đăng nhập, nhưng không phải lựa chọn giữ FE.
Roadmap này ưu tiên **OAuth2 authorization code/OIDC phía backend**:

- Thêm `spring-boot-starter-oauth2-client` và cấu hình Google registration.
- Cần `GOOGLE_CLIENT_ID`, `GOOGLE_CLIENT_SECRET`, public base URL và redirect URI.
  Không chép secret vào roadmap hoặc source control.
- Khung đã chuẩn bị các biến `GOOGLE_CLIENT_ID`, `GOOGLE_CLIENT_SECRET`,
  `GOOGLE_REDIRECT_URI`, `FRONTEND_URL` trong `.env`/Compose và properties.
  URL lấy từ môi trường, không cố định trong handler Java. Production phải
  cung cấp URL public thực tế. Registration và handlers đã có code; chưa
  nghiệm thu đăng nhập Google thực tế.
- Nếu dev truy cập FE tại `http://localhost:5173` và dùng proxy Vite hiện có,
  đặt redirect URI rõ ràng là
  `http://localhost:5173/login/oauth2/code/google` và đăng ký đúng URI này trong
  Google Cloud. Production dùng origin HTTPS thực tế với cùng callback path.
- `/auth/callback` là route FE, **khác** `/login/oauth2/code/google` là callback BE.
- Hướng dẫn trước đó để trống Authorized redirect URIs chỉ áp dụng cho callback
  JavaScript/ID-token; cần thay đổi khi chọn luồng giữ FE này.
- Success handler cấp JWT của ứng dụng, set refresh cookie rồi redirect về
  `/auth/callback#access_token=<application-jwt>` đúng contract FE.
- Không tự liên kết tài khoản local dựa riêng vào email trùng nhau. Identity
  dùng Google `sub`; yêu cầu xác thực tài khoản cũ trước khi liên kết.

API PDF vẫn stateless. Handshake OAuth có thể dùng session ngắn hạn hoặc
authorization-request cookie có ký để giữ state/nonce; không bỏ state/nonce
chỉ vì mục tiêu stateless. Tách security chain để session OAuth không trở thành
cơ chế xác thực cho các API PDF. Không đưa refresh token vào URL.

Nguồn FE: [S05], [S06]. Nguồn giao thức:
[Google OIDC](https://developers.google.com/identity/openid-connect/openid-connect),
[Spring Security OAuth2 Login](https://docs.spring.io/spring-security/reference/6.5/servlet/oauth2/login/advanced.html).

## 3. Quy ước HTTP bắt buộc

| Thành phần | Contract cần giữ |
|---|---|
| URL | Giữ nguyên prefix `/api/v1/...`; OAuth và `/fonts/**` có path riêng |
| Upload | `multipart/form-data`, field chính `fileInput`; nhiều file là nhiều part cùng tên, không đổi thành `files` |
| Form fields | Primitive được FE serialize thành chuỗi; mảng thành part lặp; object đặc biệt như `clientFileIds` và `opsJson` là JSON string |
| Kết quả thông thường | HTTP 200 + bytes PDF, ZIP, ảnh hoặc tài liệu đích; không bọc file trong JSON/base64 |
| Tên file | `Content-Disposition: attachment; filename="..."` tương thích parser FE; bổ sung `filename*` cho UTF-8 nếu cần nhưng không chỉ có `filename*` |
| MIME | Đúng `application/pdf`, `application/zip`, MIME ảnh/Office/text; Convert dùng header này để tạo File |
| Auth | `Authorization: Bearer <application-jwt>`; không dùng Google token trực tiếp cho PDF API |
| Refresh/logout | Cookie HttpOnly phía server, `withCredentials: true` đã có ở FE |
| Mã lỗi | 400 tham số/PDF password, 401 lỗi auth ứng dụng, 403 thiếu quyền/CSRF, 413 quá dung lượng; lỗi tool không bị giả thành lỗi đăng nhập |
| Error body | JSON có `message`/`error` và Problem Details `type`, `title`, `detail`, `status`, `errorCode` khi phù hợp; FE có parser cả khi axios nhận Blob |
| Thời gian xử lý | FE hiện chờ response trực tiếp; không tự đổi sang HTTP 202 + jobId nếu không sửa FE |
| Giới hạn | Request multipart 100 MB như cấu hình; tổng file và overhead cùng tính vào giới hạn |

Cần sửa `CorsConfig` hiện tại: FE gửi thêm `X-Browser-Id`, `X-XSRF-TOKEN`,
`X-Skip-Auth-Refresh`. Nếu gọi cross-origin, phải allow đúng origin,
`allowCredentials=true` và các header này; expose `Content-Disposition`.
Ưu tiên cùng origin qua Vite/Nginx để cookie và OAuth nhất quán.

Auth đã dùng CSRF cookie/header cho login/register/refresh/logout. Bootstrap
login và `/api/v1/auth/csrf` phát cookie `XSRF-TOKEN`, BE kiểm tra
`X-XSRF-TOKEN`. API nghiệp vụ dùng Bearer và không đọc session OAuth;
handshake OAuth dùng session tạm để Spring kiểm tra state/nonce.

Nguồn: [S02], [S04], [S05], [S09], [S10].

## 4. P0 — API bootstrap và dữ liệu hệ thống

Các tên hàm Java dưới đây là tên đề xuất cho backend mới; URL và field là
những thứ cần giữ theo FE, không phải tên endpoint suy ra từ PDF.

| Method | Endpoint | Hàm cần code | Response/ghi chú |
|---|---|---|---|
| GET | `/api/v1/info/status` | `InfoController.status()` | Public; JSON ít nhất `{"status":"UP"}` khi sẵn sàng. Actuator health riêng chưa thay thế được route này |
| GET | `/api/v1/config/app-config` | `ConfigController.getAppConfig()` | Trả AppConfig mà FE dùng: dependencies ready, locale, giới hạn các phần ngoài phạm vi, dữ liệu user hiện tại nếu có. Không trả secret |
| GET | `/api/v1/ui-data/footer-info` | `UiDataController.getFooterInfo()` | Public; `analyticsEnabled`, legal URLs/content nếu có; tắt analytics khi không dùng |
| GET | `/api/v1/proprietary/ui-data/login` | `LoginUiController.getLoginUiData()` | Public; `loginMethod`, `providerList`, `ssoAutoLogin`, `firstTimeSetup`, `showDefaultCredentials`, `defaultSignIn`, `languages`, `defaultLocale` |
| GET | `/fonts/{filename}` | `FontResourceConfig` hoặc `FontController.getFont()` | Public/cacheable; trả đúng font bytes, không trả trang SPA hay JSON |

Bootstrap AppConfig cần ghi rõ các khả năng của bản backend nhỏ:
`dependenciesReady`, `activeSecurity`, `setupCompleted`, `isNewServer`,
`isNewUser`, `isAdmin`, `honorOwnerPasswords`, `blockSignedPdfEdits`,
`storageEnabled`, `storageSharingEnabled`, `storageShareLinksEnabled`,
`storageShareEmailEnabled`, `storageGroupSigningEnabled`, `accountLinkAvailable`,
`enableOAuth`, `enableSaml`, `stirlingOfficeConversion`, `premiumEnabled`,
`runningProOrHigher`, `runningEE`, `paygEnabled`, các capability AI/mobile/cloud.
Chỉ báo có sẵn với phần đã triển khai. Các cờ này là contract sẵn có của
AppConfig; không xây hệ thống quản trị bật/tắt tool.

Các field setup phải phản ánh cách khởi tạo tài khoản thực tế, không trả
`setupCompleted=true` để che một flow setup chưa có. Nếu dùng đăng ký/tạo admin
riêng của project mới thì chuẩn bị dữ liệu để FE không mở wizard Stirling không
được hỗ trợ.

Với Google và local password cùng hoạt động:

```json
{
  "loginMethod": "all",
  "providerList": {"/oauth2/authorization/google": "Google"},
  "ssoAutoLogin": false,
  "firstTimeSetup": false,
  "showDefaultCredentials": false,
  "defaultSignIn": false
}
```

`useSpringLogin` lấy **keys** của `providerList`; chỉ trả `{"google": ...}` sẽ
khiến FE điều hướng sai URL. Không dùng tài khoản/mật khẩu mặc định từ Stirling.

Font cần chuẩn bị theo [S08]:

- Liberation Sans/Serif/Mono, mỗi family đủ Regular/Bold/Italic/BoldItalic.
- `DejaVuSans.ttf`, `DejaVuSans-Bold.ttf`, `DejaVuSans-Oblique.ttf`,
  `DejaVuSans-BoldOblique.ttf`.
- `NotoSans-Regular.ttf`, `NotoSansArabic-Regular.ttf`,
  `NotoSansHebrew-Regular.ttf`, `NotoSansThai-Regular.ttf`,
  `NotoSansJP-Regular.ttf`, `NotoSansKR-Regular.ttf`,
  `NotoSansSC-Regular.ttf`, `NotoSansTC-Regular.ttf`.

Kiểm tra license và file thật; không đổi tên một font không tương đương chỉ để
route trả 200. FE hiện có proxy OAuth trong Vite nhưng chủ động **không proxy
`/fonts`**. Cần chọn phục vụ font qua Nginx/FE static hoặc thêm proxy `/fonts`
cho dev; chỉ viết controller BE chưa đủ nếu trình duyệt đang gọi cổng FE.

## 5. P1 — Auth, user và OAuth Google

| Method | Endpoint | Hàm cần code | Request/response FE |
|---|---|---|---|
| POST | `/api/v1/auth/login` | `AuthController.login()` → `AuthService.login()` | JSON `{username,password,mfaCode?}`; ô nhập FE mang tên email nhưng gửi key `username`; hỗ trợ username/email theo quy ước sản phẩm |
| GET | `/api/v1/auth/me` | `AuthController.me()` | JSON `{user:{...}}`, không trả raw User ở root |
| POST | `/api/v1/auth/refresh` | `AuthController.refresh()` | FE có cả body `null` và `{}`; đọc refresh từ cookie; trả cùng shape session như login |
| POST | `/api/v1/auth/logout` | `AuthController.logout()` | Body null; thu hồi refresh, xóa cookie, không chờ JSON refreshToken từ FE |
| GET | `/oauth2/authorization/google` | OAuth2 authorization filter | Public redirect sang Google; state/nonce và callback được kiểm soát |
| GET | `/login/oauth2/code/google` | OAuth2 callback + `GoogleOidcUserService`, `GoogleLoginSuccessHandler` | Kiểm tra Google identity, tạo/liên kết user đúng policy, set refresh cookie, redirect về FE callback với application JWT |
| GET | `/api/v1/proprietary/ui-data/account` | `AccountController.getAccount()` | `username`, `role`, `settings` là **JSON string**, `changeCredsFlag`, `oAuth2Login`, `saml2Login`, `mfaEnabled`, `mfaRequired` |
| POST | `/api/v1/user/change-password` | `AccountController.changePassword()` | Multipart `currentPassword`, `newPassword` |
| POST | `/api/v1/user/change-password-on-login` | `AccountController.changePasswordOnLogin()` | Multipart `currentPassword`, `newPassword`, `confirmPassword`; nếu không có first-login flow thì UI không được ép gọi |
| POST | `/api/v1/user/change-username` | `AccountController.changeUsername()` | Multipart `currentPasswordChangeUsername`, `newUsername` |

Login/refresh response mẫu cần giữ (token và user là dữ liệu minh họa):

```json
{
  "user": {
    "id": "123",
    "email": "user@example.com",
    "username": "user",
    "role": "ROLE_USER",
    "enabled": true,
    "isFirstLogin": false,
    "authenticationType": "WEB",
    "portalAccess": false
  },
  "session": {
    "access_token": "<application-jwt>",
    "expires_in": 900
  }
}
```

`expires_in` tính bằng giây. JWT phải có `exp` chuẩn vì FE tự đọc để lên lịch
refresh. Các giá trị enum/role và `authenticationType` phải đối chiếu nơi FE
hiển thị trước khi khóa DTO; mẫu trên không phải yêu cầu giả lập quyền admin.

Các hàm hỗ trợ cần triển khai:

| Lớp | Hàm/trách nhiệm |
|---|---|
| `JwtService` | `issueAccessToken`, `parseAndValidate`, `extractUserId`; kiểm tra issuer, hạn và chữ ký |
| `JwtAuthenticationFilter` | Gắn principal từ JWT; kiểm tra user còn enabled và quyền phía BE |
| `RefreshTokenService` | `create`, `rotate`, `revoke`, `revokeAllForUser`, `purgeExpired`; DB chỉ lưu hash |
| `AuthCookieService` | Ghi/xóa cookie refresh đúng Path, HttpOnly, SameSite, Secure theo môi trường |
| `GoogleOidcUserService` | Xử lý identity `(GOOGLE,sub)`; không tự merge theo email; sinh username duy nhất |
| `GoogleLoginSuccessHandler` | Cấp JWT, refresh cookie, redirect allowlist về FE; không tin redirect cookie tùy ý |
| `GoogleLoginFailureHandler` | Redirect lỗi về login theo format FE có thể hiển thị |
| `UserRepository`, `RefreshTokenRepository`, `OAuthIdentityRepository` | Truy vấn theo ID/username/email/hash/sub và transaction chống race |
| `AccountService` | Đổi thông tin có xác thực lại; thu hồi phiên cần thiết khi đổi mật khẩu/khóa user |

Phần đăng ký cần phân biệt rõ: có thể viết `POST /api/v1/auth/register` theo
yêu cầu project, nhưng Spring auth client đã khảo sát **không có** lời gọi
register/signUp local. Có file presentational `SignupForm`, không đủ để kết
luận FE đã nối API. Nếu muốn người dùng tự đăng ký local, phải nối một adapter
hoặc route nhỏ; không hứa chỉ thêm endpoint là nút đăng ký sẽ hoạt động.

Không triển khai MFA chỉ vì service FE có các URL `/api/v1/auth/mfa/*`; đây là
nhánh ngoài phạm vi PDF. Dữ liệu account phải không quảng bá MFA chưa có, và
các control MFA cần được ẩn/giới hạn lúc tích hợp nếu vẫn hiển thị.

## 6. P2 — Hạ tầng xử lý PDF dùng chung

| Lớp | Hàm cần code | Điều kiện hoàn thành |
|---|---|---|
| `UploadValidator` | `validatePdf`, `validateImage`, `validateOffice`, `validateBatchSize` | Kiểm tra bytes/parse được, file rỗng, dung lượng; không chỉ tin extension/MIME gửi lên |
| `TempWorkspaceService` | `createWorkspace`, `resolveInput`, `resolveOutput`, `cleanup` | Mỗi request có UUID; filename an toàn; dọn trong finally cả khi lỗi |
| `PdfDocumentLoader` | `open`, `openWithPassword`, `checkPermissions` | Phân biệt mật khẩu mở file và mật khẩu owner; đóng tài nguyên đúng vòng đời |
| `PageSelectionParser` | `parseSelection`, `validatePageNumbers`, `resolveRearrangement` | One-based trên wire; giữ thứ tự/lặp trang khi thao tác yêu cầu; không sort/deduplicate bừa |
| `PdfResponseFactory` | `pdf`, `zip`, `binary`, `downloadHeaders` | Đúng bytes/MIME/tên file; không trả 200 với output 0 byte |
| `ZipOutputService` | `zipPdfs`, `zipImages`, `zipAttachments` | Tên entry an toàn, không trùng đè dữ liệu, đóng stream |
| `ApiExceptionHandler` | `handleValidation`, `handlePdfPassword`, `handleConversionFailure`, `handleUploadLimit` | JSON/Problem Details đọc được cả khi FE dùng responseType blob |

Hai endpoint bảo vệ PDF cần có trước khi coi các tool hỗ trợ file mã hóa:

| Method | Endpoint | Hàm | Multipart ngoài `fileInput` | Output |
|---|---|---|---|---|
| POST | `/api/v1/security/prepare-pdf-session` | `PdfSecurityService.prepareSession()` | `password`, `endpoint` | PDF làm việc đã mở theo quyền được phép |
| POST | `/api/v1/security/restore-pdf-protection` | `PdfSecurityService.restoreProtection()` | `sourceFile` là file gốc, `password` | PDF kết quả được khôi phục policy bảo vệ |

Không giả lập restore bằng cách trả output chưa mã hóa. Nếu chưa thể giữ chính
xác bảo vệ thì trả lỗi có nghĩa, không làm mất bảo vệ âm thầm. Kiểm thử riêng
các tổ hợp signed/encrypted/owner password và các giới hạn FE hiện có. [S07]

## 7. P3 — Các endpoint trang và bố cục

Tất cả bảng dưới là POST multipart; trừ merge thì một `fileInput` mỗi request.
Tên `Request` tham khảo type FE, có thể dùng DTO cùng tên ở Java nếu tiện.

| Endpoint | Hàm service cần code | Fields ngoài `fileInput` mà UI gửi | Output |
|---|---|---|---|
| `/api/v1/general/merge-pdfs` | `mergePdfs()` | `fileInput` lặp; `sortType=orderProvided`, `removeCertSign`, `generateToc`, `clientFileIds` JSON array theo đúng thứ tự input | PDF |
| `/api/v1/general/rearrange-pages` | `rearrangePages()` / `extractPages()` | `customMode?`, `pageNumbers?`; Extract Pages dùng **cùng URL**, gửi CSV trang one-based | PDF |
| `/api/v1/general/remove-pages` | `removePages()` | `pageNumbers` | PDF |
| `/api/v1/general/rotate-pdf` | `rotatePages()` | `angle=0/90/180/270`; hook tool thường không gửi lựa chọn trang | PDF |
| `/api/v1/general/crop` | `cropPages()` | `autoCrop`, `pageNumbers`; nhánh thủ công thêm `x`, `y`, `width`, `height` | PDF |
| `/api/v1/general/scale-pages` | `scalePages()` | `scaleFactor`, `pageSize`, `orientation`; CUSTOM thêm `customWidth`, `customHeight`, `customUnit=mm/cm/in` | PDF |
| `/api/v1/general/multi-page-layout` | `createPageLayout()` | `mode`, `pagesPerSheet`, `rows`, `cols`, `orientation`, `arrangement`, `readingDirection`, `innerMargin`, bốn margin, `addBorder`, `borderWidth` | PDF |
| `/api/v1/general/booklet-imposition` | `imposeBooklet()` | `pagesPerSheet`, `addBorder`, `spineLocation`, `addGutter`, `gutterSize`, `doubleSided`, `duplexPass`, `flipOnShortEdge` | PDF |
| `/api/v1/general/pdf-to-single-page` | `combineIntoSinglePage()` | Không có setting scalar | PDF |

Hành vi cần test để không sửa FE:

- Merge giữ đúng thứ tự multipart; không sắp lại theo filename. `generateToc`
  và `removeCertSign` vẫn là tùy chọn của tool Merge dù tool Cert Sign bị ẩn.
- Rearrange hỗ trợ mode trong type `RearrangePagesRequest`, gồm reverse,
  duplex/booklet, odd/even, remove first/last, duplicate và custom.
- Extract Pages chỉ là biến thể rearrange, không tự tạo URL `/extract-pages`
  rồi mong FE gọi vào đó.
- Scale CUSTOM cần đổi đơn vị sang PDF points, giữ bounding box/rotation đúng.
- Margin/coordinate cần đối chiếu preview FE và fixture PDF, không suy ra theo
  tên biến; chụp/so sánh các trang xoay 90/270 độ khi nghiệm thu.

### 7.1. Split là sáu URL, tám cách chọn trên UI

| Endpoint | Hàm service | Fields UI | Output |
|---|---|---|---|
| `/api/v1/general/split-pages` | `splitByPageBoundaries()` | `pageNumbers` | ZIP |
| `/api/v1/general/split-pdf-by-sections` | `splitBySections()` | `horizontalDivisions`, `verticalDivisions`, `merge`, `splitMode`, `pageNumbers` nếu CUSTOM | ZIP theo response handler của FE |
| `/api/v1/general/split-by-size-or-count` | `splitBySizeOrCount()` | `splitType=0` theo size, `1` page count, `2` document count; `splitValue` là string | ZIP |
| `/api/v1/general/split-pdf-by-chapters` | `splitByBookmarks()` | `bookmarkLevel`, `includeMetadata`, `allowDuplicates` | ZIP |
| `/api/v1/misc/auto-split-pdf` | `splitByDividerPages()` | `duplexMode` | ZIP |
| `/api/v1/general/split-for-poster-print` | `splitForPosterPrint()` | `pageSize`, `xFactor`, `yFactor`, `rightToLeft` | ZIP |

`split-pages.pageNumbers` phải theo nghĩa các vị trí tách của tool, không tái
sử dụng ngầm nghĩa lấy một tập trang của `rearrange-pages`. Kiểm chứng bằng
fixture FE và backend Stirling nếu cần. Nhánh divider phải khảo sát/triển khai
nhận diện divider thật, có thể cần thư viện QR/barcode; không đoán bằng trang trắng.

Nguồn: [S11], [S12], các operation hooks và appendix request fields.

## 8. P4 — Nội dung, bảo mật, nén và Auto Rotate

| Endpoint POST | Hàm service | Fields UI/flow | Output |
|---|---|---|---|
| `/api/v1/misc/add-page-numbers` | `addPageNumbers()` | `customMargin`, `position=1..9`, `fontSize`, `fontType=helvetica/courier/times`, `startingNumber`, `pagesToNumber`, `customText`, `zeroPad` | PDF |
| `/api/v1/misc/remove-blanks` | `removeBlankPages()` | `threshold`, `whitePercent`; `includeBlankPages` là setting FE, không gửi BE | **ZIP** chứa các PDF kết quả |
| `/api/v1/misc/extract-images` | `extractImages()` | `format`; chấp nhận `jpg` alias của `jpeg` vì mapper FE gửi nguyên `jpg` | ZIP ảnh |
| `/api/v1/general/remove-image-pdf` | `removeImages()` | Không có setting scalar | PDF |
| `/api/v1/security/add-password` | `addPassword()` / `updateProtection()` | `password`, `ownerPassword`, `keyLength`, các `prevent*`; flow bảo vệ có thêm `sourcePassword`, `preserveExisting` | PDF |
| `/api/v1/security/remove-password` | `removePassword()` | `password`, `ownerPassword?`; flow runtime thêm `sourcePassword`, `retainedOpeningPassword` và type hỗ trợ `removeAll` | PDF |
| `/api/v1/security/add-watermark` | `addWatermark()` | `watermarkType`, `watermarkText` hoặc file `watermarkImage`, `fontSize`, `rotation`, `opacity`, `widthSpacer`, `heightSpacer`, `alphabet`, `customColor`, `convertPDFToImage` | PDF |
| `/api/v1/misc/compress-pdf` | `compressPdf()` | `optimizeLevel=1..9`, `grayscale`, `lineArt`, `linearize`; tùy chọn `expectedOutputSize`, `lineArtThreshold`, `lineArtEdgeLevel` | PDF |
| `/api/v1/misc/auto-rotate-pdf` | `analyzePageOrientation()` | `detectionMode=auto/text/osd`, `confidenceThreshold`, `inferUndetected`, **`dryRun=true`** | **JSON** trong luồng UI hiện tại |

Các chi tiết cần giữ:

- Watermark: FE đã đổi opacity phần trăm thành số `0..1`; BE không chia 100 lần
  nữa. `alphabet` và `customColor` có thể là chuỗi rỗng, cần normalize trước
  validation enum/color.
- Add Password: đủ 8 field `preventAssembly`, `preventExtractContent`,
  `preventExtractForAccessibility`, `preventFillInForm`, `preventModify`,
  `preventModifyAnnotations`, `preventPrinting`, `preventPrintingFaithful`.
- Remove Password phân biệt bỏ mật khẩu mở file, bỏ restriction và giữ opening
  password. Đọc `changePdfSecurity` trong [S07], không gỡ toàn bộ mọi lần.
- Nén: cần xử lý/giải thích rõ target size, line-art và linearize. Không âm
  thầm bỏ qua option mà UI cho chọn. PDFBox cơ bản chưa phải bằng chứng đã làm
  đúng linearization; cần khảo sát thêm engine hoặc hạn chế đúng control FE.
- Khi nén không giảm kích thước, FE tự đếm output bằng hoặc lớn hơn input;
  không giả file rỗng để báo "không giảm".
- Auto Rotate: không dùng `/general/auto-rotate-pdf`. Sau khi nhận report,
  frontend tự sửa `/Rotate` bằng PDFium.

Shape JSON Auto Rotate theo interface thật [S12]:

```json
{
  "pages": [
    {"pageNumber":1,"currentRotation":0,"correction":90,
     "confidence":100,"method":"text","apply":true,"note":null}
  ],
  "totalPages":1,"pagesToRotate":1,"detectedByText":1,"detectedByOsd":0,
  "inferred":0,"undetected":0
}
```

Đây là ví dụ shape, không phải kết quả để hardcode. `method` có thể là
`text`, `osd`, `inferred`, `none`; `confidence` có thể null. Cần đúng góc xoay
hiện tại và góc hiệu chỉnh tương đối, vì FE cộng hai giá trị đó.

Có xung đột phạm vi: PDF yêu cầu bỏ Tesseract, nhưng Auto Rotate vẫn cho chọn
OSD. Mặc định giữ quyết định bỏ Tesseract: làm text direction + inference,
`auto` ghi rõ trang không phân tích được; lựa chọn `osd` cần ẩn/giới hạn trong
settings FE hoặc trả lỗi không hỗ trợ có nghĩa. Nếu muốn giữ đầy đủ OSD cho
PDF scan thì cần chấp nhận engine orientation bổ sung. Không báo đã nhận diện
trang scan khi chỉ đang dùng text extraction.

## 9. P4 — Attachment manager, không chỉ Add Attachments

Tất cả là POST multipart. Ngoài route add trong PDF, UI và viewer gọi thêm:

| Endpoint | Hàm service | Fields ngoài `fileInput` | Output |
|---|---|---|---|
| `/api/v1/misc/list-attachments` | `listAttachments()` | Không | JSON array `AttachmentInfo[]` |
| `/api/v1/misc/add-attachments` | `addAttachments()` | `attachments` file part lặp, `convertToPdfA3b?` | PDF |
| `/api/v1/misc/rename-attachment` | `renameAttachment()` | `attachmentName`, `newName` | PDF |
| `/api/v1/misc/delete-attachment` | `deleteAttachment()` | `attachmentName` | PDF |
| `/api/v1/misc/extract-attachments` | `extractAttachments()` | Không | ZIP |
| `/api/v1/misc/extract-single-attachment` | `extractSingleAttachment()` | `attachmentName` | Bytes file gốc + đúng MIME/tên |
| `/api/v1/misc/batch-process-attachments` | `applyBatchAttachmentOperations()` | `opsJson={renames:[{oldName,newName}],deletions:[...]}`, `attachments` lặp, `convertToPdfA3b?` | PDF |

`AttachmentInfo`: `filename`, `size?`, `contentType?`, `description?`,
`creationDate?`, `modificationDate?`. Không bọc array vào `{attachments:[]}`.
Batch bỏ qua tên rename/delete không tồn tại theo contract service FE, sau đó
UI list lại để đối chiếu. Single extract và batch có fallback khi 404/501;
vẫn nên code để không bắt FE upload lại file nhiều lần.

`convertToPdfA3b=true` là cam kết chuẩn đầu ra, không chỉ nhúng file. Cần
validator/engine tạo PDF/A phù hợp hoặc hạn chế control đó; không đổi metadata
rồi tự nhận đạt chuẩn. Nguồn: [S03].

## 10. P5 — Convert: bảng URL thực tế và phạm vi engine

Tất cả là POST multipart. `fileInput` có thể lặp để ghép ảnh/SVG; đa số chuyển
đổi phức tạp được FE gửi từng file. Trường `combineImages` quyết định cách FE
gom request, không phải trường BE luôn nhận. Dùng đúng MIME/tên file để ZIP
không bị FE đặt nhầm đuôi `.png`/`.pdf`.

| Endpoint | Hàm cần code | Fields FE đáng chú ý | Hướng triển khai/đánh giá |
|---|---|---|---|
| `/api/v1/convert/file/pdf` | `convertOfficeToPdf()` | `useStirlingOfficeConvert?`; format lấy từ file | LibreOffice; allowlist định dạng có kiểm thử |
| `/api/v1/convert/img/pdf` | `imagesToPdf()` | `fitOption`, `colorType`, `autoRotate`; `fileInput` lặp khi ghép | PDFBox + ImageIO; kiểm tra codec từng định dạng |
| `/api/v1/convert/pdf/img` | `pdfToImages()` | `imageFormat`, `colorType`, `dpi`, `singleOrMultiple` | PDFRenderer; ảnh đơn hoặc ZIP theo lựa chọn |
| `/api/v1/convert/pdf/text` | `pdfToTextOrRtf()` | `outputFormat=txt/rtf` | PDFTextStripper cho txt; viết RTF serializer hoặc engine riêng cho rtf |
| `/api/v1/convert/pdf/word` | `pdfToWord()` | `outputFormat=docx/odt` từ UI, model có doc | Spike PDF→editable document; chưa cam kết LibreOffice tự làm đúng |
| `/api/v1/convert/pdf/presentation` | `pdfToPresentation()` | `outputFormat=pptx/odp` từ UI, model có ppt | Spike riêng về nội dung/khả năng sửa, không chỉ đổi đuôi |
| `/api/v1/convert/pdf/csv` | `pdfToCsv()` | `pageNumbers=all` | Cần trích xuất bảng, không chỉ lấy text rồi đổi extension |
| `/api/v1/convert/pdf/xlsx` | `pdfToSpreadsheet()` | `pageNumbers=all` | Trích xuất bảng + writer XLSX, có thể cần POI/engine khác |
| `/api/v1/convert/pdf/markdown` | `pdfToMarkdown()` | `useStirlingOfficeConvert?` | Cần parser/serializer cấu trúc nội dung |
| `/api/v1/convert/pdf/html` | `pdfToHtml()` | `useStirlingOfficeConvert?` | Chọn mức bảo toàn layout và asset output; kiểm thử ZIP nếu có |
| `/api/v1/convert/pdf/xml` | `pdfToXml()` | `useStirlingOfficeConvert?` | Định nghĩa XML schema/ý nghĩa output trước khi triển khai |
| `/api/v1/convert/svg/pdf` | `svgToPdf()` | `combineIntoSinglePdf`, fileInput lặp | Cần renderer SVG tương ứng, không mặc định ImageIO đọc được SVG |
| `/api/v1/convert/html/pdf` | `htmlOrZipToPdf()` | `zoom`; input HTML hoặc ZIP | Renderer HTML có CSS/assets; PDF đã loại WeasyPrint nên phải chọn cách khác hoặc giới hạn định dạng |
| `/api/v1/convert/markdown/pdf` | `markdownToPdf()` | `useStirlingOfficeConvert?` | Markdown parser + renderer, không coi là Word→PDF |
| `/api/v1/convert/eml/pdf` | `emailToPdf()` | `includeAttachments`, `maxAttachmentSizeMB`, `downloadHtml`, `includeAllRecipients` | MIME/MSG parser + renderer; endpoint cũng nhận Outlook MSG |
| `/api/v1/convert/pdf/pdfa` | `convertPdfConformance()` | `outputFormat`, `strict`; PDF/X cũng dùng URL này với `outputFormat=pdfx` | Engine và validator chuẩn conformance; không coi metadata là đủ |
| `/api/v1/convert/pdf/ua` | `convertPdfToAccessiblePdf()` | `profile`, `language`, `overrideLanguage`, `embedFonts`, `title?`, `altText?` | Tagging/accessibility + validator; không chỉ nhúng font |
| `/api/v1/convert/cbz/pdf` | `cbzToPdf()` | `optimizeForEbook` | Giải ZIP ảnh an toàn + PDFBox |
| `/api/v1/convert/pdf/cbz` | `pdfToCbz()` | `dpi` | Render ảnh + ZIP comic |
| `/api/v1/convert/cbr/pdf` | `cbrToPdf()` | `optimizeForEbook` | Cần decoder RAR + PDFBox |
| `/api/v1/convert/pdf/cbr` | `pdfToCbr()` | `dpi` | Cần writer/CLI RAR có điều kiện phân phối phù hợp; không trả ZIP giả CBR |
| `/api/v1/convert/ebook/pdf` | `ebookToPdf()` | `embedAllFonts`, `includeTableOfContents`, `includePageNumbers`, `optimizeForEbook` | EPUB/MOBI/AZW3/FB2; PDF đã bỏ Calibre, cần engine thay thế hoặc giảm phạm vi |
| `/api/v1/convert/pdf/epub` | `pdfToEbook()` | `detectChapters`, `targetDevice`, `outputFormat=EPUB/AZW3` | EPUB và AZW3 là hai định dạng khác nhau; khảo sát engine thực tế |

Lưu ý wire:

- UI truyền `colorType=grayscale` trong khi generated model có chỗ viết
  `greyscale`: BE nên normalize và nhận cả hai.
- `imageFormat` có thể là jpg/jpeg/png/gif/tiff/bmp/webp theo lựa chọn FE;
  generated type không thể hiện đầy đủ mọi lựa chọn. Test builder và UI quan
  trọng hơn việc chỉ copy enum trong Swagger cũ.
- `useStirlingOfficeConvert` hiện chọn engine Stirling Office/cloud hoặc engine
  local. Backend mới không có Stirling Office: cần trả
  `stirlingOfficeConversion=false` và kiểm tra/hạn chế control liên quan; không
  route sang cloud hoặc bỏ qua yêu cầu engine mà không có quy ước rõ ràng.
- `/api/v1/convert/url/pdf` xuất hiện trong generated types nhưng không có trong
  23 URL của Convert map hiện tại; không đưa vào bắt buộc chỉ vì thấy trong types.
- `/api/v1/misc/decompress-pdf` cũng có trong types nhưng không thuộc 28 tool
  hiển thị/flow Compress đã khảo sát.

Ưu tiên làm chắc file→PDF, image↔PDF, PDF→TXT/RTF. Các nhánh khác phải được
triển khai hoặc phản ánh đúng là không hỗ trợ trong catalog FE. Không vừa giữ
toàn bộ menu vừa nói backend đã hoàn tất khi mới có bốn nhánh này.

Nguồn: [S09], [S13], [S14], [S15].

### 10.1. Bộ chạy LibreOffice cần code

| Lớp | Hàm/trách nhiệm |
|---|---|
| `LibreOfficeProcessRunner` | `runConversion`, `buildArguments`, `waitForResult`, `terminateProcessTree`, `collectProcessOutput` |
| `LibreOfficeProfileFactory` | `createIsolatedProfileUri` theo UUID, chuyển Path thành URI đúng |
| `OfficeConversionService` | Chọn input/export filter theo định dạng đã hỗ trợ, kiểm tra output thật |

Mỗi lần chạy: lấy permit bằng timeout → tạo workspace/profile → dùng
`ProcessBuilder` với từng argument → xử lý stdout/stderr → chờ tối đa thời
gian cấu hình → kiểm tra exit code và file đầu ra → trả output → dọn và release
permit trong finally. Không release khi chưa acquire, không ghép shell command
từ tên file người dùng. Nếu process treo thì hủy cả tiến trình con cần thiết.

Không cần LibreOffice cài trên máy để viết/compile Java; cần ở **nơi chạy**
conversion: máy local hoặc image backend. Không cần mở container trước mới
viết được các lớp này.

## 11. Những chức năng chạy ở FE, không tạo API giả

| Chức năng | Phần giữ ở FE | Backend liên quan còn cần |
|---|---|---|
| Sign / Add Text | Canvas/PDFium và export tại trình duyệt | Auth, font, bảo vệ file khi flow có dùng; storage chữ ký lưu sẵn chỉ là tùy chọn riêng |
| Add Image | Thêm ảnh trên PDF phía trình duyệt | Không tạo API xử lý chỉ vì registry có key `add-image` |
| Annotate / viewer | EmbedPDF/PDFium | `/fonts/**`; các tính năng attachment trong viewer có API riêng |
| PDF Text Editor | Sửa text/save phía trình duyệt | Font fallback đúng; không viết một text-editor endpoint rỗng |
| Remove Annotations | Processor dùng PDFium phía FE | Catalog coi thao tác này có sẵn dù không có POST BE |

Các key `sign`, `add-image`, `view-pdf`, `text-editor-pdf`,
`remove-annotations` là key availability, không chứng minh có route HTTP cùng
tên. Phân biệt với endpoint `/misc/add-image` còn nằm trong generated schema
nhưng không phải flow interactive Add Image cần ưu tiên ở đây.

## 12. Request nền và phần ngoài phạm vi PDF tối thiểu

Không triển khai toàn bộ Stirling enterprise để loại mọi request 404. Cần phân
loại theo call site và feature gate; request được FE xử lý fallback không đồng
nghĩa tính năng đó đã được backend hỗ trợ.

| Nhóm | Endpoint/flow thấy trong FE | Cách xử lý trong roadmap |
|---|---|---|
| Thông báo | GET `/api/v1/notifications?limit=...` | FE catch thành danh sách rỗng; nếu cung cấp API thì JSON `{notifications:[],viewerReviewsTeam:false,viewerKey:<stable-user-key>}` chỉ khi thực sự không có thông báo |
| Giải quyết/action thông báo | POST `/api/v1/notifications/{id}/resolved`, `/{id}/actions/{actionId}` | Chỉ cần khi triển khai notification records/actions thật; không trả thành công giả |
| Recommendations | GET `/api/v1/proprietary/ui-data/tool-recommendations`, POST `.../usage` | FE có fallback khi 404/501; có thể giữ ngoài MVP, hoặc viết `ToolRecommendationService`/`recordToolUsage` có dữ liệu thật |
| Báo lỗi tool | POST `/api/v1/file-run-events/reports`, `/removed-files` | Best-effort; tùy chọn audit/notification. Nếu thêm thì lưu event, không lưu PDF hoặc tên/tài liệu nhạy cảm tùy ý |
| Saved signatures | `/api/v1/proprietary/signatures`, `/{id}`, `/{id}/label` | Có cơ chế probe/fallback local; không cần để ký tay cơ bản. Cần khảo sát image URL nếu bật sync signature |
| Usage/admin info | `/api/v1/info/wau`, `/api/v1/proprietary/ui-data/admin-settings` | Có thể phát sinh tùy role/config; hoặc trả dữ liệu đếm thật, hoặc giới hạn panel FE tương ứng |
| License | `/api/v1/admin/license-info` | `LicenseContext` gọi cho admin. Không giả license/premium; ẩn/giới hạn phần billing ở FE hoặc adapter self-hosted thích hợp |
| Server storage | `/api/v1/storage/files`, `/folders`, `/share-links` và CRUD/download | Ngoài mô hình xử lý tạm trong PDF. Trả capability storage=false để FE dùng local storage; không coi cloud/share đã chạy |
| Account linking/cloud drive | `/api/v1/connected-accounts`, OAuth cloud drive | Không phải Google login. Tắt capability cloud integration nếu chưa triển khai |
| Mobile scan/sign | `/api/v1/mobile-scanner/...` | Ngoài MVP; không quảng bá capability mobile chưa có |
| Admin đầy đủ | `/api/v1/admin/settings/...`, `/user/admin/...`, `/user/users`, MFA, database backup, audit dashboard, API keys | Chỉ mở khi làm tính năng tương ứng. Các trang còn hiển thị cần giới hạn entry/navigation thay vì thêm endpoint giả |
| Processor/SaaS | policies, processing-folders, sources, workflow, teams, billing, Supabase | Không kéo vào backend PDF chỉ vì mode proprietary có source của chúng |

Đối với tài khoản ADMIN, không được giả `isAdmin=false` để tránh request. Khi
nghiệm thu phải test cả USER và ADMIN để tìm panel còn xuất hiện ngoài phạm vi.
Nếu giữ mọi màn hình Settings/admin nguyên trạng thì phạm vi backend sẽ rộng
hơn PDF; cần viết API thật cho các panel được giữ lại.

## 13. Các thay đổi FE tối thiểu dự kiến

Chưa thực hiện thay đổi nào trong danh sách này. Số file chính xác sẽ khóa sau
khi test integration, không cam kết "chỉ sửa một file" trước khi chạy app.

| Vị trí | Thay đổi tối thiểu | Vì sao cần |
|---|---|---|
| `core/api/config.ts` | Adapter login luôn bật và catalog khả năng local; bỏ gọi API bật/tắt BE | Giữ quyết định trước đó mà không sửa từng component đọc config |
| `core/constants/convertConstants.ts` hoặc adapter catalog được dùng bởi Convert | Chỉ hiển thị/cho chọn nhánh đã có nếu không làm đủ 23 endpoint | Không để menu cho phép chức năng backend không có; kiểm tra cả `EXTENSION_TO_ENDPOINT`, matrix và lựa chọn `any` |
| Settings Auto Rotate | Hạn chế tùy chọn OSD nếu không thêm engine | Giữ quyết định bỏ Tesseract, tránh lựa chọn luôn thất bại |
| `vite.config.ts` hoặc FE public fonts | Thêm đường phục vụ `/fonts/**` cho dev | Proxy hiện không chuyển font tới BE |
| Entrypoint/navigation ngoài phạm vi | Giới hạn billing/processor/admin/MFA/cloud nếu chưa làm | Không cần dựng lại backend enterprise; vẫn giữ các tools chính |
| Đăng ký local nếu cần | Nối route/handler tới `/api/v1/auth/register` | Spring auth client hiện không có signUp local được nối sẵn |

Nếu giữ OAuth redirect thì **không cần** thay Google button và AuthCallback
thành GIS ID-token flow. Nếu sau này chủ động chọn GIS, phải tính thêm thay đổi
UI đó và không dùng luồng redirect trong roadmap này cùng lúc một cách mơ hồ.

## 14. Thứ tự triển khai và điều kiện nghiệm thu

### P0 — Khóa hợp đồng và chạy bootstrap

- [x] Đã đọc registry, mapper/form builders, auth client, callback, upload và response handling.
- [ ] Chạy FE mode proprietary với backend để ghi nhận request thực tế cho USER/ADMIN.
- [x] Viết status, app-config, login UI metadata và footer.
- [ ] Phục vụ fonts cho trình duyệt.
- [ ] Tích hợp adapter config theo quyết định bỏ API bật/tắt; xác nhận routing/gating đúng.
- [ ] Chốt bảng conversion nào triển khai đầy đủ, bảng nào tạm ẩn; không đổi engine chưa kiểm thử thành "supported".

### P1 — Auth hoàn chỉnh

- [x] Entity/repository, register/login/me/refresh/logout, cookie + CSRF và JWT filter.
- [x] Account read/change-password/change-password-on-login/change-username.
- [x] OAuth Google redirect, cấu hình client secret/redirect URI và Nginx routes; Vite FE đã có proxy tương ứng.
- [x] Migration V3 `auth_sessions` và liên kết refresh token để thu hồi access session ngay.
- [ ] Nghiệm thu runtime/Google trên trình duyệt; chưa chạy test theo yêu cầu hiện tại.
- [ ] Test sai mật khẩu, user disabled, JWT hết hạn, refresh rotation/logout,
  Google state sai, email trùng và redirect không được phép.
- [ ] Quyết định flow tạo user local/ADMIN; nếu có self-registration thì nối FE thật.

### P2 — PDF infrastructure và protection

- [ ] Validation, page parser, workspace, output/header/MIME, exception mapping.
- [ ] Prepare/restore protection với test owner/opening password.
- [ ] Đảm bảo không lưu PDF vào DB, không sót temp file khi thất bại.

### P3 — Trang, bố cục và Split

- [ ] Merge, rearrange/extract, remove, rotate, crop, scale.
- [ ] Layout, booklet, single page.
- [ ] Đủ sáu URL Split hoặc hạn chế phương pháp chưa làm ở FE.
- [ ] Test thứ tự/lặp trang, ranges, rotations, custom sizes, ZIP và metadata.

### P4 — Nội dung và các tính năng liên quan

- [ ] Page numbers, watermark, add/remove password, image extraction/removal.
- [ ] Remove Blanks trả ZIP đúng handler FE.
- [ ] Đủ attachment manager và batch operations.
- [ ] Compress xử lý đúng option đã cho chọn; Auto Rotate trả JSON đúng dryRun.
- [ ] Test các thao tác client-side vẫn chạy, font Việt hiển thị/save đúng.

### P5 — Convert và LibreOffice

- [ ] Process runner có profile riêng, permit, timeout, cleanup và font.
- [ ] Image↔PDF, Office→PDF, PDF→TXT/RTF trước.
- [ ] Spike PDF→Word/PPT, bảng→CSV/XLSX và các nhánh còn giữ trong UI.
- [ ] Conformance/PDF-A/PDF-UA/PDF-X có validation nếu được giữ.
- [ ] Test mỗi format và option, nhiều ảnh ghép, output ZIP, file lỗi,
  timeout và nhiều job đồng thời; không dùng success giả/đổi đuôi file.

### P6 — Ghép môi trường và xác nhận tương thích

- [ ] `./mvnw clean verify` trên môi trường có JDK 21 và dependencies.
- [ ] Integration tests MySQL/Flyway và Testcontainers thực sự chạy, không chỉ skip.
- [ ] Docker image backend có LibreOffice và font chạy được conversion thật.
- [ ] Nginx proxy `/api/`, `/oauth2/`, `/login/oauth2/`, và phục vụ/proxy `/fonts/`;
  `/auth/callback` vẫn về SPA. Mẫu Nginx hiện tại mới có `/api/`, cần bổ sung.
- [ ] Đồng bộ 100 MB upload, timeout proxy đủ cả queue wait + conversion,
  callback URL và cookie theo public origin.
- [ ] Chạy các thao tác từ UI thật, xác minh download được file hợp lệ;
  kiểm tra tab Network không còn lỗi ngoài các capability đã chủ động loại khỏi phạm vi.
- [ ] Ghi rõ endpoint nào đã hoàn tất, endpoint nào deferred và FE patch nào đã áp dụng.

## 15. Dẫn chiếu source để triển khai

Các đường dẫn sau thuộc FE đã khảo sát, không phải mã backend đã có:

- [S01 — Tool registry và bộ lọc ẩn](../pdf/Stirling-PDF/local-projects/frontend/src/editor/core/data/useTranslatedToolRegistry.tsx).
- [S02 — FormData mapper dùng chung](../pdf/Stirling-PDF/local-projects/frontend/src/editor/core/hooks/tools/shared/toolApiMapping.ts).
- [S03 — Attachment service, fields và fallback](../pdf/Stirling-PDF/local-projects/frontend/src/editor/core/services/attachmentService.ts).
- [S04 — Axios core](../pdf/Stirling-PDF/local-projects/frontend/src/editor/core/services/apiClient.ts),
  [interceptor core](../pdf/Stirling-PDF/local-projects/frontend/src/editor/core/services/apiClientSetup.ts),
  [interceptor proprietary](../pdf/Stirling-PDF/local-projects/frontend/src/editor/proprietary/services/apiClientSetup.ts).
- [S05 — Spring auth client](../pdf/Stirling-PDF/local-projects/frontend/src/editor/proprietary/auth/spring/springAuthClient.ts),
  [login UI contract](../pdf/Stirling-PDF/local-projects/frontend/src/editor/proprietary/auth/ui/useSpringLogin.ts).
- [S06 — OAuth callback FE](../pdf/Stirling-PDF/local-projects/frontend/src/editor/proprietary/routes/AuthCallback.tsx).
- [S07 — Prepare/restore và password flow](../pdf/Stirling-PDF/local-projects/frontend/src/editor/core/services/pdfSessionUnlock.ts).
- [S08 — Font URLs](../pdf/Stirling-PDF/local-projects/frontend/src/editor/core/services/fontBaseUrl.ts),
  [font manifest trong code](../pdf/Stirling-PDF/local-projects/frontend/src/editor/core/services/pdfiumFontFallback.ts).
- [S09 — Convert request builder/processor](../pdf/Stirling-PDF/local-projects/frontend/src/editor/core/hooks/tools/convert/useConvertOperation.ts).
- [S10 — Response files](../pdf/Stirling-PDF/local-projects/frontend/src/editor/core/utils/toolResponseProcessor.ts),
  [filename parser](../pdf/Stirling-PDF/local-projects/frontend/src/editor/core/utils/fileResponseUtils.ts),
  [tool API calls](../pdf/Stirling-PDF/local-projects/frontend/src/editor/core/hooks/tools/shared/useToolApiCalls.ts).
- [S11 — Split URLs và ZIP handler](../pdf/Stirling-PDF/local-projects/frontend/src/editor/core/hooks/tools/split/useSplitOperation.ts).
- [S12 — Auto Rotate dry-run và report](../pdf/Stirling-PDF/local-projects/frontend/src/editor/core/hooks/tools/autoRotate/useAutoRotateOperation.ts).
- [S13 — Convert endpoints/matrix](../pdf/Stirling-PDF/local-projects/frontend/src/editor/core/constants/convertConstants.ts).
- [S14 — Generated request models](../pdf/Stirling-PDF/local-projects/frontend/src/editor/core/types/toolApiTypes.ts).
- [S15 — Convert supported inputs](../pdf/Stirling-PDF/local-projects/frontend/src/editor/core/constants/convertSupportedFornats.ts).
- [S16 — Config API](../pdf/Stirling-PDF/local-projects/frontend/src/editor/core/api/config.ts),
  [availability hooks](../pdf/Stirling-PDF/local-projects/frontend/src/editor/core/hooks/useEndpointConfig.ts),
  [AppConfig type](../pdf/Stirling-PDF/local-projects/frontend/src/editor/core/types/appConfig.ts),
  [backend probe](../pdf/Stirling-PDF/local-projects/frontend/src/editor/core/hooks/useBackendProbe.ts).
- [S17 — Account API](../pdf/Stirling-PDF/local-projects/frontend/src/editor/core/services/accountService.ts).
- [S18 — Remove Blanks ZIP](../pdf/Stirling-PDF/local-projects/frontend/src/editor/core/hooks/tools/removeBlanks/useRemoveBlanksOperation.ts),
  [Extract Images ZIP](../pdf/Stirling-PDF/local-projects/frontend/src/editor/core/hooks/tools/extractImages/useExtractImagesOperation.ts),
  [Extract Pages dùng rearrange](../pdf/Stirling-PDF/local-projects/frontend/src/editor/core/hooks/tools/extractPages/useExtractPagesOperation.ts).

Các nhãn `[Sxx]` trong nội dung trỏ đến mục này. Appendix dưới giữ snapshot
request model để tra field/enum; mapper runtime và actual UI vẫn có ưu tiên khi
phát hiện lệch với generated types cũ.

## 16. Appendix — Snapshot request models từ FE

Bảng này lấy trực tiếp từ `src/editor/core/types/toolApiTypes.ts`, bỏ comment để dễ tra. `?` là optional trong generated model, không có nghĩa mọi option đã được backend mới hỗ trợ. `fileInput` được mapper thêm riêng nên không xuất hiện trong phần fields bên dưới. File part phụ như `attachments` và `watermarkImage` vẫn cần gửi đúng tên. Các khác biệt runtime `jpg/jpeg`, `grayscale/greyscale`, định dạng ảnh và field bảo vệ bổ sung đã ghi ở các mục nghiệp vụ.

| Endpoint POST | Request model | Fields theo generated type | Source |
|---|---|---|---|
| `/api/v1/convert/cbr/pdf` | `ConvertCbrToPdfRequest` | `optimizeForEbook?: boolean;` | [L311](../pdf/Stirling-PDF/local-projects/frontend/src/editor/core/types/toolApiTypes.ts#L311) |
| `/api/v1/convert/cbz/pdf` | `ConvertCbzToPdfRequest` | `optimizeForEbook?: boolean;` | [L317](../pdf/Stirling-PDF/local-projects/frontend/src/editor/core/types/toolApiTypes.ts#L317) |
| `/api/v1/convert/ebook/pdf` | `ConvertEbookToPdfRequest` | `embedAllFonts?: true \| false; includePageNumbers?: true \| false; includeTableOfContents?: true \| false; optimizeForEbook?: true \| false; useStirlingOfficeConvert?: boolean;` | [L323](../pdf/Stirling-PDF/local-projects/frontend/src/editor/core/types/toolApiTypes.ts#L323) |
| `/api/v1/convert/eml/pdf` | `EmlToPdfRequest` | `downloadHtml?: boolean; includeAllRecipients?: boolean; includeAttachments?: boolean; maxAttachmentSizeMB?: number; useStirlingOfficeConvert?: boolean;` | [L484](../pdf/Stirling-PDF/local-projects/frontend/src/editor/core/types/toolApiTypes.ts#L484) |
| `/api/v1/convert/file/pdf` | `GeneralFile` | `useStirlingOfficeConvert?: boolean;` | [L567](../pdf/Stirling-PDF/local-projects/frontend/src/editor/core/types/toolApiTypes.ts#L567) |
| `/api/v1/convert/html/pdf` | `HTMLToPdfRequest` | `useStirlingOfficeConvert?: boolean; zoom?: number;` | [L572](../pdf/Stirling-PDF/local-projects/frontend/src/editor/core/types/toolApiTypes.ts#L572) |
| `/api/v1/convert/img/pdf` | `ConvertToPdfRequest` | `autoRotate?: boolean; colorType?: "color" \| "greyscale" \| "blackwhite"; fitOption?: \| "fillPage" \| "fitDocumentToImage" \| "fitDocumentToPage" \| "maintainAspectRatio";` | [L410](../pdf/Stirling-PDF/local-projects/frontend/src/editor/core/types/toolApiTypes.ts#L410) |
| `/api/v1/convert/markdown/pdf` | `GeneralFile` | `useStirlingOfficeConvert?: boolean;` | [L567](../pdf/Stirling-PDF/local-projects/frontend/src/editor/core/types/toolApiTypes.ts#L567) |
| `/api/v1/convert/pdf/cbr` | `ConvertPdfToCbrRequest` | `dpi: number;` | [L351](../pdf/Stirling-PDF/local-projects/frontend/src/editor/core/types/toolApiTypes.ts#L351) |
| `/api/v1/convert/pdf/cbz` | `ConvertPdfToCbzRequest` | `dpi: number;` | [L357](../pdf/Stirling-PDF/local-projects/frontend/src/editor/core/types/toolApiTypes.ts#L357) |
| `/api/v1/convert/pdf/csv` | `PDFWithPageNums` | `pageNumbers?: string;` | [L915](../pdf/Stirling-PDF/local-projects/frontend/src/editor/core/types/toolApiTypes.ts#L915) |
| `/api/v1/convert/pdf/epub` | `ConvertPdfToEpubRequest` | `detectChapters?: true \| false; outputFormat?: "EPUB" \| "AZW3"; targetDevice?: "TABLET_PHONE_IMAGES" \| "KINDLE_EINK_TEXT"; useStirlingOfficeConvert?: boolean;` | [L363](../pdf/Stirling-PDF/local-projects/frontend/src/editor/core/types/toolApiTypes.ts#L363) |
| `/api/v1/convert/pdf/html` | `ConvertPdfHtmlRequest` | `useStirlingOfficeConvert?: boolean;` | [L345](../pdf/Stirling-PDF/local-projects/frontend/src/editor/core/types/toolApiTypes.ts#L345) |
| `/api/v1/convert/pdf/img` | `ConvertToImageRequest` | `colorType?: "color" \| "greyscale" \| "blackwhite"; dpi?: number; imageFormat?: "png" \| "jpeg" \| "jpg" \| "gif" \| "webp"; includeAnnotations?: boolean; pageNumbers?: string; singleOrMultiple?: "single" \| "multiple";` | [L384](../pdf/Stirling-PDF/local-projects/frontend/src/editor/core/types/toolApiTypes.ts#L384) |
| `/api/v1/convert/pdf/markdown` | `ConvertPdfMarkdownRequest` | `useStirlingOfficeConvert?: boolean;` | [L348](../pdf/Stirling-PDF/local-projects/frontend/src/editor/core/types/toolApiTypes.ts#L348) |
| `/api/v1/convert/pdf/pdfa` | `PdfToPdfARequest` | `outputFormat: \| "pdfa" \| "pdfa-1" \| "pdfa-2" \| "pdfa-2b" \| "pdfa-3" \| "pdfa-3b" \| "pdfa-1a" \| "pdfa-2a" \| "pdfa-3a" \| "pdfx"; pdfUa?: boolean; strict?: boolean; useStirlingOfficeConvert?: boolean;` | [L950](../pdf/Stirling-PDF/local-projects/frontend/src/editor/core/types/toolApiTypes.ts#L950) |
| `/api/v1/convert/pdf/presentation` | `PdfToPresentationRequest` | `outputFormat: "ppt" \| "pptx" \| "odp"; useStirlingOfficeConvert?: boolean;` | [L1012](../pdf/Stirling-PDF/local-projects/frontend/src/editor/core/types/toolApiTypes.ts#L1012) |
| `/api/v1/convert/pdf/text` | `PdfToTextOrRTFRequest` | `outputFormat: "rtf" \| "txt"; useStirlingOfficeConvert?: boolean;` | [L1019](../pdf/Stirling-PDF/local-projects/frontend/src/editor/core/types/toolApiTypes.ts#L1019) |
| `/api/v1/convert/pdf/ua` | `PdfToPdfUaRequest` | `altText?: string; embedFonts?: boolean; existingTags?: "auto" \| "keep" \| "rebuild"; figurePolicy?: "require-alt" \| "mark-decorative"; language?: string; overrideLanguage?: boolean; profile?: "ua1" \| "ua2"; title?: string;` | [L978](../pdf/Stirling-PDF/local-projects/frontend/src/editor/core/types/toolApiTypes.ts#L978) |
| `/api/v1/convert/pdf/word` | `PdfToWordRequest` | `outputFormat: "doc" \| "docx" \| "odt"; useStirlingOfficeConvert?: boolean;` | [L1026](../pdf/Stirling-PDF/local-projects/frontend/src/editor/core/types/toolApiTypes.ts#L1026) |
| `/api/v1/convert/pdf/xlsx` | `PDFWithPageNums` | `pageNumbers?: string;` | [L915](../pdf/Stirling-PDF/local-projects/frontend/src/editor/core/types/toolApiTypes.ts#L915) |
| `/api/v1/convert/pdf/xml` | `ConvertPdfXmlRequest` | `useStirlingOfficeConvert?: boolean;` | [L381](../pdf/Stirling-PDF/local-projects/frontend/src/editor/core/types/toolApiTypes.ts#L381) |
| `/api/v1/convert/svg/pdf` | `SvgToPdfRequest` | `combineIntoSinglePdf?: boolean;` | [L1564](../pdf/Stirling-PDF/local-projects/frontend/src/editor/core/types/toolApiTypes.ts#L1564) |
| `/api/v1/general/booklet-imposition` | `BookletImpositionRequest` | `addBorder?: boolean; addGutter?: boolean; doubleSided?: boolean; duplexPass?: "BOTH" \| "FIRST" \| "SECOND"; flipOnShortEdge?: boolean; gutterSize?: number; pagesPerSheet?: 2; spineLocation?: "LEFT" \| "RIGHT";` | [L267](../pdf/Stirling-PDF/local-projects/frontend/src/editor/core/types/toolApiTypes.ts#L267) |
| `/api/v1/general/crop` | `CropPdfForm` | `autoCrop?: boolean; height?: number; pageNumbers?: string; removeDataOutsideCrop?: boolean; width?: number; x?: number; y?: number;` | [L438](../pdf/Stirling-PDF/local-projects/frontend/src/editor/core/types/toolApiTypes.ts#L438) |
| `/api/v1/general/merge-pdfs` | `MergePdfsRequest` | `clientFileIds?: string; fileOrder?: string; generateToc?: boolean; removeCertSign?: boolean; sortType?: \| "orderProvided" \| "byFileName" \| "byDateModified" \| "byDateCreated" \| "byPDFTitle";` | [L745](../pdf/Stirling-PDF/local-projects/frontend/src/editor/core/types/toolApiTypes.ts#L745) |
| `/api/v1/general/multi-page-layout` | `MergeMultiplePagesRequest` | `addBorder?: boolean; arrangement?: "BY_ROWS" \| "BY_COLUMNS"; borderWidth?: number; bottomMargin?: number; cols?: number; innerMargin?: number; leftMargin?: number; mode?: "DEFAULT" \| "CUSTOM"; orientation?: "PORTRAIT" \| "LANDSCAPE"; pagesPerSheet?: 2 \| 4 \| 9 \| 16; readingDirection?: "LTR" \| "RTL"; rightMargin?: number; rows?: number; topMargin?: number;` | [L687](../pdf/Stirling-PDF/local-projects/frontend/src/editor/core/types/toolApiTypes.ts#L687) |
| `/api/v1/general/pdf-to-single-page` | `GeneralPdfToSinglePageRequest` | `Record<string, never>` | [L570](../pdf/Stirling-PDF/local-projects/frontend/src/editor/core/types/toolApiTypes.ts#L570) |
| `/api/v1/general/rearrange-pages` | `RearrangePagesRequest` | `customMode?: \| "CUSTOM" \| "REVERSE_ORDER" \| "DUPLEX_SORT" \| "BOOKLET_SORT" \| "SIDE_STITCH_BOOKLET_SORT" \| "ODD_EVEN_SPLIT" \| "ODD_EVEN_MERGE" \| "REMOVE_FIRST" \| "REMOVE_LAST" \| "REMOVE_FIRST_AND_LAST" \| "DUPLICATE"; pageNumbers?: string;` | [L1094](../pdf/Stirling-PDF/local-projects/frontend/src/editor/core/types/toolApiTypes.ts#L1094) |
| `/api/v1/general/remove-image-pdf` | `GeneralRemoveImagePdfRequest` | `Record<string, never>` | [L571](../pdf/Stirling-PDF/local-projects/frontend/src/editor/core/types/toolApiTypes.ts#L571) |
| `/api/v1/general/remove-pages` | `PDFWithPageNums` | `pageNumbers?: string;` | [L915](../pdf/Stirling-PDF/local-projects/frontend/src/editor/core/types/toolApiTypes.ts#L915) |
| `/api/v1/general/rotate-pdf` | `RotatePDFRequest` | `angle: 0 \| 90 \| 180 \| 270;` | [L1299](../pdf/Stirling-PDF/local-projects/frontend/src/editor/core/types/toolApiTypes.ts#L1299) |
| `/api/v1/general/scale-pages` | `ScalePagesRequest` | `customHeight?: number; customUnit?: "mm" \| "cm" \| "in"; customWidth?: number; orientation?: "PORTRAIT" \| "LANDSCAPE"; pageSize?: \| "A0" \| "A1" \| "A2" \| "A3" \| "A4" \| "A5" \| "A6" \| "LETTER" \| "LEGAL" \| "KEEP" \| "CUSTOM"; scaleFactor?: number;` | [L1331](../pdf/Stirling-PDF/local-projects/frontend/src/editor/core/types/toolApiTypes.ts#L1331) |
| `/api/v1/general/split-by-size-or-count` | `SplitPdfBySizeOrCountRequest` | `splitType?: 0 \| 1 \| 2; splitValue?: string;` | [L1554](../pdf/Stirling-PDF/local-projects/frontend/src/editor/core/types/toolApiTypes.ts#L1554) |
| `/api/v1/general/split-for-poster-print` | `PosterPdfRequest` | `pageSize: "A4" \| "Letter" \| "A3" \| "A5" \| "Legal" \| "Tabloid"; rightToLeft?: boolean; xFactor?: number; yFactor?: number;` | [L1038](../pdf/Stirling-PDF/local-projects/frontend/src/editor/core/types/toolApiTypes.ts#L1038) |
| `/api/v1/general/split-pages` | `SplitPagesRequest` | `pageNumbers?: string;` | [L1507](../pdf/Stirling-PDF/local-projects/frontend/src/editor/core/types/toolApiTypes.ts#L1507) |
| `/api/v1/general/split-pdf-by-chapters` | `SplitPdfByChaptersRequest` | `allowDuplicates?: boolean; bookmarkLevel?: number; includeMetadata?: boolean;` | [L1513](../pdf/Stirling-PDF/local-projects/frontend/src/editor/core/types/toolApiTypes.ts#L1513) |
| `/api/v1/general/split-pdf-by-sections` | `SplitPdfBySectionsRequest` | `horizontalDivisions?: number; merge?: boolean; pageNumbers?: string; splitMode?: \| "CUSTOM" \| "SPLIT_ALL_EXCEPT_FIRST_AND_LAST" \| "SPLIT_ALL_EXCEPT_FIRST" \| "SPLIT_ALL_EXCEPT_LAST" \| "SPLIT_ALL"; verticalDivisions?: number;` | [L1527](../pdf/Stirling-PDF/local-projects/frontend/src/editor/core/types/toolApiTypes.ts#L1527) |
| `/api/v1/misc/add-attachments` | `AddAttachmentRequest` | `attachments: File[]; convertToPdfA3b?: boolean;` | [L12](../pdf/Stirling-PDF/local-projects/frontend/src/editor/core/types/toolApiTypes.ts#L12) |
| `/api/v1/misc/add-page-numbers` | `AddPageNumbersRequest` | `customMargin?: "small" \| "medium" \| "large" \| "x-large"; customText?: string; fontColor?: string; fontSize?: number; fontType: "helvetica" \| "courier" \| "times"; pageNumbers?: string; pagesToNumber?: string; position?: 1 \| 2 \| 3 \| 4 \| 5 \| 6 \| 7 \| 8 \| 9; startingNumber?: number; zeroPad?: number;` | [L28](../pdf/Stirling-PDF/local-projects/frontend/src/editor/core/types/toolApiTypes.ts#L28) |
| `/api/v1/misc/auto-rotate-pdf` | `AutoRotatePdfRequest` | `confidenceThreshold?: number; detectionMode?: "auto" \| "text" \| "osd"; dryRun?: boolean; inferUndetected?: boolean; pageRotations?: PageRotation[];` | [L221](../pdf/Stirling-PDF/local-projects/frontend/src/editor/core/types/toolApiTypes.ts#L221) |
| `/api/v1/misc/auto-split-pdf` | `AutoSplitPdfRequest` | `duplexMode?: boolean;` | [L256](../pdf/Stirling-PDF/local-projects/frontend/src/editor/core/types/toolApiTypes.ts#L256) |
| `/api/v1/misc/batch-process-attachments` | `BatchAttachmentRequest` | `attachments?: File[]; convertToPdfA3b?: boolean; opsJson?: string;` | [L262](../pdf/Stirling-PDF/local-projects/frontend/src/editor/core/types/toolApiTypes.ts#L262) |
| `/api/v1/misc/compress-pdf` | `OptimizePdfRequest` | `expectedOutputSize?: string; grayscale?: boolean; lineArt?: boolean; lineArtEdgeLevel?: 1 \| 2 \| 3; lineArtThreshold?: number; linearize?: boolean; normalize?: boolean; optimizeLevel?: 1 \| 2 \| 3 \| 4 \| 5 \| 6 \| 7 \| 8 \| 9;` | [L828](../pdf/Stirling-PDF/local-projects/frontend/src/editor/core/types/toolApiTypes.ts#L828) |
| `/api/v1/misc/delete-attachment` | `DeleteAttachmentRequest` | `attachmentName: string;` | [L468](../pdf/Stirling-PDF/local-projects/frontend/src/editor/core/types/toolApiTypes.ts#L468) |
| `/api/v1/misc/extract-attachments` | `ExtractAttachmentsRequest` | `Record<string, never>` | [L506](../pdf/Stirling-PDF/local-projects/frontend/src/editor/core/types/toolApiTypes.ts#L506) |
| `/api/v1/misc/extract-images` | `PDFExtractImagesRequest` | `format?: "png" \| "jpeg" \| "gif";` | [L908](../pdf/Stirling-PDF/local-projects/frontend/src/editor/core/types/toolApiTypes.ts#L908) |
| `/api/v1/misc/extract-single-attachment` | `ExtractSingleAttachmentRequest` | `attachmentName: string;` | [L535](../pdf/Stirling-PDF/local-projects/frontend/src/editor/core/types/toolApiTypes.ts#L535) |
| `/api/v1/misc/list-attachments` | `ListAttachmentsRequest` | `Record<string, never>` | [L639](../pdf/Stirling-PDF/local-projects/frontend/src/editor/core/types/toolApiTypes.ts#L639) |
| `/api/v1/misc/remove-blanks` | `RemoveBlankPagesRequest` | `threshold?: number; whitePercent?: number;` | [L1231](../pdf/Stirling-PDF/local-projects/frontend/src/editor/core/types/toolApiTypes.ts#L1231) |
| `/api/v1/misc/rename-attachment` | `RenameAttachmentRequest` | `attachmentName: string; newName: string;` | [L1263](../pdf/Stirling-PDF/local-projects/frontend/src/editor/core/types/toolApiTypes.ts#L1263) |
| `/api/v1/security/add-password` | `AddPasswordRequest` | `keyLength?: 40 \| 128 \| 256; ownerPassword?: string; password?: string; preserveExisting?: boolean; preventAssembly?: boolean; preventExtractContent?: boolean; preventExtractForAccessibility?: boolean; preventFillInForm?: boolean; preventModify?: boolean; preventModifyAnnotations?: boolean; preventPrinting?: boolean; preventPrintingFaithful?: boolean; sourcePassword?: string;` | [L70](../pdf/Stirling-PDF/local-projects/frontend/src/editor/core/types/toolApiTypes.ts#L70) |
| `/api/v1/security/add-watermark` | `AddWatermarkRequest` | `alphabet?: "roman" \| "arabic" \| "japanese" \| "korean" \| "chinese" \| "thai"; convertPDFToImage?: boolean; customColor?: string; fontSize?: number; heightSpacer?: number; opacity?: number; rotation?: number; watermarkImage?: File; watermarkText?: string; watermarkType?: "text" \| "image"; widthSpacer?: number;` | [L175](../pdf/Stirling-PDF/local-projects/frontend/src/editor/core/types/toolApiTypes.ts#L175) |
| `/api/v1/security/remove-password` | `RemovePasswordRequest` | `ownerPassword?: string; password?: string; removeAll?: boolean; retainedOpeningPassword?: string; sourcePassword?: string;` | [L1241](../pdf/Stirling-PDF/local-projects/frontend/src/editor/core/types/toolApiTypes.ts#L1241) |
