# SPEC ngắn — Thu hồi kích hoạt QLHS1 qua Supabase (05/12/2026)
Trạng thái: CHƯA COMMIT, chỉ làm ở máy local (`qlhs-sb-status-fix/`), chờ user nói "Commit" mới đẩy 1 lượt cùng mục 1–3.

## Vấn đề
Khóa QLHS1 hiện chỉ xác thực offline (Ed25519 + mã máy + hạn). Cấp khóa mới cho máy mới không làm khóa cũ hết hiệu lực; máy cũ vẫn dùng được. Không có cách nào thu hồi từ xa.

## Mục tiêu
Tác giả (Bùi Tiên Sinh) thu hồi được 1 khóa đã cấp theo **serial** của nó, để máy cũ chuyển sang chế độ chỉ xem khi máy đó có mạng. Dữ liệu hồ sơ trên máy cũ KHÔNG bị xóa.

## Không làm
- Không đổi định dạng khóa, không đổi cặp khóa, không sửa Keygen (serial đã có trong lịch sử Keygen + file CSV xuất ra: cột `serial`).
- Không xóa dữ liệu hồ sơ, không chặn mở app khi offline / lỗi mạng.
- Không chặn đồng bộ bằng cách khác; push/pull đã bị chặn sẵn khi chưa kích hoạt.

## Thiết kế
1. Bảng mới `public.license_revoked` (file `license-revoked.sql`, chạy 1 lần trong Supabase Dashboard > SQL Editor):
   - `serial bigint primary key` — serial trong khóa QLHS1 (u32, lấy trong Keygen > Lịch sử đã cấp).
   - `revoked_at timestamptz default now()`, `reason text`, `machine_code text` (ghi chú, không dùng để kiểm tra).
   - RLS bật. Policy SELECT cho `anon, authenticated` (ai cũng đọc được danh sách serial đã thu hồi — serial không phải bí mật, nó nằm trong khóa). KHÔNG có policy INSERT/UPDATE/DELETE cho anon/authenticated, nên chỉ tác giả mới ghi được bằng SQL Editor (role postgres/service_role).
   - Thu hồi: `insert into public.license_revoked (serial, reason) values (<serial>, 'Khách đổi máy');`
   - Gỡ thu hồi (nếu nhầm): `delete from public.license_revoked where serial = <serial>;`
2. App (`www/index.html`, chỉ sửa phần license + Supabase đã có):
   - `licenseCheckRevoked(serial)`: dùng `sbInit()` (anon key có sẵn trong app) tra `license_revoked` theo serial, timeout 8 giây (`sbWithTimeout`).
     - Trả về `true` chỉ khi truy vấn thành công và có đúng dòng serial đó.
     - Mọi trường hợp còn lại — chưa cấu hình Supabase, chưa nạp được supabase-js, không có mạng, timeout, lỗi truy vấn, không có serial — trả về `false` (fail-open: giữ nguyên kích hoạt).
   - `licenseBootCheck()`: sau khi `licenseRefreshState()`, nếu đang kích hoạt thì kiểm tra thu hồi. Nếu bị thu hồi thì xóa trạng thái kích hoạt đã lưu (`saveLicenseState(null)`), chuyển sang chỉ xem, hiện màn hình kích hoạt với lý do `revoked`. Vì trạng thái đã xóa nên lần mở sau — kể cả offline — vẫn ở chế độ chỉ xem.
   - `licenseActivate()`: sau khi xác thực offline OK, kiểm tra thu hồi trước khi lưu. Bị thu hồi thì trả lỗi, không lưu khóa. Lỗi mạng lúc kích hoạt thì fail-open (cho kích hoạt, vì khách kích hoạt lần đầu có thể đang offline; lần mở app sau có mạng sẽ bị thu hồi).
   - Màn hình kích hoạt thêm lý do `revoked`: "Mã kích hoạt trên máy này đã bị thu hồi. Liên hệ tác giả để cấp mã mới cho máy khác."

## Giới hạn đã biết (nói rõ với user, không giấu)
- Máy cũ phải mở app **có mạng 1 lần** thì mới bị thu hồi. Máy cũ tắt mạng vĩnh viễn thì vẫn dùng được — đây là giới hạn của mọi kiểm tra online với app offline-first, không có cách nào chặn được nếu máy không bao giờ lên mạng.
- Kẻ cố tình có thể chặn truy vấn Supabase, nhưng đó là ngoài phạm vi: mục đích là thu hồi với khách bình thường đổi máy, không phải chống phá có chủ đích.

## Kiểm tra (trước khi commit)
- Harness `qlhs-revoke-test.js` (file test ở máy, không đưa vào app): khóa test tự ký, 4 trường hợp — bị thu hồi thì khóa lại + xóa trạng thái, không bị thu hồi thì giữ nguyên, lỗi mạng/timeout thì giữ nguyên (fail-open), nhập lại khóa đã thu hồi khi có mạng thì bị chặn.
- `node --check` cú pháp JS sau khi sửa.

## 1.5.2 — kiểm tra thu hồi chạy nền (05/12/2026)
`licenseBootCheck()` trước đây `await licenseCheckRevoked()` ngay lúc mở app nên mạng chậm là màn hình trắng tới 8 giây mới hiện giao diện. Từ 1.5.2 kiểm tra này chạy nền (`.then(...)` không await): app mở lên ngay, có kết quả thu hồi thì khóa lại lúc đó. Test `qlhs-revoke-test.js` vẫn 16/16 PASS (test 3 chờ 50ms cho kiểm tra nền xong).
