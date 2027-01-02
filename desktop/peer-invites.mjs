import {createHash,randomBytes,randomUUID} from 'node:crypto';
import {readFileSync,writeFileSync,renameSync,mkdirSync,existsSync} from 'node:fs';
import {join} from 'node:path';
import {registry} from './devices.mjs';
import {permissions,guestAllowed} from './access.mjs';

const valid=value=>typeof value==='string'&&/^[a-f0-9]{64}$/.test(value);
const secret=()=>randomBytes(32).toString('hex');
const digest=text=>createHash('sha256').update(text).digest('hex');
const denied=()=>({status:403});
const ok=data=>({status:200,...data});

// Independent guest registry. Never pass the native desktop's phone directory.
// Only receive() is a transport handler. The other methods belong to the owner.
export function peerHost({directory,host,projects,adapter,clock=Date.now}){
 if(!valid(host))throw Error('Invalid host identity');
 const root=join(directory,'collaboration-v1',host);
 mkdirSync(root,{recursive:true,mode:0o700});
 const devices=registry(name=>join(root,name));
 const path=join(root,'bindings.json');
 const bindings=new Map(existsSync(path)?JSON.parse(readFileSync(path,'utf8')):[]);
 const invites=new Map(),pending=new Map();
 const scope=()=>permissions(devices,projects());
 const roots=(grants,catalog)=>digest(JSON.stringify(grants.map(g=>
  catalog.find(p=>p.id===g.project)?.rootPaths)));
 function save(){
  writeFileSync(path+'.new',JSON.stringify([...bindings]),{mode:0o600});
  renameSync(path+'.new',path);
 }
 // Pending approvals have no durable secret. After a restart discard incomplete handshakes.
 for(const [id,binding] of bindings)if(!binding.active||!devices.has(id))revoke(id);
 for(const guest of devices.guests())if(!bindings.has(guest.id))devices.remove(guest.id);
 function expire(){
  const now=clock();
  for(const [key,row] of invites)if(row.expires<=now)invites.delete(key);
  for(const [key,row] of pending)if(row.expires<=now)cancel(key);
 }
 function invite({peer,grants,history=false,ttl=300000}){
  expire();
  if(!valid(peer)||peer===host||!Number.isSafeInteger(ttl)||ttl<1000||ttl>600000||
     !Array.isArray(grants)||!grants.length||typeof history!=='boolean')throw Error('Invalid invitation');
  const catalog=projects(),seen=new Set();
  const allowed=grants.map(({project,level})=>{
   if(typeof project!=='string'||seen.has(project)||!catalog.some(p=>p.id===project)||![1,2].includes(level))throw Error('Invalid project grant');
   seen.add(project);return {project,level};
  });
  const code=secret(),id=randomUUID(),expires=clock()+ttl;
  invites.set(digest(code),{id,peer,expires,grants:allowed,history,revision:roots(allowed,catalog)});
  return {host,id,code,expires};
 }
 function cancel(id){
  for(const [key,row] of invites)if(row.id===id)invites.delete(key);
  const row=pending.get(id);
  pending.delete(id);
  if(row?.device)revoke(row.device);
 }
 function review(){
  expire();
  return [...pending.values()].filter(r=>!r.device).map(({id,peer,grants,history,expires})=>
   ({id,peer,grants:structuredClone(grants),history,expires}));
 }
 function approve(id,peer){
  expire();
  const row=pending.get(id);
  if(!row||row.peer!==peer||row.device)return denied();
  const catalog=projects();
  if(row.revision!==roots(row.grants,catalog)){pending.delete(id);return {status:409};}
  if([...bindings.values()].some(entry=>entry.peer===peer))return {status:409};
  const token=secret();
  devices.add(token,'',false,'协作设备');
  const device=devices.find(token).id;
  try{
   const access=permissions(devices,catalog);
   const status=access.update({revision:access.summary().revision,changes:row.grants.map(g=>({...g,device}))});
   if(status!==200)throw Error('Grant changed');
   bindings.set(device,{peer,active:false,history:row.history?row.grants.map(g=>g.project):[]});
   save();
   Object.assign(row,{device,token});
   return ok({device});
  }catch(error){
   bindings.delete(device);devices.remove(device);pending.delete(id);throw error;
  }
 }
 function revoke(device){
  const binding=bindings.get(device);
  if(!binding)return false;
  for(const [key,row] of invites)if(row.peer===binding.peer)invites.delete(key);
  devices.remove(device);bindings.delete(device);
  for(const [id,row] of pending)if(row.peer===binding.peer)pending.delete(id);
  save();return true;
 }
 function change(device,project,level){
  if(!bindings.has(device))return 403;
  const access=scope();
  const binding=bindings.get(device);
  if(level===0||!access.level({id:device},project)){
   binding.history=binding.history.filter(id=>id!==project);
   save();
  }
  return access.update({revision:access.summary().revision,changes:[{device,project,level}]});
 }
 // peer is supplied by the authenticated Iroh connection, never taken from JSON.
 function receive(peer,body){
  expire();
  if(!valid(peer)||body?.host!==host)return denied();
  const {op,id,token}=body;
  if(op==='claim'){
   if(!valid(body.code))return denied();
   const key=digest(body.code),row=invites.get(key);
   if(!row||row.peer!==peer||row.id!==id)return denied();
   invites.delete(key);pending.set(id,row);
   return {status:202};
  }
  if(op==='collect'){
   const row=pending.get(id);
   if(!row||row.peer!==peer)return denied();
   if(!row.device)return {status:202};
   if(!devices.has(row.device))return denied();
   // Retryable after a lost response until first authenticated use or expiry.
   return ok({token:row.token});
  }
  const device=valid(token)&&devices.find(token);
  const binding=device&&bindings.get(device.id);
  if(!binding||binding.peer!==peer||device.role!=='guest')return denied();
  if(!binding.active){
   binding.active=true;save();
   for(const [key,row] of pending)if(row.device===device.id)pending.delete(key);
  }
  const access=scope();
  const level=project=>access.level(device,project);
  const visible=t=>level(t.project)>0&&(binding.history.includes(t.project)||t.creator===device.id);
  if(op==='catalog')return ok({projects:access.summary().projects.filter(p=>level(p.id)>0)
   .map(p=>({...p,level:level(p.id)}))});
  if(op==='list'||op==='events'){
   const rows=adapter.list().filter(visible).map(({id,project,title,activity,turn})=>({id,project,title,activity,turn}));
   return ok({rows});
  }
  if(!['create','send','history'].includes(op))return denied();
  const target=op==='create'?null:adapter.list().find(t=>t.id===id&&visible(t));
  if(op!=='create'&&!target)return denied();
  const project=target?target.project:body.project;
  // The isolated lab adapter journals text only.
  if(body.files?.length)return denied();
  if(!guestAllowed('/'+op,level(project),body))return denied();
  if(op==='history')return ok({messages:adapter.history(id)});
  if(typeof body.text!=='string'||!body.text.trim()||body.text.length>8192)return {status:400};
  if(!valid(body.request))return {status:400};
  // Journal before dispatch. Never blindly retry a write with an unknown outcome.
  const receipt=join(root,'receipt-'+digest(device.id+':'+body.request));
  const stamp=digest(JSON.stringify([op,project,target?.id,body.turn,body.text]));
  if(existsSync(receipt)){
   const old=JSON.parse(readFileSync(receipt,'utf8'));
   if(old.stamp!==stamp||!old.result)return {status:409};
   if(!adapter.list().some(t=>t.id===old.result.id&&t.project===project&&visible(t)))return denied();
   return ok(old.result);
  }
  if(target&&(!target.turn||target.turn!==body.turn))return {status:409};
  writeFileSync(receipt,JSON.stringify({stamp}),{flag:'wx',mode:0o600});
  const result=adapter.submit({project,id:target?.id,text:body.text,creator:device.id});
  if(!result?.id||!result.turn)throw Error('Unknown outcome');
  const saved={id:result.id,turn:result.turn};
  writeFileSync(receipt+'.new',JSON.stringify({stamp,result:saved}),{mode:0o600});
  renameSync(receipt+'.new',receipt);
  return ok(saved);
 }
 return {invite,review,approve,cancel,revoke,change,receive};
}
