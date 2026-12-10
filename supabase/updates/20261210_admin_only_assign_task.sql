-- Only a manager can assign a mission, and only to an active staff account.
-- assigned_by is that manager. Staff keep the missions on their own shifts screen.
-- Run this in the CTFLY project shfatnjwpdyxdbehvjil.
alter table public.tasks add column if not exists assigned_by uuid references public.staff(staff_id);

do $$
declare def text; updated text;
begin
 def := pg_get_functiondef('public.ctfly_action(text,jsonb,uuid)'::regprocedure);
 if position('Only a manager can assign a mission.' in def) = 0 then
  updated := regexp_replace(
   def,
   $re$elsif p_action='task' then.*?elsif p_action='task_done' then$re$,
   $new$elsif p_action='task' then
   if me.role<>'admin' then raise exception 'Only a manager can assign a mission.'; end if;
   uid:=coalesce(nullif(p_data->>'staff_id','')::uuid,nullif(p_data->>'user_id','')::uuid);
   if uid is null or not exists(select 1 from profiles where profile_id=uid and active and role='staff') or length(trim(p_data->>'title'))<2 then raise exception 'Choose a staff account and task title.'; end if;
   insert into tasks(staff_id,title,day,assigned_by) values(uid,trim(p_data->>'title'),(p_data->>'day')::date,me.profile_id);
  elsif p_action='task_done' then$new$
  );
  if updated = def then
   raise exception 'task patch did not match the installed task section: %',
    substring(def from greatest(position('p_action=''task''' in def) - 80, 1) for 700);
  end if;
  def := updated;
 end if;
 if position('insert into tasks(staff_id,title,day,assigned_by)' in def) = 0
  or position('Only a manager can assign a mission.' in def) = 0 then
  raise exception 'task patch did not match the installed ctfly_action function.';
 end if;
 execute def;
end $$;
