-- Give every CTFLY table the primary-key name used in ctfly.sql.
-- A live key still called id, or any other single primary-key name, is renamed.
-- mail_runtime and storage.buckets keep id. The phone still receives device keys as JSON id.
-- Run this in the CTFLY project. Do not run it on any other project.
begin;

do $$
declare
 item record;
 live_pk text;
 pk_count int;
 missing text := '';
 cols text;
 device_schema text;
begin
 select n.nspname into device_schema
  from pg_class c
  join pg_namespace n on n.oid=c.relnamespace
  where c.relname='staff_devices' and n.nspname in ('ctfly_private','private','public')
  order by case n.nspname when 'ctfly_private' then 0 when 'private' then 1 else 2 end
  limit 1;
 if device_schema is not null and device_schema<>'ctfly_private' then
  execute format('alter table %I.staff_devices set schema ctfly_private', device_schema);
 end if;

 for item in
  select * from (values
   ('public','profiles','profile_id'),
   ('public','User','user_id'),
   ('public','staff','staff_id'),
   ('public','ctfly_sessions','session_id'),
   ('public','resources','resource_id'),
   ('public','bookings','booking_id'),
   ('public','categories','category_id'),
   ('public','products','product_id'),
   ('public','stock_records','stock_id'),
   ('public','orders','order_id'),
   ('public','order_items','order_item_id'),
   ('public','events','event_id'),
   ('public','registrations','registration_id'),
   ('public','matches','match_id'),
   ('public','bills','bill_id'),
   ('public','booking_extensions','booking_extension_id'),
   ('public','rewards','reward_id'),
   ('public','redemptions','redeem_id'),
   ('public','points_transactions','point_id'),
   ('public','shifts','shift_id'),
   ('public','attendance','attendance_id'),
   ('public','leave_requests','leave_request_id'),
   ('public','tasks','task_id'),
   ('public','checklist','checklist_id'),
   ('public','handovers','handover_id'),
   ('public','tickets','ticket_id'),
   ('public','ticket_assignments','assignment_id'),
   ('public','requests','request_id'),
   ('public','app_feedback','feedback_id'),
   ('public','test_payments','payment_id'),
   ('public','promotions','promotion_id'),
   ('public','promo_claims','payment_id'),
   ('public','receipt_email_jobs','bill_id'),
   ('public','order_notifications','notice_id'),
   ('private','user_push_devices','installation_id'),
   ('private','order_push_jobs','order_push_job_id'),
   ('ctfly_private','staff_devices','staff_device_id'),
   ('ctfly_private','staff_device_challenges','staff_device_challenge_id')
  ) as expected(schema_name,table_name,column_name)
 loop
  if to_regclass(format('%I.%I', item.schema_name, item.table_name)) is null then
   continue;
  end if;
  if exists(
   select 1 from information_schema.columns
   where table_schema=item.schema_name and table_name=item.table_name and column_name=item.column_name
  ) then
   continue;
  end if;
  select count(*), min(a.attname) into pk_count, live_pk
   from pg_index i
   join pg_attribute a on a.attrelid=i.indrelid and a.attnum=any(i.indkey) and a.attnum>0 and not a.attisdropped
   join pg_class c on c.oid=i.indrelid
   join pg_namespace n on n.oid=c.relnamespace
   where i.indisprimary and n.nspname=item.schema_name and c.relname=item.table_name;
  if pk_count=1 and live_pk is not null and live_pk<>item.column_name then
   execute format('alter table %I.%I rename column %I to %I', item.schema_name, item.table_name, live_pk, item.column_name);
  else
   select string_agg(attname, ', ' order by attnum) into cols
    from pg_attribute a
    join pg_class c on c.oid=a.attrelid
    join pg_namespace n on n.oid=c.relnamespace
    where n.nspname=item.schema_name and c.relname=item.table_name and a.attnum>0 and not a.attisdropped;
   if item.table_name in ('staff_devices','staff_device_challenges') then
    missing := missing || format(E'\n%s.%s needs %s; columns are %s', item.schema_name, item.table_name, item.column_name, cols);
   else
    raise warning '%.% needs %; its columns are %', item.schema_name, item.table_name, item.column_name, cols;
   end if;
  end if;
 end loop;

 for item in
  select * from (values
   ('public','shifts'),
   ('public','leave_requests'),
   ('public','tasks'),
   ('public','checklist'),
   ('public','handovers'),
   ('public','handover_reads'),
   ('public','tickets'),
   ('public','ticket_assignments'),
   ('ctfly_private','staff_devices')
  ) as staff_owned(schema_name,table_name)
 loop
  if to_regclass(format('%I.%I', item.schema_name, item.table_name)) is null then continue; end if;
  if exists(select 1 from information_schema.columns where table_schema=item.schema_name and table_name=item.table_name and column_name='user_id')
     and not exists(select 1 from information_schema.columns where table_schema=item.schema_name and table_name=item.table_name and column_name='staff_id') then
   execute format('alter table %I.%I rename column user_id to staff_id', item.schema_name, item.table_name);
  end if;
 end loop;

 if missing<>'' then
  raise exception 'These tables could not be aligned:%', missing;
 end if;
end $$;

