-- Unique customer names and phone numbers, and a stronger password.
-- Apply this on a database that already ran 20261206_signup_verification.sql.
begin;

create or replace function public.guard_profile_identity() returns trigger
language plpgsql security definer set search_path=public, pg_temp as $$
begin
 new.name:=btrim(new.name);
 new.phone:=btrim(coalesce(new.phone,''));
 if new.role='customer' and (length(new.name)<2 or length(new.name)>80) then
  raise exception 'Enter your name.';
 end if;
 if new.role='customer' and new.phone='' then
  raise exception 'Enter your phone number.';
 end if;
 if new.phone<>'' and new.phone !~ '^[0-9]{10,11}$' then
  raise exception 'Enter a phone number of 10 or 11 digits.';
 end if;
 if new.name<>'' and exists(select 1 from public.profiles where profile_id is distinct from new.profile_id and btrim(name)=new.name) then
  raise exception 'This name is already registered.';
 end if;
 if new.phone<>'' and exists(select 1 from public.profiles where profile_id is distinct from new.profile_id and lower(btrim(phone))=lower(new.phone)) then
  raise exception 'This phone number is already registered.';
 end if;
 return new;
end $$;
revoke all on function public.guard_profile_identity() from public, anon, authenticated;
drop trigger if exists guard_profile_identity on public.profiles;
create trigger guard_profile_identity
 before insert or update of name, phone, role on public.profiles
 for each row execute function public.guard_profile_identity();

create or replace function public.ctfly_signup(p_email text, p_password text, p_name text, p_dob text, p_phone text) returns jsonb
language plpgsql security definer set search_path=public, extensions, pg_temp as $$
declare birthday date; pid uuid; normalized text;
begin
 normalized:=lower(btrim(p_email));
 if normalized !~ '^[^[:space:]@]+@[^[:space:]@]+\.[^[:space:]@]+$' then
  raise exception 'Enter a valid email address.';
 end if;
 if length(coalesce(p_password,''))<8
    or p_password !~ '[A-Z]'
    or p_password !~ '[a-z]'
    or p_password !~ '[^A-Za-z0-9[:space:]]' then
  raise exception 'Password must be at least 8 characters and include uppercase, lowercase, and a special character.';
 end if;
 if length(btrim(coalesce(p_name,'')))<2 or length(btrim(p_name))>80 then
  raise exception 'Enter your name.';
 end if;
 if exists(select 1 from public.profiles where btrim(name)=btrim(p_name)) then
  raise exception 'This name is already registered.';
 end if;
 if btrim(coalesce(p_phone,''))='' then
  raise exception 'Enter your phone number.';
 end if;
 if btrim(p_phone) !~ '^[0-9]{10,11}$' then
  raise exception 'Enter a phone number of 10 or 11 digits.';
 end if;
 if exists(select 1 from public.profiles where lower(btrim(phone))=lower(btrim(p_phone))) then
  raise exception 'This phone number is already registered.';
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
 insert into public.profiles(name,dob,phone,role) values(btrim(p_name),birthday,btrim(p_phone),'customer') returning profile_id into pid;
 update public."User" set email=normalized, password_hash=crypt(p_password, gen_salt('bf',10)),
  email_confirmed_at=null, confirmed_at=null, updated_at=now()
  where user_id=pid;
 if not found then
  insert into public."User"(user_id,email,password_hash,created_at)
   values(pid,normalized,crypt(p_password, gen_salt('bf',10)),now());
 end if;
 return jsonb_build_object('message','Check your email for your verification code.');
end $$;

create or replace function public.ctfly_new_password(p_password text) returns jsonb
language plpgsql security definer set search_path=public, extensions, pg_temp as $$
declare uid uuid; hashed text; changed boolean:=false;
begin
 uid:=public.ctfly_uid();
 if uid is null then raise exception 'Please sign in.'; end if;
 if length(coalesce(p_password,''))<8
    or p_password !~ '[A-Z]'
    or p_password !~ '[a-z]'
    or p_password !~ '[^A-Za-z0-9[:space:]]' then
  raise exception 'Password must be at least 8 characters and include uppercase, lowercase, and a special character.';
 end if;
 hashed:=crypt(p_password, gen_salt('bf',10));
 update public."User" set password_hash=hashed, recovery_code_hash=null, recovery_expires=null, updated_at=now() where user_id=uid;
 if found then changed:=true; end if;
 update public.staff set password_hash=hashed, recovery_code_hash=null, recovery_expires=null, updated_at=now() where staff_id=uid;
 if found then changed:=true; end if;
 if not changed then raise exception 'Please sign in.'; end if;
 return jsonb_build_object('message','Password saved');
end $$;

drop function if exists public.ctfly_issue_signup(text);
create or replace function public.ctfly_issue_signup(p_email text, p_password text default null, p_name text default null, p_dob text default null, p_phone text default null) returns jsonb
language plpgsql security definer set search_path=public, extensions, pg_temp as $$
begin
 if coalesce(p_password,'')<>'' then
  perform public.ctfly_signup(p_email, p_password, coalesce(p_name,''), coalesce(p_dob,''), coalesce(p_phone,''));
 end if;
 return private.issue_signup(p_email);
end $$;
revoke all on function public.ctfly_issue_signup(text, text, text, text, text) from public, anon, authenticated;
do $$ begin if exists(select 1 from pg_roles where rolname='service_role') then
 grant execute on function public.ctfly_issue_signup(text, text, text, text, text) to service_role;
end if; end $$;

commit;
