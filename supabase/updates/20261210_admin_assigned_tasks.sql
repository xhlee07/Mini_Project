-- Remember who created each task so the admin Staff page can list tasks assigned by an admin.
-- A staff member's own mission keeps assigned_by as that staff member and stays off this list.
-- Run this in the CTFLY project shfatnjwpdyxdbehvjil.
alter table public.tasks add column if not exists assigned_by uuid references public.staff(staff_id);

do $$
declare def text;
begin
 def := pg_get_functiondef('public.ctfly_action(text,jsonb,uuid)'::regprocedure);
 if position('insert into tasks(staff_id,title,day,assigned_by)' in def) = 0 then
  if position($old$insert into tasks(staff_id,title,day) values(uid,trim(p_data->>'title'),(p_data->>'day')::date);$old$ in def) = 0 then
   raise exception 'task patch did not match the installed task insert.';
  end if;
  def := replace(
   def,
   $old$insert into tasks(staff_id,title,day) values(uid,trim(p_data->>'title'),(p_data->>'day')::date);$old$,
   $new$insert into tasks(staff_id,title,day,assigned_by) values(uid,trim(p_data->>'title'),(p_data->>'day')::date,me.profile_id);$new$
  );
  if position('insert into tasks(staff_id,title,day,assigned_by)' in def) = 0 then
   raise exception 'task patch did not match the installed ctfly_action function.';
  end if;
 end if;
 execute def;
end $$;
