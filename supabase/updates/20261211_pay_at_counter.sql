-- Let checkout keep a booking, event entry, or café order for cash at the counter.
create or replace function private.pay_at_counter(p_data jsonb) returns jsonb
language plpgsql set search_path=public, extensions, pg_temp as $$
declare me profiles; chosen_kind text; sid uuid; msg text;
begin
 select * into me from profiles where profile_id=public.ctfly_uid() and active;
 if me.profile_id is null then raise exception 'An active CTFLY account is required.'; end if;
 if me.role<>'customer' then raise exception 'Use a customer account to choose counter payment.'; end if;
 chosen_kind:=p_data->>'kind'; sid:=(p_data->>'id')::uuid;
 if chosen_kind='Booking' then
  update bookings set hold_expires_at=null
   where booking_id=sid and user_id=me.profile_id and not paid and status='Reserved'
     and ends_at>now() and (hold_expires_at is null or hold_expires_at>now());
  if not found then raise exception 'Already paid, cancelled or checkout hold expired.'; end if;
  msg:='Reserved for counter payment. Pay cash at the counter before 15 minutes after the start time.';
 elsif chosen_kind='Event' then
  update registrations set hold_expires_at=null
   where registration_id=sid and user_id=me.profile_id and not paid and status='Registered'
     and (hold_expires_at is null or hold_expires_at>now())
     and exists(select 1 from events e where e.event_id=registrations.event_id and e.status='Open' and e.starts_at>now());
  if not found then raise exception 'Already paid, cancelled or checkout hold expired.'; end if;
  msg:='Entry saved for counter payment. Pay cash at the counter before registration closes.';
 elsif chosen_kind='Order' then
  update orders set hold_expires_at=null
   where order_id=sid and user_id=me.profile_id and not paid and status='Pending'
     and (hold_expires_at is null or hold_expires_at>now());
  if not found then raise exception 'Already paid, cancelled or checkout hold expired.'; end if;
  msg:='Order saved for counter payment. Pay cash at the counter when you collect it.';
 else raise exception 'Choose Booking, Order or Event.'; end if;
 update test_payments set status='Cancelled'
  where kind=chosen_kind and source_id=sid and user_id=me.profile_id and status in ('Pending','Processing');
 return jsonb_build_object('message',msg,'kind',chosen_kind,'id',sid);
end $$;
revoke all on function private.pay_at_counter(jsonb) from public,anon,authenticated;

do $$
declare def text; updated text;
begin
 def := pg_get_functiondef('public.ctfly_action(text,jsonb,uuid)'::regprocedure);
 if position('pay_at_counter' in def) = 0 then
  updated := replace(
   def,
   $old$elsif p_action in ('test_quote','test_checkout','test_resolve','test_refund') then$old$,
   $new$elsif p_action='pay_at_counter' then result:=private.pay_at_counter(p_data); elsif p_action in ('test_quote','test_checkout','test_resolve','test_refund') then$new$
  );
  if updated = def then
   raise exception 'pay_at_counter patch did not match the installed ctfly_action.';
  end if;
  execute updated;
 end if;
end $$;
