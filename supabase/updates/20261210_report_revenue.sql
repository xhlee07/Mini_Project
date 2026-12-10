-- Reports count every paid bill, including in-app checkout, and list every paid café item.
-- Run this in the CTFLY project shfatnjwpdyxdbehvjil.
do $$
declare def text; updated text;
begin
 def := pg_get_functiondef('public.ctfly_staff_history(text,date,text,text,timestamptz,text)'::regprocedure);
 if position('revenue_total' in def) = 0 then
  updated := regexp_replace(
   def,
   $re$'late_minutes',\s*\(select coalesce\(sum\(a\.late_minutes\),0\) from public\.attendance a where p_day is null or a\.clock_in>=day_start and a\.clock_in<day_end\)$re$,
   $new$'late_minutes',(select coalesce(sum(a.late_minutes),0) from public.attendance a where p_day is null or a.clock_in>=day_start and a.clock_in<day_end),
   'revenue_total',(select coalesce(sum(total),0) from public.bills where status='Paid' and (p_day is null or created_at>=day_start and created_at<day_end)),
   'revenue_booking',(select coalesce(sum(total),0) from public.bills where status='Paid' and kind='Booking' and (p_day is null or created_at>=day_start and created_at<day_end)),
   'revenue_order',(select coalesce(sum(total),0) from public.bills where status='Paid' and kind='Order' and (p_day is null or created_at>=day_start and created_at<day_end)),
   'revenue_event',(select coalesce(sum(total),0) from public.bills where status='Paid' and kind='Event' and (p_day is null or created_at>=day_start and created_at<day_end)),
   'revenue_extension',(select coalesce(sum(total),0) from public.bills where status='Paid' and kind='Extension' and (p_day is null or created_at>=day_start and created_at<day_end)),
   'best_sellers',coalesce((select jsonb_agg(jsonb_build_object('name',name,'qty',qty) order by qty desc, name) from (
     select i.name, sum(i.qty)::int as qty from public.order_items i join public.orders o on o.order_id=i.order_id
     where o.paid and o.status<>'Cancelled' and (p_day is null or o.created_at>=day_start and o.created_at<day_end) group by i.name) s),'[]'::jsonb)$new$
  );
  if updated = def then
   raise exception 'report patch did not match the installed summary: %',
    substring(def from greatest(position('late_minutes' in def) - 80, 1) for 500);
  end if;
  execute updated;
 end if;
end $$;
