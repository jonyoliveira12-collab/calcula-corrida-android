begin;
-- Optional shared mode. Existing channels remain live until their owner enables recordings.
create table jd_px.voice_settings(channel uuid primary key references jd_px.channels(id) on delete cascade,enabled boolean not null default false,updated_at timestamptz not null default clock_timestamp());
create table jd_px.voice_clips(
 id uuid primary key default gen_random_uuid(),channel uuid not null references jd_px.channels(id) on delete cascade,
 owner uuid not null references auth.users(id) on delete cascade,auth_session uuid not null,nonce uuid not null,
 sequence bigint generated always as identity unique,
 state text not null default 'recording' check(state in('recording','ready','published','cancelled','deleted')),
 created_at timestamptz not null default clock_timestamp(),updated_at timestamptz not null default clock_timestamp(),
 lease_expires timestamptz not null default clock_timestamp()+interval '2 minutes',expires_at timestamptz not null default clock_timestamp()+interval '7 days',
 duration_ms integer check(duration_ms between 250 and 61000),bytes integer check(bytes between 1 and 1048576),sha256 text check(sha256 ~ '^[a-f0-9]{64}$'),published_at timestamptz,
 unique(owner,auth_session,nonce)
);
create index voice_clips_channel_sequence on jd_px.voice_clips(channel,sequence);
create index voice_clips_owner_created on jd_px.voice_clips(owner,created_at desc);
create index voice_clips_expiry on jd_px.voice_clips(expires_at);
create index voice_clips_pending on jd_px.voice_clips(channel,sequence)where state='recording';
alter table jd_px.voice_settings enable row level security;
alter table jd_px.voice_clips enable row level security;
revoke all on jd_px.voice_settings,jd_px.voice_clips from public,anon,authenticated;
insert into storage.buckets(id,name,public,file_size_limit,allowed_mime_types) values('jd-px-voice','jd-px-voice',false,1048576,array['audio/mp4']);
-- Restrictive guard leaves other buckets unchanged and defeats unrelated broad permissive policies.
create policy jd_px_voice_proxy_only on storage.objects as restrictive for all to anon,authenticated using(bucket_id<>'jd-px-voice')with check(bucket_id<>'jd-px-voice');
-- Files are proxied only after a fresh membership/session check.
create function jd_px.promote_voice(c uuid)returns void language plpgsql security definer set search_path='' as $$
begin
 update jd_px.voice_clips set state='cancelled',updated_at=clock_timestamp() where channel=c and state='recording' and lease_expires<=clock_timestamp();
 update jd_px.voice_clips x set state='published',published_at=clock_timestamp(),updated_at=clock_timestamp()
 where x.channel=c and x.state='ready' and x.expires_at>clock_timestamp()
 and not exists(select 1 from jd_px.voice_clips earlier where earlier.channel=c and earlier.sequence<x.sequence and earlier.state='recording');
