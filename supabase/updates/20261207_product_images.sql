-- Public product photos. Staff upload JPEGs through the club-services function.
do $$ begin
 if to_regclass('storage.buckets') is not null then
  insert into storage.buckets(id,name,public,file_size_limit,allowed_mime_types)
  values('product-images','product-images',true,4194304,array['image/jpeg'])
  on conflict(id) do nothing;
 end if;
end $$;
