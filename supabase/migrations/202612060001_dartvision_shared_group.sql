create schema if not exists dartvision_private;

create table dartvision_private.rooms (
  code_hash bytea primary key
);
create table dartvision_private.profiles (
  room bytea not null references dartvision_private.rooms,
  nickname_key text not null,
  name text not null,
  photo text not null,
  primary key (room, nickname_key)
);
create table dartvision_private.results (
  room bytea not null references dartvision_private.rooms,
  id text not null,
  result jsonb not null,
  primary key (room, id)
);
alter table dartvision_private.rooms enable row level security;
alter table dartvision_private.profiles enable row level security;
alter table dartvision_private.results enable row level security;
revoke all on schema dartvision_private from public, anon, authenticated;
revoke all on all tables in schema dartvision_private from public, anon, authenticated;

create function public.dartvision_sync(room_code text, profiles jsonb default '[]', results jsonb default '[]')
returns jsonb
language plpgsql
security definer
set search_path = ''
as $$
declare
  room_hash bytea;
  item jsonb;
  player jsonb;
begin
  if room_code is null or room_code !~ '^[a-f0-9]{32}$' then
    raise exception using errcode = '42501', message = 'Invalid group code';
  end if;
  room_hash := pg_catalog.sha256(pg_catalog.convert_to(room_code, 'UTF8'));
  if not exists (select 1 from dartvision_private.rooms r where r.code_hash = room_hash) then
    raise exception using errcode = '42501', message = 'Invalid group code';
  end if;
  if profiles is null or results is null or jsonb_typeof(profiles) <> 'array' or jsonb_typeof(results) <> 'array'
    or jsonb_array_length(profiles) > 10 or jsonb_array_length(results) > 50 then
    raise exception using errcode = '22023', message = 'Invalid sync batch';
  end if;
  for item in select value from jsonb_array_elements(profiles) loop
    if item->>'key' is null or char_length(item->>'key') not between 1 and 72
      or item->>'name' is null or char_length(item->>'name') not between 1 and 80
      or item->>'photo' is null or char_length(item->>'photo') > 200000
      or (item->>'photo' <> '' and item->>'photo' !~ '^data:image/jpeg;base64,[A-Za-z0-9+/=]+$') then
      raise exception using errcode = '22023', message = 'Invalid profile';
    end if;
    insert into dartvision_private.profiles as p (room, nickname_key, name, photo)
      values (room_hash, item->>'key', item->>'name', item->>'photo')
      on conflict (room, nickname_key) do update
      set name = excluded.name, photo = excluded.photo
      where item->>'photo' <> '' and (item->>'replace' = 'true' or p.photo = '');
  end loop;
  for item in select value from jsonb_array_elements(results) loop
    if char_length(item::text)>10000 or coalesce(item->>'id','') !~ '^[A-Za-z0-9_-]{1,100}$'
      or coalesce(item->>'start','') not in ('301','501','701')
      or coalesce(item->>'rule','') not in ('double','single','master')
      or coalesce(item->>'winner','') !~ '^[0-7]$'
      or jsonb_typeof(item->'players') is distinct from 'array' then
      raise exception using errcode = '22023', message = 'Invalid result';
    end if;
    if jsonb_array_length(item->'players') not between 1 and 8
      or (item->>'winner')::int >= jsonb_array_length(item->'players')
      or coalesce(item->>'recordedAt','') !~ '^[0-9]{1,15}$'
      or (coalesce(item->>'seconds','') <> '' and item->>'seconds' !~ '^[0-9]{1,10}$') then
      raise exception using errcode = '22023', message = 'Invalid result counters';
    end if;
    for player in select value from jsonb_array_elements(item->'players') loop
      if char_length(coalesce(player->>'name','')) not between 1 and 80
        or coalesce(player->>'points','') !~ '^[0-9]{1,3}$'
        or coalesce(player->>'darts','') !~ '^[0-9]{1,7}$'
        or coalesce(player->>'turns','') !~ '^[0-9]{1,7}$' then
        raise exception using errcode = '22023', message = 'Invalid player result';
      end if;
    end loop;
    insert into dartvision_private.results (room, id, result) values (room_hash, item->>'id', item)
      on conflict (room, id) do nothing;
  end loop;
  return jsonb_build_object(
    'profiles', coalesce((select jsonb_agg(jsonb_build_object('key',p.nickname_key,'name',p.name,'photo',p.photo))
      from dartvision_private.profiles p where p.room = room_hash), '[]'::jsonb),
    'results', coalesce((select jsonb_agg(r.result) from dartvision_private.results r where r.room = room_hash), '[]'::jsonb)
  );
end;
$$;
revoke all on function public.dartvision_sync(text, jsonb, jsonb) from public;
grant execute on function public.dartvision_sync(text, jsonb, jsonb) to anon, authenticated;
