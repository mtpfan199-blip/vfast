# VFast 2.0.0

Bản Android của **Neko v2ray** (`KevinSamaVn/neko_v2ray`, Windows): cùng giao diện, cùng danh sách máy chủ, cùng tài khoản/đơn hàng, cùng chuẩn đoán lỗi và cùng cơ chế tunnel. Viết bằng Kotlin + Jetpack Compose, chạy Xray-core qua `libv2ray` tự build (có bản vá Neko), dùng `VpnService` của Android, không cần root.

Mã nguồn: <https://github.com/mtpfan199-blip/vfast>. Dự án gốc: <https://github.com/KevinSamaVn/neko_v2ray>.

## Chức năng (đối chiếu Neko v2ray)

- **Máy chủ**: thêm link `vless://`, `vmess://`, `trojan://`, `ss://` hoặc subscription `https://...`; tìm kiếm; sửa; xoá; gộp máy chủ trùng; đổi địa chỉ; thẻ độ trễ (xanh/vàng/đỏ); bật/tắt nhiều máy chủ (Together, round-robin + observatory); mux theo từng máy chủ; chia sẻ link/QR; đo lại độ trễ toàn bộ; nút sắp xếp mặc định.
- **Kết nối**: nút tròn lớn, trạng thái off/connecting/on/recovering/stopping, đồng hồ phiên, đang dùng/máy chủ. Watch loop 1s/5s (stall 9s; pauses 0, 8s, 15s, 30s, 1m, 2m; `reachable` 2 lần 8s; khôi phục thì restart core cùng fd; `autoRecover` bật/tắt).
- **Cấu hình Xray** sinh đúng như `windows/internal/neko/config.go`: tun `xray0` MTU 1500, LAN mixed `0.0.0.0:10808`, DNS `dns-out`, rule direct cho app trong DirectApps, `dns` UseIPv4/serveStale, policy connIdle/bufferSize (boost/keepAlive), stats, fragment/finalmask (tcp split, `tlshello`/`1-3`), Spoof SNI `decoy222` (domain preset `www.speedtest.net` TTL 1), Reality `mldsa65Verify`, xhttp `extra`, gRPC, WS heartbeat, sockopt keepalive.
- **Cài đặt**: DNS từ xa, tự khôi phục, giữ kết nối, tăng tốc, phân mảnh TLS, Spoof SNI tự động, chia sẻ LAN, danh sách ứng dụng đi trực tiếp (chọn từ app đã cài), tự kết nối khi mở app, âm thanh 8-bit, độ phủ nền, ảnh nền (thư viện/URL), URL kiểm tra.
- **Tài khoản** trên cổng Neko (`https://you.nekovpn.org`): đăng nhập (kể cả OTP), đồng bộ gói/máy chủ, avatar, đăng xuất, tự động đồng bộ khi mở app (quá 10 phút) và định kỳ 30 phút, đổi mật khẩu/email, đơn hàng.
- **Gói & đơn hàng**: danh sách gói, dung lượng hết hạn, gia hạn/nâng cấp, chi tiết đơn, sao chép link thanh toán/QR, tự làm mới khi đơn đang chờ.
- **Nhật ký**: 2000 dòng thường + 400 lỗi, phân nhóm 12 nguyên nhân lỗi kèm cách xử lý (`log.js`), file `errors.log`, lưu log ra bộ nhớ máy, chia sẻ log, xoá log.
- **Cập nhật**: kiểm tra GitHub Releases lúc mở app và mỗi 6 giờ (lỗi thì 10 phút), chọn asset theo ABI (`-arm64-v8a.apk` / `-armeabi-v7a.apk`), kiểm SHA-256 từ `digest`, tải có tiến độ, mở trình cài đặt APK; nhắc lại sau 24 giờ nếu hoãn.
- **Hướng dẫn**: tour 16 bước trong app, lưu trạng thái đã xem.
- **Giao diện**: font VT323, logo Neko, top bar + hai chip Máy chủ/Cài đặt + nút `?`, thẻ màu giấy, toast viền vàng 4 giây, avatar mèo pixel, âm thanh 8-bit tổng hợp (tap/select/open/close/test/connect/disconnect/success/error/delete/toggle_on/toggle_off/scroll/talk/swipe).

## Cài đặt

Tải APK ở mục **Releases** (hoặc file trong thư mục này):

- `VFast-2.0.0-arm64-v8a.apk` cho điện thoại Android 64-bit (gần như mọi máy hiện nay).
- `VFast-2.0.0-armeabi-v7a.apk` cho máy 32-bit.

Kiểm tra SHA-256 với `SHA256SUMS.txt` trước khi cài:

```text
BCCDED5DB8F2FD17FBA11EE0D621BB8E77040EC4321AD8C92FA6F069662463B8  VFast-2.0.0-arm64-v8a.apk
A53EE60AAA4C51A68BD99123ADB7C4880EA0FF05886896129CA0C206B6DB10D4  VFast-2.0.0-armeabi-v7a.apk
```

