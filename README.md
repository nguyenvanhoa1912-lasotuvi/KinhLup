# Kính Lúp – App Android dùng offline

App dùng camera điện thoại làm kính lúp. Không cần Internet, không quảng cáo, không thu thập dữ liệu.

## Tính năng
| Chức năng | Cách dùng |
|---|---|
| Phóng to | Kéo thanh **Zoom**, dùng 2 ngón tay, hoặc bấm nút âm lượng +/- |
| Lấy nét | Chạm 1 lần vào vùng cần đọc |
| Đèn pin | Nút **🔦 Đèn** để soi chỗ tối |
| Độ sáng | Thanh **☀ Sáng** để chỉnh phơi sáng |
| Dừng hình | Nút **⏸ Dừng hình**: chụp khung hình hiện tại, sau đó phóng to thêm tới 10 lần, kéo để xem, chạm 2 lần để zoom nhanh. Nút Back để quay lại |
| Bộ lọc | Nút **🎨 Bộ lọc** đổi lần lượt: Bình thường → Tương phản cao → Đen trắng → Âm bản → Chữ vàng nền đen → Chữ xanh nền đen. Nhấn giữ để về Bình thường |
| Lưu ảnh | Nút **💾 Lưu ảnh**: lưu vào Thư viện ảnh, thư mục `Pictures/KinhLup` |
| Soi gương | Nút **🪞 Soi gương**: dùng camera trước |
| Toàn màn hình | Chạm 2 lần vào màn hình để ẩn/hiện bảng điều khiển |

Màn hình luôn sáng khi đang dùng app. App nhớ mức zoom và bộ lọc lần trước.

## Build APK bằng GitHub Actions
1. Tạo repo mới trên GitHub, ví dụ `KinhLup`.
2. Tải toàn bộ nội dung thư mục này lên repo, kể cả thư mục `.github`, vào nhánh `main`.
3. Vào tab **Actions** và chờ workflow **Build APK Kinh Lup** chạy xong (khoảng 3–5 phút).
4. Vào mục **Releases** của repo, tải file `KinhLup.apk` trực tiếp trên điện thoại.
5. Cài đặt APK; nếu máy hỏi thì cho phép "Cài ứng dụng không rõ nguồn gốc".

Yêu cầu: Android 8.0 trở lên.
