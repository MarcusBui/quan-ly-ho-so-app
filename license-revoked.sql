-- Thu hồi kích hoạt QLHS1 theo serial — chạy 1 lần trong
-- Supabase Dashboard > SQL Editor > New query > Run.
-- Project: moxmgcqjtxfcapnlxaac (cùng project app Quản lý Hồ sơ đang dùng).
--
-- Serial lấy ở đâu: app Keygen trên điện thoại > hồ sơ "Quản lý Hồ sơ" >
-- Lịch sử đã cấp (mỗi dòng có Serial), hoặc file CSV xuất từ Keygen (cột serial).
-- Thu hồi 1 khóa:
--   insert into public.license_revoked (serial, reason)
--   values (123456789, 'Khách đổi máy');
-- Gỡ thu hồi (nếu thu hồi nhầm):
--   delete from public.license_revoked where serial = 123456789;

create table if not exists public.license_revoked (
  serial bigint primary key,
  revoked_at timestamptz not null default now(),
  reason text,
  machine_code text
);

alter table public.license_revoked enable row level security;

drop policy if exists "read revoked serials" on public.license_revoked;
-- Ai cũng đọc được danh sách serial đã thu hồi (serial không phải bí mật,
-- nó nằm trong chính mã kích hoạt). Chỉ đọc, không ai ghi được qua API:
-- KHÔNG tạo policy INSERT/UPDATE/DELETE cho anon/authenticated, nên chỉ
-- tác giả mới ghi được bằng SQL Editor (role postgres / service_role).
create policy "read revoked serials" on public.license_revoked
  for select using (true);

grant usage on schema public to anon, authenticated;
grant select on public.license_revoked to anon, authenticated;
-- Cố ý KHÔNG grant insert/update/delete cho anon/authenticated.
