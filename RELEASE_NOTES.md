# Mi Tool v1.0.74 — Thiết kế lại giao diện phong cách Apple iOS & Tối ưu ổn định

- **Giao diện phong cách Apple iOS (Sáng & Tối OLED)**:
  - Áp dụng bảng màu hệ thống iOS chuẩn: nền sáng `#F2F2F7` + thẻ trắng tinh tế không viền dày (`#FFFFFF`), nền tối OLED `#000000` + thẻ `#1C1C1E`, màu nhấn **iOS System Blue** (`#007AFF` / `#0A84FF`) và thẻ thiết bị tông xanh đêm hiện đại.
  - Chuẩn hóa lại bottom sheet (`bg_bottom_sheet`, `bg_card_rounded`, `bg_nested_tile`), thanh tìm kiếm không viền, chip lọc bo tròn và typography Large Title phong cách iOS.
- **Bố trí tính năng hợp lý & dễ nhận diện hơn**:
  - **Trang Tổng quan**: Thêm lối tắt trực tiếp **Báo sạc & giọng nói** ngay trong lưới **Thao tác nhanh 3×2** với màu icon phân biệt rõ cho từng tính năng; chuyển nút **Tất cả tiện ích** thành liên kết gọn bên phải tiêu đề mục; đồng bộ huy hiệu icon bo góc iOS cho thẻ Pin và RAM.
  - **Tab Tiện ích**: Hiển thị huy hiệu icon bo vuông (iOS Settings squircle) có màu sắc riêng cho từng tiện ích giúp nhìn lướt nhận diện ngay.
- **Tối ưu độ ổn định & vòng đời UI**:
  - Bổ sung kiểm tra null an toàn khi chọn nhạc chuông hệ thống (`RingtoneManager.getRingtone`), khi mở lối tắt widget/tìm kiếm trước lúc tab khởi tạo, khi cập nhật thông số phần cứng ở `DeviceOverview`, và kiểm tra `isAttachedToWindow()` trong các callback bất đồng bộ của `GameThermalUi`.
  - Đồng bộ màu cảnh báo nhiệt độ sang màu cam cảnh báo (`neon_yellow`) thay vì màu nhấn chính.

Tải **Mi-Tool-v1.0.74-Release.apk** sau khi quy trình Build and Release APK trên GitHub Actions hoàn tất.
