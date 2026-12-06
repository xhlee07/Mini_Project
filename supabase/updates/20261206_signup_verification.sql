-- New accounts stay unconfirmed until the mailed signup code is verified.
-- The code is issued only for the mail worker. Clients never receive it.
begin;

create or replace function public.ctfly_signup(p_email text, p_password text, p_name text, p_dob text, p_phone text) returns jsonb
language plpgsql security definer set search_path=public, extensions, pg_temp as $$
declare birthday date; pid uuid; normalized text;
begin
 normalized:=lower(btrim(p_email));
 if normalized !~ '^[^[:space:]@]+@[^[:space:]@]+\.[^[:space:]@]+$' then
  raise exception 'Enter a valid email address.';
 end if;
 if length(coalesce(p_password,''))<8 then
  raise exception 'Use at least 8 characters and match both passwords.';
 end if;
 if length(btrim(coalesce(p_name,'')))<2 or length(btrim(p_name))>80 then
  raise exception 'Enter your name.';
 end if;
 begin
  birthday:=nullif(btrim(p_dob),'')::date;
 exception when invalid_text_representation then birthday:=null; end;
 if birthday is null then
  birthday:=((current_timestamp at time zone 'Asia/Kuala_Lumpur')::date - interval '18 years')::date;
 end if;
 if birthday>(current_timestamp at time zone 'Asia/Kuala_Lumpur')::date-interval '18 years'
    or birthday<(current_timestamp at time zone 'Asia/Kuala_Lumpur')::date-interval '120 years' then
  raise exception 'You must be 18 or older. Enter a valid birth date.';
 end if;
 if exists(select 1 from public."User" where lower(email)=normalized)
    or exists(select 1 from public.staff where lower(email)=normalized) then
  raise exception 'An account with this email already exists.';
 end if;
 insert into public.profiles(name,dob,phone,role) values(btrim(p_name),birthday,coalesce(p_phone,''),'customer') returning profile_id into pid;
 update public."User" set email=normalized, password_hash=crypt(p_password, gen_salt('bf',10)),
  email_confirmed_at=null, confirmed_at=null, updated_at=now()
  where user_id=pid;
 if not found then
  insert into public."User"(user_id,email,password_hash,created_at)
   values(pid,normalized,crypt(p_password, gen_salt('bf',10)),now());
 end if;
 return jsonb_build_object('message','Check your email for your verification code.');
end $$;

create or replace function private.issue_signup(p_email text) returns jsonb
language plpgsql security definer set search_path=public, extensions, pg_temp as $$
declare pid uuid; code text;
begin
 select u.user_id into pid
  from public."User" u join public.profiles p on p.profile_id=u.user_id
  where lower(u.email)=lower(btrim(p_email)) and p.active and p.role='customer' and u.email_confirmed_at is null;
 if pid is null then return jsonb_build_object('status','absent'); end if;
 code:=lpad((mod(abs(hashtext(gen_random_uuid()::text)),1000000))::text,6,'0');
 update public."User" set recovery_code_hash=encode(digest(code||user_id::text,'sha256'),'hex'), recovery_expires=now()+interval '15 minutes' where user_id=pid;
 return jsonb_build_object('status','issued','code',code);
end $$;
revoke all on function private.issue_signup(text) from public, anon, authenticated;

create or replace function public.ctfly_issue_signup(p_email text) returns jsonb
language sql security definer set search_path=public, extensions, pg_temp as $$
 select private.issue_signup(p_email);
$$;
revoke all on function public.ctfly_issue_signup(text) from public, anon, authenticated;
do $$ begin if exists(select 1 from pg_roles where rolname='service_role') then
 grant execute on function public.ctfly_issue_signup(text) to service_role;
end if; end $$;

commit;
