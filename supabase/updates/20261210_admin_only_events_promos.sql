-- Only a manager can create, edit, or cancel a competition or promo code.
-- Staff can still view them. Run this in the CTFLY project shfatnjwpdyxdbehvjil.
do $$
declare def text; updated text;
begin
 def := pg_get_functiondef('private.save_club_event(jsonb)'::regprocedure);
 if position('Staff access required to create competitions.' in def) > 0 then
  updated := regexp_replace(
   def,
   $re$and\s+active\s+and\s+role\s+in\s*\(\s*'staff'\s*,\s*'admin'\s*\)\s*;\s*if\s+me\.profile_id\s+is\s+null\s+then\s+raise\s+exception\s+'Staff access required to create competitions\.'\s*;\s*end\s+if\s*;$re$,
   $new$and active and role='admin'; if me.profile_id is null then raise exception 'Manager access required.'; end if;$new$
  );
  if updated = def then
   raise exception 'competition patch did not match the installed save function: %',
    substring(def from greatest(position('create competitions' in def) - 220, 1) for 500);
  end if;
  execute updated;
 end if;

 def := pg_get_functiondef('private.save_promotion(jsonb)'::regprocedure);
 if position('Staff access required to create promo codes.' in def) > 0 then
  updated := regexp_replace(
   def,
   $re$and\s+active\s+and\s+role\s+in\s*\(\s*'staff'\s*,\s*'admin'\s*\)\s*;\s*if\s+me\.profile_id\s+is\s+null\s+then\s+raise\s+exception\s+'Staff access required to create promo codes\.'\s*;\s*end\s+if\s*;$re$,
   $new$and active and role='admin'; if me.profile_id is null then raise exception 'Manager access required.'; end if;$new$
  );
  if updated = def then
   raise exception 'promo patch did not match the installed save function: %',
    substring(def from greatest(position('create promo codes' in def) - 220, 1) for 500);
  end if;
  execute updated;
 end if;
end $$;
