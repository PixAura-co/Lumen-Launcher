-- =====================================================================
-- Lumen Messages backend (Supabase)
-- How to run: Supabase dashboard > SQL Editor > New query > paste this
-- whole file > Run. Safe to run twice. Every object is prefixed lm_ and
-- nothing outside lm_* / the lm-files bucket is touched.
-- Then in the phone: Messages > account sheet > paste Project URL + anon
-- (publishable) key, choose a handle.
--
-- HONEST LIMIT: the app uses the anon key without Supabase Auth, so the
-- policies cannot tell users apart. Anyone holding the URL + key can read
-- every lm_ message. Fine for you and friends; do not send secrets.
-- Hardening later = move to Supabase Auth and scope policies to auth.uid().
-- =====================================================================

create table if not exists public.lm_users (
  handle     text primary key check (handle ~ '^[a-z0-9_.-]{2,24}$'),
  name       text not null default '',
  created_at timestamptz not null default now()
);

create table if not exists public.lm_messages (
  id         bigserial primary key,
  thread     text not null,               -- "alice~bob", handles in plain (C) sort order
  sender     text not null check (sender    ~ '^[a-z0-9_.-]{2,24}$'),
  recipient  text not null check (recipient ~ '^[a-z0-9_.-]{2,24}$'),
  body       text not null default '' check (char_length(body) <= 4000),
  file_url   text,
  file_name  text,
  file_size  bigint,
  file_mime  text,
  created_at timestamptz not null default now(),
  read       boolean not null default false
);
create index if not exists lm_messages_thread_idx    on public.lm_messages (thread, id);
create index if not exists lm_messages_recipient_idx on public.lm_messages (recipient, id);
create index if not exists lm_messages_sender_idx    on public.lm_messages (sender, id);

alter table public.lm_users    enable row level security;
alter table public.lm_messages enable row level security;

-- lm_users: anyone can list and register/update a profile (needed for upsert).
drop policy if exists lm_users_read   on public.lm_users;
drop policy if exists lm_users_insert on public.lm_users;
drop policy if exists lm_users_update on public.lm_users;
create policy lm_users_read   on public.lm_users for select to anon, authenticated using (true);
create policy lm_users_insert on public.lm_users for insert to anon, authenticated with check (true);
create policy lm_users_update on public.lm_users for update to anon, authenticated using (true) with check (true);

-- lm_messages: read all, insert only well-formed rows. No update/delete.
drop policy if exists lm_messages_read   on public.lm_messages;
drop policy if exists lm_messages_insert on public.lm_messages;
create policy lm_messages_read on public.lm_messages for select to anon, authenticated using (true);
create policy lm_messages_insert on public.lm_messages for insert to anon, authenticated
  with check (
    thread = case when sender collate "C" < recipient collate "C"
                  then sender || '~' || recipient
                  else recipient || '~' || sender end
    and read = false
  );

-- Marking messages read goes through this function (the only write path
-- that touches existing rows, and it can only flip read -> true).
create or replace function public.lm_mark_read(p_me text, p_other text)
returns void language sql security definer set search_path = public as $$
  update public.lm_messages set read = true
  where recipient = p_me and sender = p_other and read = false;
$$;
revoke all on function public.lm_mark_read(text, text) from public;
grant execute on function public.lm_mark_read(text, text) to anon, authenticated;

-- File sharing bucket: public read by URL, 15 MB cap, anon upload only.
insert into storage.buckets (id, name, public, file_size_limit)
values ('lm-files', 'lm-files', true, 15728640)
on conflict (id) do update set public = true, file_size_limit = 15728640;

drop policy if exists lm_files_read   on storage.objects;
drop policy if exists lm_files_insert on storage.objects;
create policy lm_files_read   on storage.objects for select to anon, authenticated using (bucket_id = 'lm-files');
create policy lm_files_insert on storage.objects for insert to anon, authenticated with check (bucket_id = 'lm-files');
