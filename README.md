# VFast

Ứng dụng VPN/proxy Android gọn nhẹ cho link `vless://`, `vmess://`, `trojan://`, `ss://`. Viết bằng Kotlin + Jetpack Compose, chạy Xray-core qua `libv2ray` (AndroidLibXrayLite), dùng `VpnService` của Android, không cần root.

## Tính năng

- Dán link từ bộ nhớ tạm hoặc nhập tay.
- Nhập **link đăng ký https://** (subscription): tải danh sách máy chủ, tự giải mã base64, lưu nguồn, tự làm mới sau 12 giờ, có nút **Cập nhật** thủ công.
- Hỗ trợ VLESS, VMess, Trojan, Shadowsocks.
- Transport: TCP, WebSocket, httpupgrade, gRPC, h2, kcp.
- TLS/Reality: SNI, ALPN, fingerprint, flow.
- Bật/tắt VPN một chạm, thông báo trạng thái, đồng hồ phiên, nhật ký realtime.
- **Tự động**: bật **Tự kết nối khi dùng 4G** (đo TCP tới từng máy chủ, chọn cái nhanh nhất) và **Tắt khi có Wi-Fi**; chạy nền bằng foreground service và tự khởi động lại sau reboot.
- **Chia sẻ LAN**: bật SOCKS5 `0.0.0.0:10808` để thiết bị khác cùng Wi-Fi dùng chung tunnel (app hiển thị IP LAN + cổng).
- Tự kết nối lại: sau khi kết nối, app đo lại tunnel mỗi 20 giây qua Xray; hai lần lỗi liên tiếp thì tự dựng lại tunnel (giống cơ chế ConnectionGuard của Neko).
- DNS đi qua tunnel: query cổng 53 từ tun được chuyển vào module DNS của Xray (`dns-out`), resolv bằng DoH `cloudflare-dns.com` qua proxy, fallback TCP `1.1.1.1`; IP nội bộ (LAN, loopback) đi trực tiếp.
- IPv6 được đưa vào tunnel (`fc00::10:1:0:1/126`, route `::/0`) để mạng có IPv6 không rò rỉ ra ngoài.
- WebSocket luôn dùng ALPN `http/1.1` (không đẩy `h2` vào WS làm handshake hỏng).
- Giao diện tối nền nâu than, accent cam đất; không quảng cáo, không analytics, không gọi server lạ.

## Cài đặt

Tải APK ở mục **Releases**:

- `VFast-1.2.0-arm64-v8a.apk` cho hầu hết điện thoại Android hiện nay.
- `VFast-1.2.0-armeabi-v7a.apk` cho máy 32-bit.

Kiểm tra SHA-256 trong `SHA256SUMS.txt` trước khi cài.

1. Cài APK, cho phép cài từ nguồn không rõ.
2. Mở VFast, dán link máy chủ hoặc link đăng ký `https://...` vào ô **THÊM LINK**, bấm **Thêm**. Link đăng ký của panel có dạng `https://vpn.vuongvin.dpdns.org/s/<token>` (lấy bằng nút **Sao chép URL đăng ký** trong panel); các đường dẫn cũ `/vuongvin.txt` hoặc trùng path WebSocket trả 404.
3. Chọn máy chủ, bấm **KẾT NỐI**, đồng ý hộp thoại VPN.
4. Kiểm tra IP tại `https://ifconfig.me`.

## Build từ nguồn

Yêu cầu:

- JDK 17 trở lên.
- Android SDK: platform `android-35`, build-tools `35.0.0`.
- Gradle 8.9 (hoặc dùng wrapper nếu tạo).

`app/libs/libv2ray.aar` lấy từ [2dust/AndroidLibXrayLite](https://github.com/2dust/AndroidLibXrayLite/releases) bản `v26.12.31`.

```bash
export ANDROID_HOME=/path/to/android-sdk
export JAVA_HOME=/path/to/jdk
gradle assembleRelease
```

APK nằm ở `app/build/outputs/apk/release/`.

Ký release: đặt keystore tại `keystore/vfast.jks` (không commit), đặt biến môi trường `VFAST_STORE_PASS`, `VFAST_KEY_PASS`. Không có keystore thì build dùng debug key.

## Cấu trúc mã

| File | Vai trò |
| --- | --- |
| `Profile.kt` | Model cấu hình, parser link, lưu trữ SharedPreferences |
| `XrayConfig.kt` | Sinh JSON cấu hình Xray (tun inbound, outbound protocol) |
| `VFastService.kt` | VpnService, dựng tun, chạy CoreController, thông báo |
| `AppState.kt` | Trạng thái, log, thời gian kết nối |
| `MainActivity.kt` | Giao diện Compose |

## Ghi chú kỹ thuật

- `libv2ray` 26.12.31 dùng cấu hình outbound dạng flat (`address`, `port`, `id` nằm trực tiếp trong `settings`), không dùng `vnext`.
- `app/libs/libv2ray.aar` chứa `.so` cho arm64-v8a, armeabi-v7a, x86, x86_64; bản build hiện tại tách APK theo ABI.
- `tun` inbound được cấu hình theo đúng mẫu của v2rayNG (`name: xray0`, `MTU: 1500`, `userLevel: 8`); `CoreController.startLoop(config, fd.fd)` nhận fd qua biến môi trường `xray.tun.fd`.
- DNS của tun phải có rule `inboundTag: ["tun"], port: "53" -> dns-out` đứng trước rule private IP; thiếu rule này query DNS bị đẩy ra ngoài tunnel và app "kết nối" nhưng không mở được mạng.
- Watchdog đo tunnel mỗi 20 giây; hai lần lỗi liên tiếp thì dựng lại core.

## Giấy phép

Mã ứng dụng: dùng tự do cho mục đích cá nhân. `libv2ray`/Xray-core theo giấy phép MPL-2.0 (xem tài liệu AndroidLibXrayLite và XTLS/Xray-core).
