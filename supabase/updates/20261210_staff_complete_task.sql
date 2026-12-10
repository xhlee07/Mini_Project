-- Only the assigned staff member can mark a mission done.
-- A manager can assign it and see Open or Done, and cannot complete it.
-- Run this in the CTFLY project shfatnjwpdyxdbehvjil.
do $$
declare def text; updated text;
begin
 def := pg_get_functiondef('public.ctfly_action(text,jsonb,uuid)'::regprocedure);
 if position('Only the assigned staff member can complete this mission.' in def) = 0 then
  updated := regexp_replace(
   def,
   $re$update\s+tasks\s+set\s+done\s*=\s*not\s+done\s+where\s+task_id\s*=\s*\(\s*p_data\s*->>\s*'id'\s*\)\s*::uuid\s+and\s+\(\s*staff_id\s*=\s*me\.profile_id\s+or\s+me\.role\s*=\s*'admin'\s*\)\s*;$re$,
   $new$update tasks set done=not done where task_id=(p_data->>'id')::uuid and staff_id=me.profile_id and me.role='staff';
   if not found then raise exception 'Only the assigned staff member can complete this mission.'; end if;$new$
  );
  if updated = def then
   raise exception 'task done patch did not match the installed completion rule: %',
    substring(def from greatest(position('task_done' in def) - 40, 1) for 500);
  end if;
  def := updated;
 end if;
 execute def;
end $$;