Cài đặt: cho phép cài từ nguồn không rõ → mở VFast → **Máy chủ → Thêm** dán link hoặc đăng nhập tài khoản ở **Cài đặt → Tài khoản** → chọn máy chủ → bấm nút tròn → đồng ý hộp thoại VPN → kiểm tra IP tại `https://ifconfig.me` (link subscription của panel `vpn.vuongvin.dpdns.org` có dạng `https://vpn.vuongvin.dpdns.org/s/<token>`).

## Build từ nguồn

Yêu cầu:

- JDK 17 trở lên (đã build với JDK 21).
- Android SDK: platform `android-35`, build-tools `35.0.0`, NDK `30.0.16248370` (chỉ cần khi build lại core).
- Gradle 8.9.
- Go 1.27+ (chỉ cần khi build lại core).

```bash
export ANDROID_HOME=/path/to/android-sdk
export JAVA_HOME=/path/to/jdk
gradle assembleRelease
```

APK nằm ở `app/build/outputs/apk/release/`: `app-arm64-v8a-release.apk`, `app-armeabi-v7a-release.apk` (splits theo ABI, `minSdk 24`, `targetSdk 35`).

Ký release: keystore tại `keystore/vfast.jks` (không commit), mật khẩu lấy từ `VFAST_STORE_PASS` / `VFAST_KEY_PASS` (mặc định của kho local là `vfast2026`). Không có keystore thì build dùng debug key.

### Core (`app/libs/libv2ray.aar`)

- Bản `2.0.0` dùng core tự build từ `neko_src/core/libv2ray` + Xray-core `v26.12.22` (bản vá Neko, gồm `tun` fd, `finalmask`, `spoof`/`spoofMethod`/`spoofTTL`, `mldsa65Verify`, `QueryAllOutboundTrafficStats`, `measureConnectDelay`, `reachable`, `measureDelay`), gộp `jni/arm64-v8a/libgojni.so` và `jni/armeabi-v7a/libgojni.so` cùng `assets/geoip.dat`, `assets/geosite.dat`.
- Script build: `neko_src/scripts/build-core.sh` (dùng `TARGETS="android/arm64 android/arm"`); xem hướng dẫn trong kho `neko_v2ray`.
- Core này **không có `Replace`**: khi đổi máy chủ/cài đặt, app dừng loop rồi `startLoop` lại cùng fd tun; `serversConfig` được dùng khi chỉ thay danh sách máy chủ.
- `QueryAllOutboundTrafficStats()` trả phần chênh lệch và reset bộ đếm mỗi lần gọi → `AppState` tự cộng dồn từng lần poll.

## Cấu trúc mã

| File | Vai trò |
| --- | --- |
| `NekoModel.kt` | Hằng số, Server, Settings, Subscription, Avatar, đơn hàng; khớp `neko.go` |
| `NekoLink.kt` | Parse/share link `vless/vmess/trojan/ss`, QR, subscription, địa chỉ |
| `NekoConfig.kt` | Sinh cấu hình Xray (`tunnelConfig`, `serversConfig`, `proxyConfig`), Spoof SNI, finalmask |
| `NekoStore.kt` | `data.json`, tải subscription, đọc usage, HTTP (`NekoHttp`) |
| `NekoPortal.kt` | Cổng tài khoản `you.nekovpn.org` (`/api/app/...`) |
| `NekoAccount.kt` | `NekoSeal` (AES-GCM qua Android Keystore), trạng thái/vòng đồng bộ tài khoản |
| `NekoUpdate.kt` | Kiểm/tải cập nhật APK từ GitHub Releases |
| `NekoLog.kt` | Log ring buffer, nhóm lỗi 12 nguyên nhân, đọc `logcat -s GoLog`, xuất log |
| `NekoEngine.kt` | Cầu nối `CoreController` (`startLoop`/`stopLoop`/`measureConnectDelay`/`reachable`/`delay`) |
| `VFastService.kt` | `VpnService`: dựng tun, foreground service, mở/đóng tun |
| `AppState.kt` | Toàn bộ trạng thái app + luồng kết nối/watch/stall/apply, tài khoản, đơn hàng, đo trễ, cài đặt |
| `NekoTheme.kt`, `NekoUi.kt` | Màu light/dark như `style.css`, font VT323, các control dùng chung |
| `NekoHome.kt` | Màn Máy chủ: nút kết nối, thẻ máy chủ, đo trễ, tìm kiếm, công cụ |
| `NekoDialogs.kt` | Toàn bộ hộp thoại (thêm/sửa/xoá, đăng nhập, avatar, gói, cập nhật, hướng dẫn…) |
| `NekoSettings.kt` | Màn Cài đặt + khu tài khoản |
| `NekoOrders.kt` | Gói/đơn hàng, chi tiết đơn |
| `NekoLogScreen.kt` | Màn Nhật ký: nhóm lỗi, dòng log, lưu/chia sẻ/xoá |
| `NekoGuide.kt` | Tour 16 bước |
| `NekoAvatar.kt` | Avatar mèo pixel (`NekoCat`) |
| `NekoSound.kt` | Tổng hợp âm 8-bit bằng `AudioTrack` |
| `NekoActions.kt` | `runAttempt`/`runTask`, sao chép clipboard, thông báo lỗi |
| `VFastApp.kt`, `BootReceiver.kt` | Khởi động app; tự kết nối sau reboot khi bật tuỳ chọn |
| `MainActivity.kt` | Cửa sổ Compose, ảnh nền + veil, consent VPN, thông báo, lifecycle, toast, dialog host |

