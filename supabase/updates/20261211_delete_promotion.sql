-- A manager can remove a promo code from the list.
-- Past payments keep the copied code. Customers can no longer apply it.
-- Run this in the CTFLY project shfatnjwpdyxdbehvjil.
begin;

alter table public.promotions add column if not exists removed boolean not null default false;

create or replace function private.delete_promotion(d jsonb) returns jsonb
language plpgsql set search_path=public, extensions, pg_temp as $$
declare me profiles; pid uuid;
begin
 select * into me from profiles where profile_id=public.ctfly_uid() and active and role='admin';
 if me.profile_id is null then raise exception 'Manager access required.'; end if;
 pid:=nullif(coalesce(d->>'promotion_id',d->>'id'),'')::uuid;
 if pid is null then raise exception 'Choose a promo code.'; end if;
 update promotions set removed=true, active=false where promotion_id=pid and not removed;
 if not found then raise exception 'Promo code no longer exists. Refresh the list.'; end if;
 return jsonb_build_object('message','Promo code deleted.');
end $$;
revoke all on function private.delete_promotion(jsonb) from public, anon, authenticated;

do $$
declare def text; updated text;
begin
 def := pg_get_functiondef('public.ctfly_action(text,jsonb,uuid)'::regprocedure);
 if position('delete_promotion' in def) = 0 then
  updated := replace(
   def,
   $old$elsif p_action='save_promotion' then result:=private.save_promotion(p_data);$old$,
   $new$elsif p_action='save_promotion' then result:=private.save_promotion(p_data); elsif p_action='delete_promotion' then result:=private.delete_promotion(p_data);$new$
  );
  if updated = def then
   raise exception 'delete_promotion patch did not match the installed ctfly_action.';
  end if;
  execute updated;
 end if;

 def := pg_get_functiondef('public.ctfly_snapshot()'::regprocedure);
 if position('from promotions p where not p.removed' in def) = 0 then
  updated := replace(def, 'from promotions p)', 'from promotions p where not p.removed)');
  if updated = def then
   raise exception 'delete_promotion patch did not match the installed snapshot.';
  end if;
  execute updated;
 end if;

 def := pg_get_functiondef('private.apply_promotion(text,jsonb,uuid)'::regprocedure);
 if position('code=upper(btrim(code_value)) and not removed' in def) = 0 then
  updated := replace(
   def,
   $old$where code=upper(btrim(code_value)) for update$old$,
   $new$where code=upper(btrim(code_value)) and not removed for update$new$
  );
  if updated = def then
   raise exception 'delete_promotion patch did not match apply_promotion.';
  end if;
  execute updated;
 end if;

 def := pg_get_functiondef('private.save_promotion(jsonb)'::regprocedure);
 if position('and not removed for update' in def) = 0 then
  updated := replace(
   def,
   $old$::uuid for update$old$,
   $new$::uuid and not removed for update$new$
  );
  if updated = def then
   raise exception 'delete_promotion patch did not match save_promotion.';
  end if;
  execute updated;
 end if;
end $$;

commit;
