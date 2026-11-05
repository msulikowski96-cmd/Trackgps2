-- Usunięcie wszystkich danych telefonu z serwera grup (imię, pozycja, członkostwa).
-- Uruchom w Supabase: projekt "dziennik-tras" -> SQL Editor -> wklej -> Run.
create or replace function public.delete_my_data(p_device_id uuid, p_secret text)
returns void
language plpgsql
security definer
set search_path = public, extensions
as $$
declare
  v_hash text;
begin
  select secret_hash into v_hash from devices where id = p_device_id;
  if v_hash is null then
    return; -- nic do usunięcia
  end if;
  if p_secret is null or v_hash <> crypt(p_secret, v_hash) then
    raise exception 'unauthorized' using errcode = '28000';
  end if;
  delete from devices where id = p_device_id; -- członkostwa usuwa ON DELETE CASCADE
  delete from groups g where not exists (select 1 from group_members m where m.group_id = g.id);
end;
$$;

revoke all on function public.delete_my_data(uuid, text) from public;
grant execute on function public.delete_my_data(uuid, text) to anon, authenticated;
