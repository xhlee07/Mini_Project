-- The admin delete button removes a reward from the manager list.
-- Past redemptions keep their copied reward name.
-- Run this in the CTFLY project shfatnjwpdyxdbehvjil.
begin;

alter table public.rewards add column if not exists removed boolean not null default false;

drop index if exists public.rewards_name_similar;
create unique index rewards_name_similar on public.rewards (lower(btrim(name))) where not removed;

create or replace function public.guard_catalog_name() returns trigger
language plpgsql set search_path=public, pg_temp as $$
declare taken boolean:=false; label text;
begin
 new.name:=btrim(coalesce(new.name,''));
 if tg_table_name='categories' then
  label:='Category name';
  select exists(select 1 from public.categories where category_id is distinct from new.category_id and lower(btrim(name))=lower(new.name)) into taken;
 elsif tg_table_name='products' then
  label:='Product name';
  select exists(select 1 from public.products where product_id is distinct from new.product_id and lower(btrim(name))=lower(new.name)) into taken;
 else
  label:='Reward name';
  select exists(select 1 from public.rewards where reward_id is distinct from new.reward_id and not removed and lower(btrim(name))=lower(new.name)) into taken;
 end if;
 if taken then raise exception '%: this name or code is already in use. Choose another.', label; end if;
 return new;
end $$;

do $$
declare def text;
begin
 def := pg_get_functiondef('public.ctfly_action(text,jsonb,uuid)'::regprocedure);
 if position('delete_reward' in def) = 0 then
  if position($old$'save_reward','save_category'$old$ in def) = 0 then
   raise exception 'delete_reward patch did not match the installed ctfly_action function.';
  end if;
  def := replace(def, $old$'save_reward','save_category'$old$, $new$'save_reward','delete_reward','save_category'$new$);
  def := replace(
   def,
   $old$when 'save_reward' then p_data->>'reward_id'$old$,
   $new$when 'save_reward' then p_data->>'reward_id' when 'delete_reward' then p_data->>'reward_id'$new$
  );
  if position('btrim(p_data->>''name''),(p_data->>''points'')::int,(p_data->>''stock'')::int' in def) > 0 then
   def := replace(
    def,
    $old$where reward_id=bid; end if;
  elsif p_action='schedule' then$old$,
    $new$where reward_id=bid and not removed; end if;
  elsif p_action='delete_reward' then
   if bid is null then raise exception 'Choose a reward.'; end if;
   update rewards set removed=true, active=false where reward_id=bid and not removed;
   if not found then raise exception 'Reward no longer exists. Refresh the list.'; end if;
   result:=jsonb_build_object('message','Reward deleted.');
  elsif p_action='schedule' then$new$
   );
  else
   def := replace(
    def,
    $old$else update rewards set name=p_data->>'name',points=(p_data->>'points')::int,stock=(p_data->>'stock')::int,active=(p_data->>'active')::boolean where reward_id=bid; end if;$old$,
    $new$else update rewards set name=p_data->>'name',points=(p_data->>'points')::int,stock=(p_data->>'stock')::int,active=(p_data->>'active')::boolean where reward_id=bid and not removed; end if;
  elsif p_action='delete_reward' then
   if bid is null then raise exception 'Choose a reward.'; end if;
   update rewards set removed=true, active=false where reward_id=bid and not removed;
   if not found then raise exception 'Reward no longer exists. Refresh the list.'; end if;
   result:=jsonb_build_object('message','Reward deleted.');$new$
   );
  end if;
  if position('delete_reward' in def) = 0 or position('set removed=true' in def) = 0 then
   raise exception 'delete_reward patch did not match the installed save_reward branch.';
  end if;
 end if;
 execute def;

 def := pg_get_functiondef('public.ctfly_catalog()'::regprocedure);
 def := replace(def, 'from rewards r where active)', 'from rewards r where active and not removed)');
 execute def;

 def := pg_get_functiondef('public.ctfly_snapshot()'::regprocedure);
 def := replace(def, 'from rewards r)', 'from rewards r where not removed)');
 def := replace(def, 'from rewards r where active)', 'from rewards r where active and not removed)');
 execute def;
end $$;

commit;
