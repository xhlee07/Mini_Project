-- Recovery codes are issued for the mail worker only. Clients never receive the code.
begin;

create or replace function private.issue_recovery(p_email text) returns jsonb
language plpgsql security definer set search_path=public, extensions, pg_temp as $$
declare rec record; code text;
begin
 begin
  select * into strict rec from (
   select u.user_id as profile_id, 'customer' as kind
    from public."User" u join public.profiles p on p.profile_id=u.user_id
    where lower(u.email)=lower(btrim(p_email)) and p.active
   union all
   select s.staff_id, 'staff'
    from public.staff s join public.profiles p on p.profile_id=s.staff_id
    where lower(s.email)=lower(btrim(p_email)) and p.active
  ) accounts;
 exception when no_data_found or too_many_rows then
  return jsonb_build_object('status','absent');
 end;
 code:=lpad((mod(abs(hashtext(gen_random_uuid()::text)),1000000))::text,6,'0');
 if rec.kind='customer' then
  update public."User" set recovery_code_hash=encode(digest(code||user_id::text,'sha256'),'hex'), recovery_expires=now()+interval '15 minutes' where user_id=rec.profile_id;
 else
  update public.staff set recovery_code_hash=encode(digest(code||staff_id::text,'sha256'),'hex'), recovery_expires=now()+interval '15 minutes' where staff_id=rec.profile_id;
 end if;
 return jsonb_build_object('status','issued','code',code);
end $$;
revoke all on function private.issue_recovery(text) from public, anon, authenticated;

create or replace function public.ctfly_issue_recovery(p_email text) returns jsonb
language sql security definer set search_path=public, extensions, pg_temp as $$
 select private.issue_recovery(p_email);
$$;
revoke all on function public.ctfly_issue_recovery(text) from public, anon, authenticated;
do $$ begin if exists(select 1 from pg_roles where rolname='service_role') then
 grant execute on function public.ctfly_issue_recovery(text) to service_role;
end if; end $$;

create or replace function public.ctfly_recover(p_email text) returns jsonb
language plpgsql security definer set search_path=public, extensions, pg_temp as $$
begin
 perform private.issue_recovery(p_email);
 return jsonb_build_object('message','If an account exists, a recovery code has been prepared.');
end $$;

commit;
