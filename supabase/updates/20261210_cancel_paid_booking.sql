-- A customer can cancel a paid booking before it starts. Checkout is refunded.
-- Counter cash is voided and the space is released.
-- Run this in the CTFLY project shfatnjwpdyxdbehvjil.
do $$
declare def text; updated text;
begin
 def := pg_get_functiondef('public.ctfly_action(text,jsonb,uuid)'::regprocedure);
 if position('Booking cancelled. Collect the cash refund at the counter.' in def) = 0 then
  updated := regexp_replace(
   def,
   $re$elsif p_action='cancel_booking' then\s*update bookings set status='Cancelled' where booking_id=\(p_data->>'id'\)::uuid and user_id=me\.profile_id and status='Reserved' and starts_at>now\(\);\s*if not found then raise exception 'Only your unpaid, upcoming reservation can be cancelled\.'; end if;$re$,
   $new$elsif p_action='cancel_booking' then
 declare pay_id uuid; counter_bill bills;
 begin
  select * into b from bookings where booking_id=(p_data->>'id')::uuid and user_id=me.profile_id for update;
  if b.booking_id is null then raise exception 'Only your own booking can be cancelled.'; end if;
  if exists(select 1 from booking_extensions where booking_id=b.booking_id) then raise exception 'A booking with extra time cannot be cancelled here.'; end if;
  if b.status='Reserved' and not b.paid and b.starts_at>now() then
   update bookings set status='Cancelled' where booking_id=b.booking_id;
   result:=jsonb_build_object('message','Reservation cancelled.');
  elsif b.status='Confirmed' and b.paid and b.starts_at>now() then
   select payment_id into pay_id from test_payments where kind='Booking' and source_id=b.booking_id and user_id=me.profile_id and status='Succeeded' order by settled_at desc nulls last limit 1;
   if pay_id is not null then
    perform private.test_payment_action('test_refund', jsonb_build_object('id', pay_id));
    result:=jsonb_build_object('message','Booking cancelled. The checkout payment was refunded.');
   else
    select * into counter_bill from bills where kind='Booking' and source_id=b.booking_id and user_id=me.profile_id and status='Paid' and environment<>'test' order by created_at desc limit 1 for update;
    if counter_bill.bill_id is null then raise exception 'No payment was found for this booking.'; end if;
    update bookings set paid=false,status='Cancelled' where booking_id=b.booking_id and paid and status='Confirmed' and starts_at>now();
    if not found then raise exception 'Only an upcoming paid booking can be cancelled.'; end if;
    update bills set status='Void',void_reason='Customer cancelled before the session.' where bill_id=counter_bill.bill_id;
    update profiles set points=points-counter_bill.points,spent=spent-counter_bill.total where profile_id=me.profile_id and points>=counter_bill.points;
    if not found then raise exception 'Earned points have already been spent. Cannot cancel this booking.'; end if;
    insert into points_transactions(user_id,points,reason) values(me.profile_id,-counter_bill.points,'Cancelled booking');
    result:=jsonb_build_object('message','Booking cancelled. Collect the cash refund at the counter.');
   end if;
  else raise exception 'Only an upcoming booking can be cancelled.'; end if;
 end;$new$
  );
  if updated = def then
   raise exception 'cancel booking patch did not match the installed action: %',
    substring(def from greatest(position('cancel_booking' in def) - 40, 1) for 500);
  end if;
  execute updated;
 end if;
end $$;
