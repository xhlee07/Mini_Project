-- Staff can edit or delete an equipment issue they reported.
-- Claim, resolve, and reopen stay unchanged.
-- Run this in the CTFLY project shfatnjwpdyxdbehvjil.
do $$
declare def text;
begin
 def := pg_get_functiondef('public.ctfly_action(text,jsonb,uuid)'::regprocedure);
 if position('p_action=''delete_ticket''' in def) = 0 then
  if position($old$'ack','ticket','claim','resolve','reopen'$old$ in def) = 0 then
   raise exception 'ticket patch did not match the installed staff action list.';
  end if;
  def := replace(def, $old$'ack','ticket','claim','resolve','reopen'$old$, $new$'ack','ticket','delete_ticket','claim','resolve','reopen'$new$);
  if position($old$insert into tickets(staff_id,asset,title,priority) values(me.profile_id,p_data->>'asset',p_data->>'title',p_data->>'priority');$old$ in def) = 0 then
   raise exception 'ticket patch did not match the installed ticket insert.';
  end if;
  def := replace(
   def,
   $old$insert into tickets(staff_id,asset,title,priority) values(me.profile_id,p_data->>'asset',p_data->>'title',p_data->>'priority');
  else$old$,
   $new$if nullif(coalesce(p_data->>'ticket_id',p_data->>'id'),'') is null then
    insert into tickets(staff_id,asset,title,priority) values(me.profile_id,trim(p_data->>'asset'),trim(p_data->>'title'),p_data->>'priority');
   else
    update tickets set asset=trim(p_data->>'asset'),title=trim(p_data->>'title'),priority=p_data->>'priority'
     where ticket_id=nullif(coalesce(p_data->>'ticket_id',p_data->>'id'),'')::uuid and staff_id=me.profile_id;
    if not found then raise exception 'You can only edit your own issue.'; end if;
   end if;
  elsif p_action='delete_ticket' then
   delete from tickets where ticket_id=nullif(coalesce(p_data->>'ticket_id',p_data->>'id'),'')::uuid and staff_id=me.profile_id;
   if not found then raise exception 'You can only delete your own issue.'; end if;
   result:=jsonb_build_object('message','Issue deleted.');
  else$new$
  );
  if position('p_action=''delete_ticket''' in def) = 0 then
   raise exception 'ticket patch did not match the installed ctfly_action function.';
  end if;
 end if;
 execute def;
end $$;
