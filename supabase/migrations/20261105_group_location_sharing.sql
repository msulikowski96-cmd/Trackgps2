-- Udostępnianie lokalizacji w grupach (Dziennik Tras)
-- Uruchom w Supabase: projekt "dziennik-tras" -> SQL Editor -> wklej całość -> Run.
create extension if not exists pgcrypto with schema extensions;
create schema if not exists private;

create table public.devices (
  id uuid primary key,
  secret_hash text not null,
  display_name text not null check (char_length(display_name) between 1 and 40),
  sharing boolean not null default true,
  lat double precision,
  lon double precision,
  accuracy real,
  speed real,
  bearing real,
  location_at timestamptz,
  created_at timestamptz not null default now(),
  last_seen_at timestamptz not null default now()
);

create table public.groups (
  id uuid primary key default gen_random_uuid(),
  name text not null check (char_length(name) between 1 and 60),
  join_code text not null unique,
  created_by uuid references public.devices(id) on delete set null,
  created_at timestamptz not null default now()
);

create table public.group_members (
  group_id uuid not null references public.groups(id) on delete cascade,
  device_id uuid not null references public.devices(id) on delete cascade,
  joined_at timestamptz not null default now(),
  primary key (group_id, device_id)
);
create index group_members_device_idx on public.group_members(device_id);

-- Bez bezpośredniego dostępu do tabel: tylko przez funkcje poniżej.
alter table public.devices enable row level security;
alter table public.groups enable row level security;
alter table public.group_members enable row level security;
revoke all on public.devices, public.groups, public.group_members from anon, authenticated;

-- Rejestracja / weryfikacja urządzenia (id + sekret znany tylko telefonowi)
create or replace function private.auth_device(p_device_id uuid, p_secret text, p_display_name text default null)
returns void
language plpgsql
security definer
set search_path = public, extensions
as $$
declare
  v_hash text;
  v_name text := nullif(btrim(coalesce(p_display_name, '')), '');
begin
  if p_device_id is null or p_secret is null or char_length(p_secret) < 16 then
    raise exception 'unauthorized' using errcode = '28000';
  end if;
  select secret_hash into v_hash from devices where id = p_device_id;
  if v_hash is null then
    insert into devices(id, secret_hash, display_name)
    values (p_device_id, crypt(p_secret, gen_salt('bf')), left(coalesce(v_name, 'Bez nazwy'), 40));
  elsif v_hash <> crypt(p_secret, v_hash) then
    raise exception 'unauthorized' using errcode = '28000';
  else
    update devices
       set last_seen_at = now(),
           display_name = coalesce(left(v_name, 40), display_name)
     where id = p_device_id;
  end if;
end;
$$;
revoke all on function private.auth_device(uuid, text, text) from public, anon, authenticated;

create or replace function private.new_join_code()
returns text
language plpgsql
security definer
set search_path = public, extensions
as $$
declare
  alphabet constant text := 'ABCDEFGHJKLMNPQRSTUVWXYZ23456789';
  v_code text;
  i int;
begin
  loop
    v_code := '';
    for i in 1..6 loop
      v_code := v_code || substr(alphabet, 1 + (get_byte(gen_random_bytes(1), 0) % char_length(alphabet)), 1);
    end loop;
    exit when not exists (select 1 from groups where join_code = v_code);
  end loop;
  return v_code;
end;
$$;
revoke all on function private.new_join_code() from public, anon, authenticated;

create or replace function public.create_group(p_device_id uuid, p_secret text, p_display_name text, p_group_name text)
returns json
language plpgsql
security definer
set search_path = public, extensions
as $$
declare
  v_group groups;
begin
  perform private.auth_device(p_device_id, p_secret, p_display_name);
  if (select count(*) from group_members where device_id = p_device_id) >= 5 then
    raise exception 'too_many_groups';
  end if;
  insert into groups(name, join_code, created_by)
  values (left(coalesce(nullif(btrim(p_group_name), ''), 'Moja grupa'), 60), private.new_join_code(), p_device_id)
  returning * into v_group;
  insert into group_members(group_id, device_id) values (v_group.id, p_device_id);
  return json_build_object('id', v_group.id, 'name', v_group.name, 'join_code', v_group.join_code);
end;
$$;

create or replace function public.join_group(p_device_id uuid, p_secret text, p_display_name text, p_code text)
returns json
language plpgsql
security definer
set search_path = public, extensions
as $$
declare
  v_group groups;
begin
  perform private.auth_device(p_device_id, p_secret, p_display_name);
  select * into v_group from groups where join_code = upper(btrim(p_code));
  if v_group.id is null then
    raise exception 'group_not_found';
  end if;
  if not exists (select 1 from group_members where group_id = v_group.id and device_id = p_device_id) then
    if (select count(*) from group_members where group_id = v_group.id) >= 30 then
      raise exception 'group_full';
    end if;
    if (select count(*) from group_members where device_id = p_device_id) >= 5 then
      raise exception 'too_many_groups';
    end if;
    insert into group_members(group_id, device_id) values (v_group.id, p_device_id);
  end if;
  return json_build_object('id', v_group.id, 'name', v_group.name, 'join_code', v_group.join_code);
