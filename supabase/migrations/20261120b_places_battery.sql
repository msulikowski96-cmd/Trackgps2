-- Miejsca grupy (np. Dom, Praca), zdarzenia przyjazdu/wyjazdu i poziom baterii członków.
-- Uruchom w Supabase: projekt "dziennik-tras" -> SQL Editor -> wklej całość -> Run.

-- 1. Bateria telefonu
alter table public.devices add column if not exists battery smallint;
alter table public.devices add column if not exists charging boolean;
alter table public.devices add column if not exists battery_at timestamptz;

-- 2. Miejsca grupy
create table if not exists public.group_places (
  id uuid primary key default gen_random_uuid(),
  group_id uuid not null references public.groups(id) on delete cascade,
  name text not null check (char_length(name) between 1 and 40),
  lat double precision not null check (lat between -90 and 90),
  lon double precision not null check (lon between -180 and 180),
  radius_m int not null default 150 check (radius_m between 50 and 2000),
  created_by uuid references public.devices(id) on delete set null,
  created_at timestamptz not null default now()
);
create index if not exists group_places_group_idx on public.group_places(group_id);

-- Czy dana osoba jest teraz w danym miejscu (do wykrywania przyjazdu/wyjazdu)
create table if not exists public.place_presence (
  place_id uuid not null references public.group_places(id) on delete cascade,
  device_id uuid not null references public.devices(id) on delete cascade,
  inside boolean not null,
  since timestamptz not null default now(),
  primary key (place_id, device_id)
);
create index if not exists place_presence_device_idx on public.place_presence(device_id);

-- 3. Zdarzenia w grupie (przechowywane 7 dni)
create table if not exists public.group_events (
  id bigint generated always as identity primary key,
  group_id uuid not null references public.groups(id) on delete cascade,
  device_id uuid not null references public.devices(id) on delete cascade,
  kind text not null check (kind in ('arrive', 'leave', 'battery_low')),
  place_id uuid references public.group_places(id) on delete set null,
  place_name text,
  value int,
  created_at timestamptz not null default now()
);
create index if not exists group_events_group_idx on public.group_events(group_id, id desc);

alter table public.group_places enable row level security;
alter table public.place_presence enable row level security;
alter table public.group_events enable row level security;
revoke all on public.group_places, public.place_presence, public.group_events from anon, authenticated;

-- Odległość w metrach (wzór haversine)
create or replace function private.distance_m(lat1 double precision, lon1 double precision,
                                              lat2 double precision, lon2 double precision)
returns double precision
language sql
immutable
as $$
  select 2 * 6371000 * asin(sqrt(
    power(sin(radians(lat2 - lat1) / 2), 2) +
    cos(radians(lat1)) * cos(radians(lat2)) * power(sin(radians(lon2 - lon1) / 2), 2)
  ));
$$;
revoke all on function private.distance_m(double precision, double precision, double precision, double precision) from public, anon, authenticated;

create or replace function private.add_event(p_group_id uuid, p_device_id uuid, p_kind text,
                                             p_place_id uuid default null, p_place_name text default null,
                                             p_value int default null)
returns void
language plpgsql
security definer
set search_path = public, extensions
as $$
begin
  -- Bez powtórek: to samo zdarzenie tej samej osoby w tym samym miejscu najwyżej raz na 5 min
  if exists (select 1 from group_events
              where group_id = p_group_id and device_id = p_device_id and kind = p_kind
                and place_id is not distinct from p_place_id
                and created_at > now() - interval '5 minutes') then
    return;
  end if;
  insert into group_events(group_id, device_id, kind, place_id, place_name, value)
  values (p_group_id, p_device_id, p_kind, p_place_id, p_place_name, p_value);
  delete from group_events where group_id = p_group_id and created_at < now() - interval '7 days';
end;
$$;
revoke all on function private.add_event(uuid, uuid, text, uuid, text, int) from public, anon, authenticated;

-- Aktualizuje obecność w miejscach wszystkich grup tej osoby i zapisuje przyjazdy/wyjazdy
create or replace function private.process_places(p_device_id uuid, p_lat double precision, p_lon double precision)
returns void
language plpgsql
security definer
set search_path = public, extensions
as $$
declare
  r record;
  v_dist double precision;
  v_inside boolean;