## Khác biệt nền tảng so với Neko v2ray (Windows)

| Windows | Android (VFast) |
| --- | --- |
| Wintun adapter + engine Go tự viết | `VpnService` + tun fd truyền cho Xray (`xray.tun.fd`); MTU 1500, route `0.0.0.0/0` + `::/0`, DNS `1.1.1.1` (hoặc remoteDNS nếu là IP), `setMetered(false)` |
| WebView2 + HTML/CSS/JS | Jetpack Compose port lại đúng bố cục/màu/chữ/hành vi; font VT323, logo Neko giữ nguyên |
| DirectApps theo tên tiến trình (`process` rule) | Gói app (`addDisallowedApplication` khi dựng tun) + vẫn giữ rule `process` trong config cho tương thích |
| `Replace` core trong engine | Core không có `Replace`: dừng loop rồi start lại cùng fd (`apply` đổi TunnelKey thì đóng/mở tun mới) |
| Log engine qua kênh trong tiến trình | `logcat` tag `GoLog` (đọc mỗi tick) + callback trạng thái core |
| Cập nhật bằng `update.exe` (đổi file chạy) | Tải APK, kiểm SHA-256, mở trình cài đặt qua FileProvider; xin quyền `REQUEST_INSTALL_PACKAGES` |
| Âm thanh file WAV | Tổng hợp square wave 8-bit bằng `AudioTrack` theo cùng tên sự kiện |
| "Mở cùng Windows" (Registry) | Bật/tắt `BootReceiver`; chỉ tự kết nối khi có server chọn và đã cấp quyền VPN |
| Ảnh nền lưu file cạnh app | Ảnh nền lưu trong bộ nhớ app (hoặc URL), ảnh chọn từ thư viện |
| Mật khẩu/token trong DPAPI | Token tài khoản mã hoá AES-GCM bằng Android Keystore (`NekoSeal`), không lưu plaintext, không log |
| Lưu log/ảnh chọn thư mục | Lưu vào Downloads qua MediaStore (Android 10+) hoặc thư mục Downloads của app (Android 7–9), tên file cùng dạng |

## Đã kiểm chứng

- Build release bằng Gradle 8.9 + JDK 21, `apksigner verify` đạt (v2 scheme, chứng thư `CN=VFast…`), `aapt2 dump badging`: `com.vfast.app`, versionCode 5, versionName `2.0.0`, minSdk 24, targetSdk 35.
- APK chứa đúng `lib/<abi>/libgojni.so` (40.349.408 B arm64, 39.098.992 B armv7) và `assets/geoip.dat`, `assets/geosite.dat`.
- Cấu hình sinh bởi `NekoConfig` (chạy trên JVM với đúng mã Kotlin, link VLESS+WS+TLS thật của `vpn.vuongvin.dpdns.org`): `single`, `together` (2 máy chủ), `lan` + DirectApps + fragment, `servers`, `proxy` (mux) đều qua `xray.exe run -test` phiên bản 26.12.31.
- Chạy thật cấu hình `NekoConfig` (bỏ tun inbound, thêm SOCKS local) qua proxy `vuongvin`: `ifconfig.me` trả `180.93.196.152`, `cloudflare.com` 200, `generate_204` 204.
- Các nhánh lỗi `NekoConfigException` (insecure, plugin, transport) được kích hoạt đúng.

Chưa kiểm chứng được trên thiết bị Android thật (không có thiết bị/emulator trong môi trường build): runtime của tun fd + core arm64/armv7, đọc `logcat GoLog`, foreground service từ `BootReceiver` trên Android 14/15, và quyền cài đặt APK. Đây là phần cần thử trên máy thật.

## Giấy phép

- Mã ứng dụng và phần port từ Neko: **GNU GPL-3.0-or-later** — xem `LICENSE`. Dựa trên mã nguồn **Neko v2ray** của KevinSamaVn (`https://github.com/KevinSamaVn/neko_v2ray`), bản quyền thuộc tác giả gốc.
- Xray-core và libv2ray: MPL-2.0 (`licenses/xray-core-MPL-2.0.txt`).
- Font VT323: SIL OFL 1.1 (`licenses/VT323-OFL.txt`); icon pixel: MIT (`licenses/pixelarticons-MIT.txt`).

Mã nguồn tương ứng (kể cả các bản vá core trong `neko_src/core/libv2ray`) nằm ở kho này và kho `neko_v2ray`; APK phát hành kèm mã nguồn công khai theo GPL-3.0.
