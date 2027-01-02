# VFast for Windows

Bản Windows của VFast, dựng trên nền Neko v2ray for Windows: cùng engine Xray-core, Wintun,
WebView2, giao diện pixel và âm thanh 8-bit, nhưng **không có tài khoản Neko**.

## Khác Neko v2ray ở đâu

Đã bỏ hẳn:

- đăng nhập / đăng xuất tài khoản, đồng bộ tài khoản, đơn hàng, avatar;
- mọi request tới `you.nekovpn.org` (portal) và `api.github.com/repos/KevinSamaVn/neko_v2ray`;
- tự kiểm tra cập nhật và tự tải `update.exe`;
- nút mở `nekovpn.org`.

Giữ nguyên phần proxy:

- VLESS, VMess, Trojan, Shadowsocks qua tcp, ws, grpc, httpupgrade, xhttp; TLS, REALITY và
  cấu hình không mã hóa.
- Spoof SNI (decoy222) qua WinDivert, tự lấy `spoof` trong link hoặc bật *Tự động Spoof SNI*;
  `www.speedtest.net` là decoy mặc định, TTL 1.
- Đổi Address cho nhiều cấu hình cùng lúc (VLESS WS TLS nằm trên cùng).
- Link đăng ký có dung lượng và ngày hết hạn; đo từng máy chủ hoặc tất cả; tự chọn Mux khi nhanh hơn.
- Gộp tốc độ nhiều máy chủ, tự bỏ máy không trả lời.
- Chọn ứng dụng không đi qua VPN; chia sẻ LAN qua proxy cổng 10808.
- Wintun adapter riêng, chặn rò rỉ DNS/IPv6, tự nối lại, tự kết nối, mở cùng Windows, chạy ở khay.
- Nhật ký 12 nhóm nguyên nhân, xuất `.txt`; hướng dẫn từng bước; tiếng Việt và tiếng Anh.

Dữ liệu của bản này nằm riêng, không đọc file của Neko:

- cấu hình: `%APPDATA%\VFast for Windows\vfast.json`
- cache WebView2: `%LOCALAPPDATA%\VFast for Windows\WebView2`

## Yêu cầu

- Windows 10/11 x64, quyền administrator (Wintun + route).
- Microsoft Edge WebView2 Runtime. Thiếu thì app mở trang tải của Microsoft rồi thoát.
- `wintun.dll` nằm cạnh `VFast.exe`. `WinDivert64.sys` được nhúng trong exe.

## Build

Cần Go 1.27+, git và mạng. PowerShell 5.1 trở lên:

```powershell
powershell -ExecutionPolicy Bypass -File windows\scripts\build.ps1 -Version 2.0.0
```

Script sẽ:

1. clone Xray-core đúng tag/commit trong `core/versions.env`, áp 12 patch trong `core/patches/`;
2. tải `WinDivert64.sys` và `wintun.dll` theo `drivers.env`, kiểm SHA-256, chép driver vào ba thư mục
   `transport/internet/{decoy,tls/tlsspoof,finalmask/rawpacket}/windivert/assets/`;
3. sinh resource bằng `go-winres` (icon, manifest admin, version);
4. build `VFast.exe` với `CGO_ENABLED=0 GOOS=windows GOARCH=amd64`, cờ
   `-trimpath -buildvcs=false -ldflags="-s -w -H=windowsgui -checklinkname=0 -X main.version=<version>"`;
5. đóng gói `windows\dist\VFast-<version>-windows-x64.zip` gồm exe, `wintun.dll`, README và licenses,
   kèm `SHA256SUMS.txt`.

Xray-core đã chuẩn bị nằm ở `windows\build\xray-core` (có dấu `.ready`); script bỏ qua bước clone
khi thấy dấu này. Muốn build lại core từ đầu thì xoá thư mục đó.

## Test

```powershell
cd windows
go test ./internal/neko
go test ./internal/engine
```

Test tunnel cần quyền admin, `wintun.dll` cạnh test binary và biến `NEKO_LAB=1`; chúng thay đổi
route tạm thời nên chỉ chạy trên máy test.

## Cấu trúc

- `main_windows.go` — cửa sổ WebView2, tray, single-instance, WebView2 check.
- `app.go` — trạng thái, `Call` dispatcher, kết nối/ngắt, settings, log.
- `downloads.go` — xuất log và file tải về.
- `page.go` + `ui/` — giao diện nhúng (HTML/CSS/JS, font, âm thanh, tour).
- `internal/neko/` — parse link, sinh config Xray, subscription, store.
- `internal/engine/` — chạy Xray nhúng, log, đo độ trễ.
- `core/` — patch và version pin của Xray-core.
- `scripts/build.ps1` — build portable zip.
- `installer/vfast.nsi` — installer NSIS tuỳ chọn (cần makensis).

## Giấy phép

Phần Windows của Neko v2ray là MPL-2.0 (`LICENSE`); repo gốc Neko là GPL-3.0. Bản fork này phát
hành theo GPL-3.0, giữ đầy đủ credit và giấy phép của Neko, Xray-core, WinDivert, Wintun,
go-webview2, systray, font và pixel icons trong `licenses/`.

Mã nguồn: https://github.com/mtpfan199-blip/vfast