begin
  for r in
    select p.*, pp.inside as was_inside
      from group_members m
      join group_places p on p.group_id = m.group_id
      left join place_presence pp on pp.place_id = p.id and pp.device_id = p_device_id
     where m.device_id = p_device_id
  loop
    v_dist := private.distance_m(r.lat, r.lon, p_lat, p_lon);
    if r.was_inside is null then
      -- Pierwszy odczyt: tylko zapamiętujemy stan, bez powiadomienia
      insert into place_presence(place_id, device_id, inside) values (r.id, p_device_id, v_dist <= r.radius_m)
      on conflict (place_id, device_id) do nothing;
    elsif not r.was_inside and v_dist <= r.radius_m then
      update place_presence set inside = true, since = now() where place_id = r.id and device_id = p_device_id;
      perform private.add_event(r.group_id, p_device_id, 'arrive', r.id, r.name);
    elsif r.was_inside and v_dist > r.radius_m + greatest(50, r.radius_m * 0.25) then
      -- Margines przy wyjeździe, żeby skoki GPS na granicy nie dawały fałszywych zdarzeń
      update place_presence set inside = false, since = now() where place_id = r.id and device_id = p_device_id;
      perform private.add_event(r.group_id, p_device_id, 'leave', r.id, r.name);
    end if;
  end loop;
end;
$$;
revoke all on function private.process_places(uuid, double precision, double precision) from public, anon, authenticated;

-- 4. update_location z baterią (stare aplikacje wołają bez baterii – parametry mają wartości domyślne)
drop function if exists public.update_location(uuid, text, double precision, double precision, real, real, real);
create or replace function public.update_location(
  p_device_id uuid, p_secret text,
  p_lat double precision, p_lon double precision,
  p_accuracy real default null, p_speed real default null, p_bearing real default null,
  p_battery smallint default null, p_charging boolean default null)
returns void
language plpgsql
security definer
set search_path = public, extensions
as $$
declare
  v_prev_battery smallint;
  v_rows int;
  g record;
begin
  perform private.auth_device(p_device_id, p_secret);
  if p_lat is null or p_lon is null or p_lat not between -90 and 90 or p_lon not between -180 and 180 then
    raise exception 'invalid_location';
  end if;
  select battery into v_prev_battery from devices where id = p_device_id;
  update devices
     set lat = p_lat, lon = p_lon, accuracy = p_accuracy, speed = p_speed, bearing = p_bearing,
         location_at = now(), sharing = true,
         battery = coalesce(p_battery, battery),
         charging = case when p_battery is not null then p_charging else charging end,
         battery_at = case when p_battery is not null then now() else battery_at end
   where id = p_device_id
     and (location_at is null or location_at < now() - interval '4 seconds');
  get diagnostics v_rows = row_count;
  if v_rows = 0 then
    return;
  end if;

  perform private.process_places(p_device_id, p_lat, p_lon);

  -- Niski poziom baterii: zdarzenie przy spadku poniżej 15% (bez ładowania)
  if p_battery is not null and p_battery < 15 and not coalesce(p_charging, false)
     and (v_prev_battery is null or v_prev_battery >= 15) then
    for g in select group_id from group_members where device_id = p_device_id loop
      perform private.add_event(g.group_id, p_device_id, 'battery_low', null, null, p_battery);
    end loop;
  end if;
end;
$$;
revoke all on function public.update_location(uuid, text, double precision, double precision, real, real, real, smallint, boolean) from public;
grant execute on function public.update_location(uuid, text, double precision, double precision, real, real, real, smallint, boolean) to anon, authenticated;

-- 5. Dodawanie i usuwanie miejsc (każdy członek grupy, maks. 20 miejsc w grupie)
create or replace function public.add_place(p_device_id uuid, p_secret text, p_group_id uuid, p_name text,
                                            p_lat double precision, p_lon double precision, p_radius_m int)
returns json
language plpgsql
security definer
set search_path = public, extensions
as $$
declare
  v_place group_places;
