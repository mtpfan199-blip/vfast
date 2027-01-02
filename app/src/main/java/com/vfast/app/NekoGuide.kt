package com.vfast.app

/** One step of Neko's guide (ui/tour.js): the same words, shown as a card on a phone. */
data class GuidePart(val id: String, val title: String, val text: String, val where: String = "home")

object Guide {
    val parts: List<GuidePart> = listOf(
        GuidePart("welcome", "Chào mừng tân thủ!", "Neko sẽ dẫn bạn đi một vòng app Neko v2ray nè! Bấm vào bất kỳ đâu để xem bước tiếp theo nhé :3"),
        GuidePart("add", "Thêm gói VPN", "Sao chép Link máy chủ hoặc Link đăng ký, bấm nút này rồi dán vào là xong nha~"),
        GuidePart("groups", "Các gói của bạn", "Mỗi gói đăng ký có một nút riêng. Bấm vào để chỉ xem máy chủ của gói đó."),
        GuidePart("usage", "Dung lượng và hạn dùng", "Xem đã dùng bao nhiêu dung lượng và còn bao nhiêu ngày. Nhớ gia hạn sớm để không bị rớt mạng nha~"),
        GuidePart("server", "Chọn máy chủ", "Bấm vào máy chủ bạn muốn dùng. Số ms là thời gian phản hồi, càng nhỏ thì càng nhanh."),
        GuidePart("more", "Chép link, sửa, xoá", "Bấm dấu ⋮ để sao chép link, sửa cấu hình hoặc xoá máy chủ. Cẩn thận nút xoá nha!"),
        GuidePart("measure", "Đo tất cả", "Đo độ trễ của mọi máy chủ đang hiện trong danh sách, để biết máy nào nhanh nhất."),
        GuidePart("address", "Thay Đổi Address", "Đổi address cho nhiều cấu hình cùng lúc: chọn cấu hình, nhập address mới rồi bấm xác nhận là xong!"),
        GuidePart("connect", "Kết nối thôi!", "Bấm vào đây để bật VPN cho cả máy. Bấm lần nữa để ngắt. Đóng cửa sổ thì VPN vẫn chạy ở thanh thông báo nha."),
        GuidePart("speed", "Tốc độ mạng", "Kết nối thành công rồi! Tốc độ tải xuống và tải lên hiện ở đây, cập nhật mỗi giây."),
        GuidePart("settings", "Cài đặt", "Các tính năng khác nằm hết trong này. Để Neko mở ra cho bạn xem nha!", "settings"),
        GuidePart("together", "Gộp tốc độ", "Dùng nhiều máy chủ cùng lúc để tải nhiều luồng nhanh hơn. Vào ngân hàng thì nhớ tắt nha!", "settings"),
        GuidePart("subs", "Gói đăng ký", "Cập nhật máy chủ mới hoặc xoá gói cũ ở đây.", "settings"),
        GuidePart("look", "Giao diện và âm thanh", "Thấy Neko ồn quá hả? Tắt âm thanh ở đây nè. Hình nền cũng đổi ở đây luôn~", "settings"),
        GuidePart("site", "Trang web Neko", "Chưa có gói? Vào đây mua gói, sao chép Link máy chủ rồi quay lại dán vào app nha.", "settings"),
        GuidePart("help", "Xem lại hướng dẫn", "Quên thì bấm nút ? này, Neko dẫn bạn đi lại từ đầu nha. Chúc bạn lướt mạng vui vẻ!", "settings"),
    )

    private val byId = parts.associateBy { it.id }
    val main: List<String> = parts.map { it.id }
    val servers: List<String> = listOf("groups", "usage", "server", "more", "measure", "address", "connect")

    private fun live(): Boolean {
        val s = AppState.state.value.status
        return s == Neko.STATUS_ON || s == Neko.STATUS_RECOVERING
    }

    /** The guide "?" asks for: main tour, plus the speed part when a tunnel is up. */
    fun startMain() {
        val steps = main.filter { it != "speed" || live() }
        val seen = AppState.state.value.settings.tour
        val remember = buildList {
            add("main")
            if (AppState.state.value.servers.isNotEmpty()) add("servers")
            if (live()) add("connected")
        }
        open(steps, remember)
    }

    /** The part shown by itself the first time a condition is met, or null when all were seen. */
    fun due(): Pair<List<String>, List<String>>? {
        if (AppState.view.value != "home") return null
        val s = AppState.state.value
        val seen = s.settings.tour
        if ("main" !in seen) return main.filter { it != "speed" || live() } to listOf("main")
        if ("servers" !in seen && s.servers.isNotEmpty()) return servers to listOf("servers")
        if ("connected" !in seen && s.status == Neko.STATUS_ON) return listOf("speed") to listOf("connected")
        return null
    }

    fun open(steps: List<String>, remember: List<String>) {
        if (steps.isEmpty()) return
        AppState.play("open")
        AppState.openDialog(Dlg.Guide(steps = steps, index = 0, before = AppState.view.value, remember = remember))
    }

    fun part(id: String): GuidePart = byId[id] ?: parts.first()
}
