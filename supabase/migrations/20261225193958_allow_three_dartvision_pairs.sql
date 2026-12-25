-- Extend only the doubles roster check, preserving the existing sync function.
do $migration$
declare
  definition text := pg_get_functiondef('public.dartvision_sync(text,jsonb,jsonb)'::regprocedure);
  old_check text := $check$jsonb_array_length(item->'players') <> 4$check$;
begin
  if strpos(definition, old_check) = 0 then
    raise exception 'Unexpected DartVision doubles validation';
  end if;
  execute replace(definition, old_check, $check$jsonb_array_length(item->'players') not in (4,6)$check$);
end;
$migration$;
