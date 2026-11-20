-- SOS w grupie: osoba może wysłać alarm, a jej znacznik miga u wszystkich członków grupy.
-- Alarm wygasa sam po 2 godzinach.
alter table public.devices add column if not exists sos_at timestamptz;

create or replace function public.set_sos(p_device_id uuid, p_secret text, p_active boolean)
returns void
language plpgsql
security definer
set search_path = public, extensions
as $$
begin
  perform private.auth_device(p_device_id, p_secret);
  if p_active then
    -- SOS zawsze włącza udostępnianie, żeby grupa widziała, gdzie jest osoba
    update devices set sos_at = now(), sharing = true where id = p_device_id;
  else
    update devices set sos_at = null where id = p_device_id;
  end if;
end;
$$;
revoke all on function public.set_sos(uuid, text, boolean) from public;
grant execute on function public.set_sos(uuid, text, boolean) to anon, authenticated;

-- get_group zwraca dodatkowo informację o SOS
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
                          then extract(epoch from now() - d.sos_at)::int end
      ) order by m.joined_at)
      from group_members m join devices d on d.id = m.device_id
      where m.group_id = g.id), '[]'::json)
  ) into v_result
  from groups g where g.id = p_group_id;
  return v_result;
end;
$$;
