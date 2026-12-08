-- Staff can edit or delete a handover they wrote.
-- A colleague’s note can still only be acknowledged.
-- Run this in the CTFLY project shfatnjwpdyxdbehvjil.
do $$
declare def text;
begin
 def := pg_get_functiondef('public.ctfly_action(text,jsonb,uuid)'::regprocedure);
 if position('p_action=''delete_handover''' in def) = 0 then
  if position($old$'checklist','handover','ack'$old$ in def) = 0 then
   raise exception 'handover patch did not match the installed staff action list.';
  end if;
  def := replace(def, $old$'checklist','handover','ack'$old$, $new$'checklist','handover','delete_handover','ack'$new$);
  if position($old$insert into handovers(staff_id,title,note,category) values(me.profile_id,p_data->>'title',p_data->>'note',p_data->>'category');$old$ in def) = 0 then
   raise exception 'handover patch did not match the installed handover insert.';
  end if;
  def := replace(
   def,
   $old$insert into handovers(staff_id,title,note,category) values(me.profile_id,p_data->>'title',p_data->>'note',p_data->>'category');
  elsif p_action='ack' then$old$,
   $new$if nullif(coalesce(p_data->>'handover_id',p_data->>'id'),'') is null then
    insert into handovers(staff_id,title,note,category) values(me.profile_id,p_data->>'title',p_data->>'note',p_data->>'category');
   else
    update handovers set title=trim(p_data->>'title'),note=trim(p_data->>'note'),category=p_data->>'category'
     where handover_id=nullif(coalesce(p_data->>'handover_id',p_data->>'id'),'')::uuid and staff_id=me.profile_id;
    if not found then raise exception 'You can only edit your own handover.'; end if;
   end if;
  elsif p_action='delete_handover' then
   delete from handover_reads where handover_id=nullif(coalesce(p_data->>'handover_id',p_data->>'id'),'')::uuid
    and exists(select 1 from handovers h where h.handover_id=handover_reads.handover_id and h.staff_id=me.profile_id);
   delete from handovers where handover_id=nullif(coalesce(p_data->>'handover_id',p_data->>'id'),'')::uuid and staff_id=me.profile_id;
   if not found then raise exception 'You can only delete your own handover.'; end if;
   result:=jsonb_build_object('message','Handover deleted.');
  elsif p_action='ack' then$new$
  );
  if position('p_action=''delete_handover''' in def) = 0 then
   raise exception 'handover patch did not match the installed ctfly_action function.';
  end if;
 end if;
 execute def;
end $$;
