-- Applied to the Lumen Supabase project as migration "lumen_room_messages".
-- Cloud Messages: rooms keyed by a hashed room code. Message bodies and files are AES-encrypted on the phone.
create table if not exists public.lm_room_msgs (
  id bigserial primary key,
  room text not null check (room ~ '^lumen-[0-9a-f]{24}$'),
  meta text not null check (char_length(meta) <= 20000),
  file_path text check (file_path is null or file_path ~ '^lumen-[0-9a-f]{24}/[0-9a-f-]{36}\.bin$'),
  created_at timestamptz not null default now()
);
create index if not exists lm_room_msgs_room_idx on public.lm_room_msgs (room, id);
alter table public.lm_room_msgs enable row level security;
create policy lm_room_msgs_read on public.lm_room_msgs for select to anon, authenticated using (true);
create policy lm_room_msgs_insert on public.lm_room_msgs for insert to anon, authenticated with check (true);
insert into storage.buckets (id, name, public, file_size_limit) values ('lm-files', 'lm-files', true, 15728640)
on conflict (id) do update set public = true, file_size_limit = 15728640;
create policy lm_files_read on storage.objects for select to anon, authenticated using (bucket_id = 'lm-files');
create policy lm_files_insert on storage.objects for insert to anon, authenticated with check (bucket_id = 'lm-files');
