import {audioDurationMs} from './mp4.ts';
const url=Deno.env.get('SUPABASE_URL')!,key=Deno.env.get('SUPABASE_SERVICE_ROLE_KEY')!;
const baseHeaders={'Cache-Control':'private, no-store','X-Content-Type-Options':'nosniff','Vary':'Authorization'};
const json=(status:number,data:unknown)=>new Response(JSON.stringify(data),{status,headers:{...baseHeaders,'Content-Type':'application/json'}});
const uuid=(v:unknown)=>typeof v==='string'&&/^[a-f0-9]{8}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{12}$/i.test(v);
const authHeaders={Authorization:'Bearer '+key,apikey:key,'Content-Type':'application/json'};
class Fault extends Error{constructor(readonly status:number,message:string){super(message)}}
const identities=new Map<string,{id:string,session:string,expires:number}>();
async function identity(auth:string){
 const cached=identities.get(auth);if(cached&&cached.expires>Date.now())return cached;
 let claims;try{claims=JSON.parse(atob(auth.slice(7).split('.')[1].replace(/-/g,'+').replace(/_/g,'/')));}catch{throw new Fault(401,'Entre novamente para usar os áudios.');}
 if(!uuid(claims.sub)||!uuid(claims.session_id)||!Number.isFinite(claims.exp)||claims.exp*1000<=Date.now())throw new Fault(401,'Entre novamente para usar os áudios.');
 const r=await fetch(url+'/auth/v1/user',{headers:{Authorization:auth,apikey:key},signal:AbortSignal.timeout(6000)});if(!r.ok)throw new Fault(401,'Entre novamente.');const u=await r.json();if(u.id!==claims.sub)throw new Fault(401,'Entre novamente.');
 const value={id:u.id,session:claims.session_id,expires:Math.min(Date.now()+30000,claims.exp*1000)};if(identities.size>=128)identities.delete(identities.keys().next().value!);identities.set(auth,value);return value;
}
async function rpc(action:string,user:string|null,session:string|null,data:unknown={}){
 const r=await fetch(url+'/rest/v1/rpc/jd_px_voice',{method:'POST',headers:authHeaders,body:JSON.stringify({p_action:action,p_user:user,p_session:session,p_data:data}),signal:AbortSignal.timeout(8000)});const result=await r.json();
 if(!r.ok)throw new Fault(result.code==='42501'?403:['22023','22P02','22003'].includes(result.code)?400:503,result.code==='42501'?'Seu acesso ao canal foi encerrado.':result.code==='22023'?result.message:'Não foi possível acessar os áudios.');return result;
}
async function bodyBytes(req:Request,limit:number){
 if(Number(req.headers.get('content-length')||0)>limit)throw new Fault(413,'Arquivo muito grande.');
 const reader=req.body?.getReader();if(!reader)return new Uint8Array();const chunks:Uint8Array[]=[];let size=0;
 try{while(true){const {done,value}=await reader.read();if(done)break;size+=value.length;if(size>limit){await reader.cancel();throw new Fault(413,'Pedido muito grande.');}chunks.push(value);}}finally{reader.releaseLock();}
 const out=new Uint8Array(size);let offset=0;for(const chunk of chunks){out.set(chunk,offset);offset+=chunk.length;}return out;
}
async function objectGet(path:string){
 const r=await fetch(url+'/storage/v1/object/authenticated/jd-px-voice/'+path,{headers:authHeaders,signal:AbortSignal.timeout(10000)});if(!r.ok)throw new Fault(404,'Áudio indisponível.');const data=new Uint8Array(await r.arrayBuffer());if(data.length>1048576)throw new Fault(413,'Arquivo muito grande.');return data;
}
async function retired(channel:string){
 const r=await fetch(url+'/rest/v1/rpc/jd_px',{method:'POST',headers:authHeaders,body:JSON.stringify({p_action:'inspect',p_user:null,p_session:null,p_data:{channel}}),signal:AbortSignal.timeout(8000)});if(!r.ok)throw Error('retired');const state=await r.json();
 const ws=new URL(Deno.env.get('LIVEKIT_URL')||'');if(ws.protocol!=='wss:'||!ws.hostname.endsWith('.livekit.cloud'))throw Error('voice-config');
 const secret=Deno.env.get('LIVEKIT_API_SECRET')!,api=Deno.env.get('LIVEKIT_API_KEY')!,now=Math.floor(Date.now()/1000),enc=new TextEncoder();
 const b64=(b:Uint8Array)=>btoa(String.fromCharCode(...b)).replace(/=/g,'').replace(/\+/g,'-').replace(/\//g,'_');const part=(data:unknown)=>b64(enc.encode(JSON.stringify(data)));
 for(const id of state.retired||[]){
  const value=part({alg:'HS256',typ:'JWT'})+'.'+part({iss:api,nbf:now-5,exp:now+60,video:{roomCreate:true}});const signing=await crypto.subtle.importKey('raw',enc.encode(secret),{name:'HMAC',hash:'SHA-256'},false,['sign']);const token=value+'.'+b64(new Uint8Array(await crypto.subtle.sign('HMAC',signing,enc.encode(value))));
  const closed=await fetch('https://'+ws.host+'/twirp/livekit.RoomService/DeleteRoom',{method:'POST',headers:{Authorization:'Bearer '+token,'Content-Type':'application/json'},body:JSON.stringify({room:'jdpx-'+id}),signal:AbortSignal.timeout(5000)});
  if(!closed.ok&&closed.status!==404)throw Error('voice-close');
  await fetch(url+'/rest/v1/rpc/jd_px',{method:'POST',headers:authHeaders,body:JSON.stringify({p_action:'retired_done',p_user:null,p_session:null,p_data:{channel,room_key:id}}),signal:AbortSignal.timeout(5000)});
 }
}
Deno.serve(async req=>{
 if(req.method!=='POST')return json(405,{error:'Método indisponível.'});
 try{
  const hook=req.headers.get('X-PX-Voice-Hook');if(hook){
   const check=await fetch(url+'/rest/v1/rpc/jd_px',{method:'POST',headers:authHeaders,body:JSON.stringify({p_action:'hook_check',p_user:null,p_session:null,p_data:{nonce:hook}})});if(hook.length!==64||!check.ok||!(await check.json()).ok)return json(403,{error:'Acesso indisponível.'});
   const list=await rpc('purge_list',null,null);let failed=0;
   for(const clip of list.clips){const deleted=await fetch(url+'/storage/v1/object/jd-px-voice',{method:'DELETE',headers:authHeaders,body:JSON.stringify({prefixes:[clip.path]}),signal:AbortSignal.timeout(5000)});if(deleted.ok||deleted.status===404)await rpc('purge_done',null,null,{clip:clip.id});else failed++;}
   return json(failed?503:200,{ok:!failed});
  }
  const auth=req.headers.get('Authorization')||'';if(!/^Bearer \S+$/.test(auth))throw new Fault(401,'Entre novamente para usar os áudios.');const user=await identity(auth);
  if(req.headers.get('X-PX-Voice-Action')==='upload'){
   const channel=req.headers.get('X-PX-Channel'),clip=req.headers.get('X-PX-Clip');if(!uuid(channel)||!uuid(clip))throw new Fault(400,'Áudio inválido.');
   const bytes=await bodyBytes(req,1048576);let duration:number;try{duration=audioDurationMs(bytes);}catch{throw new Fault(400,'Envie um áudio AAC de até um minuto.');}
   const sha256=Array.from(new Uint8Array(await crypto.subtle.digest('SHA-256',bytes))).map(x=>x.toString(16).padStart(2,'0')).join('');
   const data={channel,clip,bytes:bytes.length,duration_ms:duration,sha256};const prepared=await rpc('prepare_upload',user.id,user.session,data);
   if(!prepared.done){
    const stored=await fetch(url+'/storage/v1/object/jd-px-voice/'+prepared.path,{method:'POST',headers:{...authHeaders,'Content-Type':'audio/mp4','x-upsert':'false'},body:bytes,signal:AbortSignal.timeout(10000)});
    if(!stored.ok&&![400,409].includes(stored.status))throw new Fault(503,'Não foi possível guardar o áudio. Tente novamente.');
    // A duplicate is accepted only if the immutable stored bytes match this reservation's digest.
    if(!stored.ok){const existing=await objectGet(prepared.path);const hash=Array.from(new Uint8Array(await crypto.subtle.digest('SHA-256',existing))).map(x=>x.toString(16).padStart(2,'0')).join('');if(hash!==sha256)throw new Fault(409,'O arquivo já foi utilizado.');}
   }
   return json(200,await rpc('finish',user.id,user.session,data));
  }
  let data;try{data=JSON.parse(new TextDecoder().decode(await bodyBytes(req,4096)));}catch(error){if(error instanceof Fault)throw error;throw new Fault(400,'Pedido inválido.');}
  if(!data||typeof data!=='object'||Array.isArray(data))throw new Fault(400,'Pedido inválido.');
  const action=String(data.action||'');if(!['mode','set_mode','reserve','cancel','delete','history','poll','media','inbox'].includes(action)||(action!=='inbox'&&!uuid(data.channel)))throw new Fault(400,'Pedido inválido.');
  if(['cancel','delete','media'].includes(action)&&!uuid(data.clip)||action==='reserve'&&!uuid(data.nonce))throw new Fault(400,'Áudio inválido.');
  if(action==='media'){
   const record=await rpc('media',user.id,user.session,data);const bytes=await objectGet(record.path);
   await rpc('media',user.id,user.session,data);return new Response(bytes,{headers:{...baseHeaders,'Content-Type':'audio/mp4','Content-Length':String(bytes.length),'X-PX-SHA256':record.sha256}});
  }
  const result=await rpc(action,user.id,user.session,data);if(action==='set_mode')await retired(data.channel);return json(200,result);
 }catch(error){if(error instanceof Fault)return json(error.status,{error:error.message});console.warn('PX voice action unavailable');return json(503,{error:'Áudio indisponível. Confira a conexão e tente novamente.'});}
});
