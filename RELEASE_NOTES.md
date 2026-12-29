# Mi Tool v1.0.73 — Chọn kênh âm lượng thông báo sạc (Media / Nhạc chuông / Báo thức)

- Thêm tùy chọn **Kênh âm lượng** trong bảng **Cảnh báo pin và sạc** (mục *Âm báo theo sự kiện*), cho phép chọn:
  - **Phương tiện (Media)** (`STREAM_MUSIC` / `USAGE_MEDIA`, mặc định)
  - **Nhạc chuông** (`STREAM_RING` / `USAGE_NOTIFICATION_RINGTONE`)
  - **Báo thức** (`STREAM_ALARM` / `USAGE_ALARM`)
- Áp dụng đồng bộ và tức thì cho cả **thông báo giọng nói (TTS)** lẫn **chuông báo sạc** mà không cần khởi động lại ứng dụng.
- Kiểm tra và cảnh báo âm lượng bằng 0 đúng theo kênh đang chọn.
- Giữ nguyên toàn bộ thiết kế giao diện mới và các cải tiến từ **v1.0.66–v1.0.72** (tìm kiếm nhanh, bộ lọc nhóm tiện ích, màn hình Tổng quan / Pin / Tiện ích / Cập nhật mới).
- Bổ sung unit test cho ánh xạ kênh âm lượng (`AudioModePolicy`); kiểm tra unit test, lint và build Release APK tự động qua GitHub Actions.

Tải **Mi-Tool-v1.0.73-Release.apk** sau khi quy trình Build and Release APK trên GitHub Actions hoàn tất.