end;$$;
revoke all on function jd_px.promote_voice(uuid)from public,anon,authenticated;
create function public.jd_px_voice(p_action text,p_user uuid default null,p_session uuid default null,p_data jsonb default '{}'::jsonb)returns jsonb
language plpgsql security definer set search_path='' as $$
declare c uuid;v_id uuid;n uuid;v_clip jd_px.voice_clips%rowtype;answer jsonb;rows_json jsonb;enabled_now boolean;is_owner boolean;before_seq bigint;after_seq bigint;limit_n int;cutoff timestamptz:=clock_timestamp();digest text;duration_n int;size_n int;
begin
 if coalesce(auth.jwt()->>'role','')<>'service_role' then raise exception 'Acesso indisponível' using errcode='42501';end if;
 if p_action='purge_list' then
  return jsonb_build_object('clips',coalesce((select jsonb_agg(jsonb_build_object('id',id,'path',path))from(
   select id,channel::text||'/'||id::text||'.m4a' as path from jd_px.voice_clips where expires_at<cutoff-interval '2 minutes' or(state in('cancelled','deleted')and updated_at<cutoff-interval '2 minutes')
   union all select null::uuid,o.name from storage.objects o where o.bucket_id='jd-px-voice'and o.created_at<cutoff-interval '2 minutes'and not exists(select 1 from jd_px.voice_clips v where o.name=v.channel::text||'/'||v.id::text||'.m4a') limit 100
  )t),'[]'::jsonb));
 elsif p_action='purge_done' then
  delete from jd_px.voice_clips where id=(p_data->>'clip')::uuid and(expires_at<cutoff-interval '2 minutes' or(state in('cancelled','deleted')and updated_at<cutoff-interval '2 minutes'));return jsonb_build_object('ok',true);
 end if;
 c:=(p_data->>'channel')::uuid;
 if p_user is null or p_session is null or not exists(select 1 from auth.sessions where id=p_session and user_id=p_user and(not_after is null or not_after>cutoff)) or not jd_px.allowed(c,p_user)then raise exception 'Acesso encerrado' using errcode='42501';end if;
 select owner=p_user into is_owner from jd_px.channels where id=c;
 select coalesce((select enabled from jd_px.voice_settings where channel=c),false)into enabled_now;
 if p_action='mode' then return jsonb_build_object('enabled',enabled_now,'owner',is_owner,'retention_days',7,'max_duration_ms',60000);end if;
 perform pg_advisory_xact_lock(hashtextextended(c::text,83));
 perform jd_px.promote_voice(c);
 if p_action='set_mode' then
  if not is_owner then raise exception 'Somente quem criou o canal pode mudar o modo' using errcode='42501';end if;
  if jsonb_typeof(p_data->'enabled')is distinct from 'boolean' then raise exception 'Modo inválido' using errcode='22023';end if;
  if enabled_now is distinct from (p_data->>'enabled')::boolean then
   insert into jd_px.voice_settings(channel,enabled)values(c,(p_data->>'enabled')::boolean)on conflict(channel)do update set enabled=excluded.enabled,updated_at=cutoff;
   update jd_px.voice_clips set state='cancelled',updated_at=cutoff where channel=c and state='recording';
   perform jd_px.rotate_room(c);
  end if;
  return jsonb_build_object('ok',true,'enabled',(p_data->>'enabled')::boolean);
 elsif p_action='reserve' then
  if not enabled_now then raise exception 'Ative o modo de áudios gravados' using errcode='22023';end if;
  n:=(p_data->>'nonce')::uuid;
  select * into v_clip from jd_px.voice_clips where owner=p_user and auth_session=p_session and nonce=n;
  if found then
   if v_clip.channel<>c or v_clip.state in('cancelled','deleted')or v_clip.expires_at<=cutoff then raise exception 'Gravação expirada. Grave novamente.' using errcode='22023';end if;
   return jsonb_build_object('id',v_clip.id,'sequence',v_clip.sequence,'lease_expires',v_clip.lease_expires,'done',v_clip.state in('ready','published'));
  end if;
  perform pg_advisory_xact_lock(hashtextextended(p_user::text,84));
  if(select count(*)from jd_px.voice_clips where owner=p_user and created_at>cutoff-interval '1 minute')>=30 then raise exception 'Aguarde um pouco antes de gravar outro áudio.' using errcode='22023';end if;
  if exists(select 1 from jd_px.voice_clips where owner=p_user and auth_session=p_session and state='recording')then raise exception 'Conclua a gravação atual.' using errcode='22023';end if;
  insert into jd_px.voice_clips(channel,owner,auth_session,nonce)values(c,p_user,p_session,n)returning * into v_clip;
  return jsonb_build_object('id',v_clip.id,'sequence',v_clip.sequence,'lease_expires',v_clip.lease_expires);
 elsif p_action in('prepare_upload','finish','cancel','delete','media')then
  v_id:=(p_data->>'clip')::uuid;select * into v_clip from jd_px.voice_clips where id=v_id and channel=c for update;
  if not found then raise exception 'Áudio indisponível' using errcode='42501';end if;
  if p_action='delete' then
   if v_clip.owner<>p_user and not is_owner then raise exception 'Acesso indisponível' using errcode='42501';end if;
   update jd_px.voice_clips set state='deleted',updated_at=cutoff where id=v_id;perform jd_px.promote_voice(c);return jsonb_build_object('ok',true);
  elsif p_action='media' then
   if v_clip.state<>'published' or v_clip.expires_at<=cutoff then raise exception 'Áudio indisponível' using errcode='42501';end if;
   return jsonb_build_object('path',c::text||'/'||v_id::text||'.m4a','sha256',v_clip.sha256,'bytes',v_clip.bytes,'duration_ms',v_clip.duration_ms);
  end if;
  if v_clip.owner<>p_user or v_clip.auth_session<>p_session then raise exception 'Acesso indisponível' using errcode='42501';end if;
  if p_action='cancel' then
   if v_clip.state='recording'then update jd_px.voice_clips set state='cancelled',updated_at=cutoff where id=v_id;end if;
   perform jd_px.promote_voice(c);return jsonb_build_object('ok',true);
  end if;
  if not enabled_now or v_clip.expires_at<=cutoff or v_clip.state in('cancelled','deleted')then raise exception 'Gravação indisponível' using errcode='22023';end if;
  if v_clip.state='recording'and v_clip.lease_expires<=cutoff then raise exception 'Gravação expirada' using errcode='22023';end if;
  digest:=p_data->>'sha256';duration_n:=(p_data->>'duration_ms')::int;size_n:=(p_data->>'bytes')::int;
  if digest is null or digest!~'^[a-f0-9]{64}$'or duration_n is null or duration_n not between 250 and 61000 or size_n is null or size_n not between 1 and 1048576 then raise exception 'Arquivo inválido' using errcode='22023';end if;
  if v_clip.sha256 is not null and(v_clip.sha256<>digest or v_clip.duration_ms<>duration_n or v_clip.bytes<>size_n)then raise exception 'O áudio já foi registrado com outro conteúdo' using errcode='22023';end if;
  if p_action='prepare_upload'then
   update jd_px.voice_clips set sha256=digest,duration_ms=duration_n,bytes=size_n,updated_at=cutoff where id=v_id;
   return jsonb_build_object('path',c::text||'/'||v_id::text||'.m4a','done',v_clip.state in('ready','published'));
  end if;
  if v_clip.sha256 is null then raise exception 'Arquivo não enviado' using errcode='22023';end if;
  if v_clip.state='recording'then update jd_px.voice_clips set state='ready',updated_at=cutoff where id=v_id;end if;
  perform jd_px.promote_voice(c);return jsonb_build_object('ok',true,'id',v_id,'sequence',v_clip.sequence);
 elsif p_action in('history','poll')then
  limit_n:=least(100,greatest(1,coalesce((p_data->>'limit')::int,50)));before_seq:=coalesce((p_data->>'before')::bigint,9223372036854775807);after_seq:=coalesce((p_data->>'after')::bigint,0);
  if p_action='poll'then
   select coalesce(jsonb_agg(x order by(x->>'sequence')::bigint),'[]'::jsonb)into rows_json from(select jsonb_build_object('id',v.id,'sequence',v.sequence,'owner',v.owner,'name',coalesce(p.name,'Motorista'),'created_at',v.created_at,'duration_ms',v.duration_ms,'sha256',v.sha256) x from jd_px.voice_clips v left join jd_social.people p on p.user_id=v.owner where v.channel=c and v.state='published'and v.expires_at>cutoff and v.sequence>after_seq order by v.sequence limit limit_n)t;
  else
   select coalesce(jsonb_agg(x order by(x->>'sequence')::bigint),'[]'::jsonb)into rows_json from(select jsonb_build_object('id',v.id,'sequence',v.sequence,'owner',v.owner,'name',coalesce(p.name,'Motorista'),'created_at',v.created_at,'duration_ms',v.duration_ms,'sha256',v.sha256) x from jd_px.voice_clips v left join jd_social.people p on p.user_id=v.owner where v.channel=c and v.state='published'and v.expires_at>cutoff and v.sequence<before_seq order by v.sequence desc limit limit_n)t;
  end if;
  return jsonb_build_object('enabled',enabled_now,'clips',rows_json,'tip',coalesce((select max(sequence)from jd_px.voice_clips where channel=c and state='published'and expires_at>cutoff),0),'waiting',exists(select 1 from jd_px.voice_clips where channel=c and state='recording'),'owner',is_owner);
 end if;
 raise exception 'Ação inválida' using errcode='22023';
end;$$;
revoke all on function public.jd_px_voice(text,uuid,uuid,jsonb)from public,anon,authenticated;
grant execute on function public.jd_px_voice(text,uuid,uuid,jsonb)to service_role;
create function jd_px.enqueue_voice_retention()returns void language plpgsql security definer set search_path='' as $$
declare secret text;
begin
 select decrypted_secret into secret from vault.decrypted_secrets where name='jd_px_hook';
 if secret is not null then perform net.http_post(url:='https://hyoaomusfpeccdchgoik.supabase.co/functions/v1/jd-px-voice',headers:=jsonb_build_object('Content-Type','application/json','X-PX-Voice-Hook',secret),body:='{}'::jsonb,timeout_milliseconds:=15000);end if;
end;$$;
revoke all on function jd_px.enqueue_voice_retention()from public,anon,authenticated;
select cron.schedule('jd-px-voice-retention','*/5 * * * *','select jd_px.enqueue_voice_retention()');
commit;
