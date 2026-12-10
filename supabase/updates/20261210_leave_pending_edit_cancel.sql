-- Staff can edit or cancel their own leave request while it is still Pending.
-- Approved and declined requests stay as they are.
-- Run this in the CTFLY project shfatnjwpdyxdbehvjil.
do $$
declare def text;
begin
 def := pg_get_functiondef('public.ctfly_action(text,jsonb,uuid)'::regprocedure);
 if position('p_action=''delete_leave''' in def) = 0 then
  if position($old$'clock','leave','task'$old$ in def) = 0 then
   raise exception 'leave patch did not match the installed staff action list.';
  end if;
  def := replace(def, $old$'clock','leave','task'$old$, $new$'clock','leave','delete_leave','task'$new$);
  if position($old$insert into leave_requests(staff_id,day,reason) values(me.profile_id,(p_data->>'day')::date,p_data->>'reason');
  elsif p_action='task' then$old$ in def) = 0 then
   raise exception 'leave patch did not match the installed leave insert.';
  end if;
  def := replace(
   def,
   $old$insert into leave_requests(staff_id,day,reason) values(me.profile_id,(p_data->>'day')::date,p_data->>'reason');
  elsif p_action='task' then$old$,
   $new$if nullif(coalesce(p_data->>'leave_request_id',p_data->>'id'),'') is null then
    insert into leave_requests(staff_id,day,reason) values(me.profile_id,(p_data->>'day')::date,p_data->>'reason');
   else
    update leave_requests set day=(p_data->>'day')::date,reason=trim(p_data->>'reason')
     where leave_request_id=nullif(coalesce(p_data->>'leave_request_id',p_data->>'id'),'')::uuid and staff_id=me.profile_id and status='Pending';
    if not found then
     if exists(select 1 from leave_requests where leave_request_id=nullif(coalesce(p_data->>'leave_request_id',p_data->>'id'),'')::uuid and staff_id=me.profile_id) then raise exception 'This request was already decided.'; end if;
     raise exception 'You can only edit your own pending leave request.';
    end if;
   end if;
  elsif p_action='delete_leave' then
   delete from leave_requests where leave_request_id=nullif(coalesce(p_data->>'leave_request_id',p_data->>'id'),'')::uuid and staff_id=me.profile_id and status='Pending';
   if not found then
    if exists(select 1 from leave_requests where leave_request_id=nullif(coalesce(p_data->>'leave_request_id',p_data->>'id'),'')::uuid and staff_id=me.profile_id) then raise exception 'This request was already decided.'; end if;
    raise exception 'You can only cancel your own pending leave request.';
   end if;
   result:=jsonb_build_object('message','Leave request cancelled.');
  elsif p_action='task' then$new$
  );
  if position('p_action=''delete_leave''' in def) = 0 then
   raise exception 'leave patch did not match the installed ctfly_action function.';
  end if;
 end if;
 execute def;
end $$;
