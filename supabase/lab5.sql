-- Выполнить после lab4.sql. Данные предыдущих лабораторных сохраняются.
begin;
alter table public.cars add column if not exists owner_id uuid references auth.users(id) on delete set null;
alter table public.cars add column if not exists request_id uuid;
alter table public.cars add column if not exists production_year integer;
alter table public.cars add column if not exists mileage integer;
alter table public.cars add column if not exists photo_paths text[] not null default '{}';
-- Разные владельцы могут сдавать автомобили одной модели.
alter table public.cars drop constraint if exists cars_brand_model_key;
create unique index if not exists drivenext_car_request on public.cars(owner_id,request_id);
-- Скрытые черновики доступны только владельцу. Каталог по-прежнему фильтрует available.
drop policy if exists drivenext_cars_read on public.cars;
create policy drivenext_cars_read on public.cars for select to authenticated using (available or owner_id=(select auth.uid()));
-- Только фотографии автомобилей: документы остаются в отдельном закрытом bucket.
insert into storage.buckets(id,name,public,file_size_limit,allowed_mime_types)
values('drivenext-cars','drivenext-cars',true,6291456,array['image/jpeg'])
on conflict(id) do update set public=true,file_size_limit=6291456,allowed_mime_types=array['image/jpeg'];
drop policy if exists drivenext_car_photo_read on storage.objects;
create policy drivenext_car_photo_read on storage.objects for select to authenticated using(bucket_id='drivenext-cars');
drop policy if exists drivenext_car_photo_insert on storage.objects;
create policy drivenext_car_photo_insert on storage.objects for insert to authenticated with check(bucket_id='drivenext-cars' and (storage.foldername(name))[1]=(select auth.uid())::text);
drop policy if exists drivenext_car_photo_update on storage.objects;
create policy drivenext_car_photo_update on storage.objects for update to authenticated using(bucket_id='drivenext-cars' and (storage.foldername(name))[1]=(select auth.uid())::text) with check(bucket_id='drivenext-cars' and (storage.foldername(name))[1]=(select auth.uid())::text);
create or replace function public.drivenext_save_car_draft(p_request uuid,p_address text,p_year integer,p_brand text,p_model text,p_transmission text,p_mileage integer,p_description text,p_price integer,p_fuel text)
returns bigint language plpgsql security definer set search_path='' as $$
declare u uuid := auth.uid(); car_id bigint;
begin
 if u is null or p_request is null or not exists(select 1 from public.profiles where id=u and registration_complete) then raise exception 'INVALID_OWNER'; end if;
 if coalesce(char_length(trim(p_address)),0) not between 1 and 300 or coalesce(p_year,0) not between 1886 and extract(year from now())::integer
 or coalesce(char_length(trim(p_brand)),0) not between 1 and 80 or coalesce(char_length(trim(p_model)),0) not between 1 and 80
 or coalesce(p_transmission,'') not in ('AT','MT','CVT','AMT') or coalesce(p_mileage,-1) not between 0 and 5000000
 or coalesce(char_length(trim(p_description)),0) not between 1 and 2000 or coalesce(p_price,0) not between 1 and 1000000
 or coalesce(p_fuel,'') not in ('Бензин','Дизель','Гибрид','Электро') then raise exception 'INVALID_CAR'; end if;
 insert into public.cars(owner_id,request_id,address,production_year,brand,model,transmission,mileage,description,daily_price,fuel,image_key,available)
 values(u,p_request,trim(p_address),p_year,trim(p_brand),trim(p_model),p_transmission,p_mileage,trim(p_description),p_price,p_fuel,'sedan_black',false)
 on conflict(owner_id,request_id) do update set address=excluded.address,production_year=excluded.production_year,brand=excluded.brand,model=excluded.model,transmission=excluded.transmission,mileage=excluded.mileage,description=excluded.description,daily_price=excluded.daily_price,fuel=excluded.fuel where not cars.available
 returning id into car_id;
 if car_id is null then select id into car_id from public.cars where owner_id=u and request_id=p_request; end if;
 return car_id;
end; $$;
create or replace function public.drivenext_publish_car(p_request uuid,p_photos text[])
returns bigint language plpgsql security definer set search_path='' as $$
declare u uuid := auth.uid(); c public.cars%rowtype; p text; i integer:=0;
begin
 if u is null or p_request is null then raise exception 'INVALID_OWNER'; end if;
 select * into c from public.cars where owner_id=u and request_id=p_request for update;
 if c.id is null then raise exception 'INVALID_CAR'; end if;
 if c.available then return c.id; end if;
 if coalesce(cardinality(p_photos),0) not between 1 and 5 then raise exception 'INVALID_PHOTOS'; end if;
 foreach p in array p_photos loop
   if p is distinct from (u::text || '/' || p_request::text || '/' || i::text || '.jpg') or not exists(select 1 from storage.objects where bucket_id='drivenext-cars' and name=p) then raise exception 'INVALID_PHOTOS'; end if;
   i:=i+1;
 end loop;
 update public.cars set photo_paths=p_photos,image_key='photo:'||p_photos[1],available=true where id=c.id;
 return c.id;
end; $$;
revoke all on function public.drivenext_save_car_draft(uuid,text,integer,text,text,text,integer,text,integer,text) from public,anon,authenticated;
revoke all on function public.drivenext_publish_car(uuid,text[]) from public,anon,authenticated;
grant execute on function public.drivenext_save_car_draft(uuid,text,integer,text,text,text,integer,text,integer,text) to authenticated;
grant execute on function public.drivenext_publish_car(uuid,text[]) to authenticated;
commit;