create or replace function ctfly_private.manage_staff_devices(p_owner uuid, p_operation text, p_data jsonb)
returns jsonb language plpgsql security definer set search_path = '' as $$
declare device uuid; result jsonb;
begin
 perform 1 from public.profiles p where p.profile_id=p_owner and p.active and p.role in ('staff','admin')
  and exists(select 1 from public.staff s where s.staff_id=p.profile_id) for update;
 if not found then
  raise exception 'Staff access required.';
 end if;
 if p_operation = 'register' then
  device := (p_data->>'device_id')::uuid;
  if device is null or char_length(trim(coalesce(p_data->>'staff_name',''))) not between 2 and 60 then
   raise exception 'Enter a staff name between 2 and 60 characters.';
  end if;
  if exists(select 1 from ctfly_private.staff_devices where staff_device_id=device and staff_id<>p_owner) then
   raise exception 'This device is already registered to another account.';
  end if;
  if not exists(select 1 from ctfly_private.staff_devices where staff_device_id=device and staff_id=p_owner)
   and (select count(*) from ctfly_private.staff_devices where staff_id=p_owner)>=5 then
   raise exception 'Five devices are already registered. Remove a device before adding another.';
  end if;
  insert into ctfly_private.staff_devices(staff_device_id,staff_id,staff_name,device_name,public_key)
   values(device,p_owner,trim(p_data->>'staff_name'),p_data->>'device_name',p_data->>'public_key')
   on conflict(staff_device_id) do update set staff_name=excluded.staff_name, device_name=excluded.device_name,
    public_key=excluded.public_key where staff_devices.staff_id=p_owner;
  if not found then raise exception 'This device is already registered to another account.'; end if;
  delete from ctfly_private.staff_device_challenges where device_id=device;
 elsif p_operation='remove' then
  delete from ctfly_private.staff_devices where staff_device_id=(p_data->>'device_id')::uuid and staff_id=p_owner;
 elsif p_operation<>'list' or p_operation is null then
  raise exception 'Unsupported device operation.';
 end if;
 select coalesce(jsonb_agg(jsonb_build_object('id',staff_device_id,'staff_name',staff_name,'device_name',device_name,
  'created_at',created_at,'last_used_at',last_used_at) order by created_at,staff_device_id),'[]'::jsonb)
 into result from ctfly_private.staff_devices where staff_id=p_owner;
 return jsonb_build_object('devices',result,'limit',5);
end $$;
revoke all on function ctfly_private.manage_staff_devices(uuid,text,jsonb) from public,anon,authenticated,service_role;

create or replace function public.ctfly_staff_devices(p_operation text default 'list',p_data jsonb default '{}')
returns jsonb language plpgsql security definer set search_path = '' as $$
begin
 if p_operation is null or p_operation not in ('list','remove') then
  raise exception 'Unsupported device operation.';
 end if;
 return ctfly_private.manage_staff_devices(public.ctfly_uid(),p_operation,p_data);
end
$$;
revoke all on function public.ctfly_staff_devices(text,jsonb) from public,anon;
grant execute on function public.ctfly_staff_devices(text,jsonb) to anon, authenticated;

create or replace function public.ctfly_register_staff_device(p_owner uuid,p_data jsonb)
returns jsonb language sql security definer set search_path = '' as $$
 select ctfly_private.manage_staff_devices(p_owner,'register',p_data)
$$;
revoke all on function public.ctfly_register_staff_device(uuid,jsonb) from public,anon,authenticated;
grant execute on function public.ctfly_register_staff_device(uuid,jsonb) to service_role;

create or replace function public.ctfly_staff_device_auth(p_operation text,p_device uuid,p_challenge uuid default null)
returns jsonb language plpgsql security definer set search_path = '' as $$
declare d ctfly_private.staff_devices; c ctfly_private.staff_device_challenges; email text;
begin
 select * into d from ctfly_private.staff_devices where staff_device_id=p_device for update;
 if d.staff_device_id is null or not exists(select 1 from public.profiles p where p.profile_id=d.staff_id and p.active and p.role in ('staff','admin')
  and exists(select 1 from public.staff s where s.staff_id=p.profile_id)) then
  raise exception 'Device registration is unavailable. Sign in with email and password to add this phone again.';
 end if;
 if p_operation='challenge' then
  delete from ctfly_private.staff_device_challenges where device_id=p_device and expires_at<now();
  if (select count(*) from ctfly_private.staff_device_challenges where device_id=p_device)>=10 then
   raise exception 'Too many sign-in attempts. Please wait two minutes.';
  end if;
  insert into ctfly_private.staff_device_challenges(device_id,nonce)
   values(p_device,gen_random_uuid()::text||gen_random_uuid()::text) returning * into c;
  return jsonb_build_object('challenge_id',c.staff_device_challenge_id,'nonce',c.nonce);
 elsif p_operation='consume' then
  delete from ctfly_private.staff_device_challenges where staff_device_challenge_id=p_challenge and device_id=p_device and expires_at>now() returning * into c;
  if c.staff_device_challenge_id is null then raise exception 'Fingerprint request expired. Please try again.';end if;
  select s.email into email from public.staff s where s.staff_id=d.staff_id;
  return jsonb_build_object('owner',d.staff_id,'email',email,'public_key',d.public_key,'nonce',c.nonce);
 elsif p_operation='check' then
  update ctfly_private.staff_devices set last_used_at=now() where staff_device_id=p_device;
  return jsonb_build_object('owner',d.staff_id);
 end if;
 raise exception 'Unsupported device operation.';
end $$;
revoke all on function public.ctfly_staff_device_auth(text,uuid,uuid) from public,anon,authenticated;
grant execute on function public.ctfly_staff_device_auth(text,uuid,uuid) to service_role;

commit;
