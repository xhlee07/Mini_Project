-- Let an admin delete a category only when no product still uses it.
-- Run this in the CTFLY project shfatnjwpdyxdbehvjil.
do $$
declare
 def text;
 original text;
begin
 def := pg_get_functiondef('public.ctfly_action(text,jsonb,uuid)'::regprocedure);
 original := def;
 def := replace(
  def,
  $old$'save_reward','save_category','schedule'$old$,
  $new$'save_reward','save_category','delete_category','schedule'$new$
 );
 def := replace(
  def,
  $old$when 'save_category' then p_data->>'category_id' when 'save_product'$old$,
  $new$when 'save_category' then p_data->>'category_id' when 'delete_category' then p_data->>'category_id' when 'save_product'$new$
 );
 def := replace(
  def,
  $old$elsif p_action='save_category' then
   if bid is null then insert into categories(name) values(trim(p_data->>'name'));
   else update categories set name=trim(p_data->>'name') where category_id=bid; end if;$old$,
  $new$elsif p_action='save_category' then
   if bid is null then insert into categories(name) values(trim(p_data->>'name'));
   else update categories set name=trim(p_data->>'name') where category_id=bid; end if;
  elsif p_action='delete_category' then
   if bid is null then raise exception 'Choose a category.'; end if;
   if exists(select 1 from products where category_id=bid) then raise exception 'This category still has products. Move or remove them before deleting it.'; end if;
   delete from categories where category_id=bid;
   if not found then raise exception 'Category no longer exists. Refresh the list.'; end if;
   result:=jsonb_build_object('message','Category deleted.');$new$
 );
 if def = original then
  raise exception 'delete_category patch did not match the installed ctfly_action function.';
 end if;
 execute def;
end $$;