end;
$$;

create or replace function public.leave_group(p_device_id uuid, p_secret text, p_group_id uuid)
returns void
language plpgsql
security definer
set search_path = public, extensions
as $$
begin
  perform private.auth_device(p_device_id, p_secret);
  delete from group_members where group_id = p_group_id and device_id = p_device_id;
  delete from groups g where g.id = p_group_id
     and not exists (select 1 from group_members m where m.group_id = g.id);
end;
$$;

create or replace function public.update_location(
  p_device_id uuid, p_secret text,
  p_lat double precision, p_lon double precision,
  p_accuracy real default null, p_speed real default null, p_bearing real default null)
returns void
language plpgsql
security definer
set search_path = public, extensions
as $$
begin
  perform private.auth_device(p_device_id, p_secret);
  if p_lat is null or p_lon is null or p_lat not between -90 and 90 or p_lon not between -180 and 180 then
    raise exception 'invalid_location';
  end if;
  update devices
     set lat = p_lat, lon = p_lon, accuracy = p_accuracy, speed = p_speed, bearing = p_bearing,
         location_at = now(), sharing = true
   where id = p_device_id
     and (location_at is null or location_at < now() - interval '4 seconds');
end;
$$;

create or replace function public.set_sharing(p_device_id uuid, p_secret text, p_sharing boolean)
returns void
language plpgsql
security definer
set search_path = public, extensions
as $$
begin
  perform private.auth_device(p_device_id, p_secret);
  if p_sharing then
    update devices set sharing = true where id = p_device_id;
  else
    -- Po wyłączeniu udostępniania usuwamy też ostatnią pozycję.
    update devices set sharing = false, lat = null, lon = null, accuracy = null,
                       speed = null, bearing = null, location_at = null
     where id = p_device_id;
  end if;
end;
$$;

create or replace function public.get_group(p_device_id uuid, p_secret text, p_group_id uuid)
returns json
language plpgsql
security definer
set search_path = public, extensions
as $$
declare
  v_result json;
begin
  perform private.auth_device(p_device_id, p_secret);
  if not exists (select 1 from group_members where group_id = p_group_id and device_id = p_device_id) then
    raise exception 'not_a_member';
  end if;
  select json_build_object(
    'id', g.id, 'name', g.name, 'join_code', g.join_code,
    'members', coalesce((
      select json_agg(json_build_object(
        'device_id', d.id,
        'display_name', d.display_name,
        'is_me', d.id = p_device_id,
        'sharing', d.sharing,
        'lat', case when d.sharing then d.lat end,
        'lon', case when d.sharing then d.lon end,
        'accuracy', case when d.sharing then d.accuracy end,
        'speed', case when d.sharing then d.speed end,
        'bearing', case when d.sharing then d.bearing end,
        'location_age_s', case when d.sharing and d.location_at is not null
                               then extract(epoch from now() - d.location_at)::int end
      ) order by m.joined_at)
      from group_members m join devices d on d.id = m.device_id
      where m.group_id = g.id), '[]'::json)
  ) into v_result
  from groups g where g.id = p_group_id;
  return v_result;
end;
$$;

create or replace function public.my_groups(p_device_id uuid, p_secret text)
returns json
language plpgsql
security definer
set search_path = public, extensions
as $$
begin
  perform private.auth_device(p_device_id, p_secret);
  return coalesce((
    select json_agg(json_build_object('id', g.id, 'name', g.name, 'join_code', g.join_code) order by m.joined_at)
    from group_members m join groups g on g.id = m.group_id
    where m.device_id = p_device_id), '[]'::json);
end;
$$;

revoke all on function public.create_group(uuid, text, text, text) from public;
revoke all on function public.join_group(uuid, text, text, text) from public;
revoke all on function public.leave_group(uuid, text, uuid) from public;
revoke all on function public.update_location(uuid, text, double precision, double precision, real, real, real) from public;
revoke all on function public.set_sharing(uuid, text, boolean) from public;
revoke all on function public.get_group(uuid, text, uuid) from public;
revoke all on function public.my_groups(uuid, text) from public;
grant execute on function public.create_group(uuid, text, text, text) to anon, authenticated;
grant execute on function public.join_group(uuid, text, text, text) to anon, authenticated;
grant execute on function public.leave_group(uuid, text, uuid) to anon, authenticated;
grant execute on function public.update_location(uuid, text, double precision, double precision, real, real, real) to anon, authenticated;
grant execute on function public.set_sharing(uuid, text, boolean) to anon, authenticated;
grant execute on function public.get_group(uuid, text, uuid) to anon, authenticated;
grant execute on function public.my_groups(uuid, text) to anon, authenticated;
