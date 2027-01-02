VFast for Windows 2.0.0 (x64)
=============================

VFast for Windows la ban Windows cua VFast, dung chung engine Xray-core + Wintun voi
Neko v2ray, nhung da bo hoan toan phan tai khoan cua Neko:

  - khong dang nhap / dang xuat, khong goi you.nekovpn.org
  - khong don hang, khong avatar, khong dong bo tai khoan
  - khong tu kiem tra cap nhat qua GitHub cua Neko
  - khong mo nekovpn.org

Moi tinh nang proxy con lai giu nguyen nhu Neko: them may chu bang link vless / vmess /
trojan / ss, them link dang ky, GOP nhieu may chu, do toc do, Mux auto, Spoof SNI,
Fragment, chia se LAN, khop ung dung, tu noi lai, khoi dong cung Windows, log va xuat log,
giao dien pixel + am thanh 8-bit, khuay he thong, huong dan tung buoc.

Yeu cau
-------
  - Windows 10 hoac Windows 11, 64-bit (x64).
  - Quyen administrator: ung dung can quyen nay de tao Wintun adapter va cau hinh route.
  - Microsoft Edge WebView2 Runtime (Windows 11 co san; Windows 10 co the phai cai them).
    Neu thieu, app se hien hop thoai mo trang tai cua Microsoft va thoat.
  - Giu file wintun.dll nam canh VFast.exe. Thieu file nay, VPN khong bat duoc.
  - WinDivert64.sys da duoc nhung trong VFast.exe (dung cho Spoof SNI/Fragment), khong
    can file rieng.

Cach dung
---------
  1. Giai nen ca thu muc nay ra mot cho co quyen ghi, vi du D:\VFast.
  2. Chuot phai VFast.exe > Run as administrator (hoac bam doi va chap nhan UAC).
  3. Bam "Them may chu", dan link vless/vmess/trojan/ss hoac link dang ky, roi bam OK.
  4. Chon may chu trong danh sach, bam "Ket noi".
  5. Dong cua so se thu nho xuong khuay he thong va VPN van chay. Thoat han bang menu
     khuay > Thoat.

Du lieu
-------
  - Cau hinh va danh sach may chu: %APPDATA%\VFast for Windows\vfast.json
  - Cache WebView2: %LOCALAPPDATA%\VFast for Windows\WebView2
  - Xoa ca hai thu muc tren de dat lai tu dau.

Mang
----
  Ung dung khong gui du lieu nao toi Neko. Ket noi mang chi phat sinh khi:
  - Xray ket noi toi may chu trong link ban dan vao;
  - app tai link dang ky ban tu nhap;
  - app do test URL (mac dinh https://www.gstatic.com/generate_204) khi do toc do;
  - may thieu WebView2 va ban bam OK de mo trang tai cua Microsoft.

Giay phep va ghi cong
---------------------
  VFast ke thua Neko v2ray (Tnvan & Opus) va Xray-core. Ma nguon day du:
  https://github.com/mtpfan199-blip/vfast

  - VFast: GPL-3.0 (xem licenses/VFast-GPL-3.0.txt)
  - Neko v2ray Windows: MPL-2.0 (licenses/Neko-v2ray-MPL-2.0.txt)
  - Neko v2ray (repo goc): GPL-3.0 (licenses/Neko-v2ray-GPL-3.0.txt)
  - Xray-core: MPL-2.0 (licenses/Xray-core-MPL-2.0.txt)
  - WinDivert: LGPL-3.0 / GPL-2.0 (licenses/WinDivert.txt)
  - Wintun: xem licenses/Wintun.txt
  - go-webview2: MIT (licenses/go-webview2-MIT.txt)
  - systray: Apache-2.0 (licenses/systray-Apache-2.0.txt)
  - Font VT323: OFL (licenses/VT323-OFL.txt)
  - Pixel icons: MIT (licenses/pixelarticons-MIT.txt)

  Thanh phan: Husky (Spoof SNI), Tnvan & Opus (Neko v2ray), carlelieser (Hotspot),
  2dust (Xray core), 40hara (pixel cat), Vafland (pixel icons).