begin
  perform private.auth_device(p_device_id, p_secret);
  if not exists (select 1 from group_members where group_id = p_group_id and device_id = p_device_id) then
    raise exception 'not_a_member';
  end if;
  if (select count(*) from group_places where group_id = p_group_id) >= 20 then
    raise exception 'too_many_places';
  end if;
  insert into group_places(group_id, name, lat, lon, radius_m, created_by)
  values (p_group_id, left(coalesce(nullif(btrim(p_name), ''), 'Miejsce'), 40), p_lat, p_lon,
          least(greatest(coalesce(p_radius_m, 150), 50), 2000), p_device_id)
  returning * into v_place;
  -- Od razu zapamiętaj, kto już jest w tym miejscu (bez powiadomień)
  insert into place_presence(place_id, device_id, inside)
  select v_place.id, d.id, private.distance_m(v_place.lat, v_place.lon, d.lat, d.lon) <= v_place.radius_m
    from group_members m join devices d on d.id = m.device_id
   where m.group_id = p_group_id and d.lat is not null and d.lon is not null
  on conflict (place_id, device_id) do nothing;
  return json_build_object('id', v_place.id, 'name', v_place.name, 'lat', v_place.lat,
                           'lon', v_place.lon, 'radius_m', v_place.radius_m);
end;
$$;

create or replace function public.delete_place(p_device_id uuid, p_secret text, p_place_id uuid)
returns void
language plpgsql
security definer
set search_path = public, extensions
as $$
begin
  perform private.auth_device(p_device_id, p_secret);
  delete from group_places p
   where p.id = p_place_id
     and exists (select 1 from group_members m where m.group_id = p.group_id and m.device_id = p_device_id);
end;
$$;
revoke all on function public.add_place(uuid, text, uuid, text, double precision, double precision, int) from public;
revoke all on function public.delete_place(uuid, text, uuid) from public;
grant execute on function public.add_place(uuid, text, uuid, text, double precision, double precision, int) to anon, authenticated;
grant execute on function public.delete_place(uuid, text, uuid) to anon, authenticated;

-- 6. Po wyjściu z grupy usuwamy obecność i zdarzenia tej osoby w tej grupie
create or replace function private.on_member_left()
returns trigger
language plpgsql
security definer
set search_path = public, extensions
as $$
begin
  delete from place_presence pp using group_places p
   where pp.place_id = p.id and p.group_id = old.group_id and pp.device_id = old.device_id;
  delete from group_events where group_id = old.group_id and device_id = old.device_id;
  return old;
end;
$$;
revoke all on function private.on_member_left() from public, anon, authenticated;
drop trigger if exists group_members_left on public.group_members;
create trigger group_members_left after delete on public.group_members
for each row execute function private.on_member_left();

-- 7. get_group: bateria, miejsca, gdzie kto jest i ostatnie zdarzenia (24 h)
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
                               then extract(epoch from now() - d.location_at)::int end,
        'sos', d.sos_at is not null and d.sos_at > now() - interval '2 hours',
        'sos_age_s', case when d.sos_at is not null and d.sos_at > now() - interval '2 hours'
                          then extract(epoch from now() - d.sos_at)::int end,
        'battery', case when d.sharing and d.battery_at > now() - interval '6 hours' then d.battery end,
        'charging', case when d.sharing and d.battery_at > now() - interval '6 hours' then d.charging end,
        'at_place', case when d.sharing then (
            select p.name from place_presence pp join group_places p on p.id = pp.place_id
             where pp.device_id = d.id and pp.inside and p.group_id = g.id
             order by p.radius_m limit 1) end
      ) order by m.joined_at)
      from group_members m join devices d on d.id = m.device_id
      where m.group_id = g.id), '[]'::json),
    'places', coalesce((
      select json_agg(json_build_object('id', p.id, 'name', p.name, 'lat', p.lat, 'lon', p.lon,
                                        'radius_m', p.radius_m) order by p.created_at)
      from group_places p where p.group_id = g.id), '[]'::json),
    'events', coalesce((
      select json_agg(e) from (
        select ev.id, ev.kind, ev.device_id, d.display_name, ev.place_name, ev.value,
               extract(epoch from now() - ev.created_at)::int as age_s
          from group_events ev join devices d on d.id = ev.device_id
         where ev.group_id = g.id and ev.created_at > now() - interval '24 hours'
         order by ev.id desc limit 30) e), '[]'::json)
  ) into v_result
  from groups g where g.id = p_group_id;
  return v_result;
end;
$$;
