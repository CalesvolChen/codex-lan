import {randomBytes} from 'node:crypto';
// No global discovery. The local user explicitly accepts each host identity.
export function peerSession(exchange){
 const paired=new Map(),drafts=new Map(),events=new Map(),polls=new Map();
 const pending=new Map(),outbox=new Map();
 let active,revision=0;
 // Only retain the request reference, not the invitation secret.
 async function claim({host,id,code,expires}){
  if(paired.has(host)||pending.has(host)||typeof host!=='string'||!/^[a-f0-9]{64}$/.test(host)
     ||typeof id!=='string'||!/^[a-f0-9-]{36}$/.test(id)||typeof code!=='string'||!/^[a-f0-9]{64}$/.test(code)
     ||!Number.isSafeInteger(expires)||expires<=Date.now())return {status:400};
  const entry={id};pending.set(host,entry);
  const response=await exchange(host,{host,op:'claim',id,code});
  if(response.status!==202&&pending.get(host)===entry)pending.delete(host);
  return {status:response.status};
 }
 async function collect(host){
  const entry=pending.get(host);
  if(!entry)return {status:404};
  const response=entry.token?{status:200,token:entry.token}:await exchange(host,{host,op:'collect',id:entry.id});
  if(pending.get(host)!==entry)return {status:409};
  if(response.status===202)return {status:202};
  if(response.status===200){
   // Acknowledge with an authenticated read before publishing a new computer.
   entry.token=response.token;
   const check=await exchange(host,{host,op:'catalog',token:entry.token});
   if(pending.get(host)!==entry)return {status:409};
   if(check.status!==200){pending.delete(host);return {status:check.status};}
   add(host,response.token);
  }
  pending.delete(host);
  return {status:response.status};
 }
 function add(host,token){
  if(![host,token].every(s=>typeof s==='string'&&/^[a-f0-9]{64}$/.test(s)))throw Error('Bad profile');
  if(paired.has(host))throw Error('Already paired');
  paired.set(host,token);
 }
 function select(host){
  if(!paired.has(host))throw Error('Unknown computer');
  active=host;revision++;
 }
 function remove(host){
  pending.delete(host);outbox.delete(host);
  paired.delete(host);drafts.delete(host);events.delete(host);polls.delete(host);
  if(active===host){active=undefined;revision++;}
 }
 function draft(id,text){
  if(!active)throw Error('Select computer');
  if(!drafts.has(active))drafts.set(active,new Map());
  const rows=drafts.get(active);
  if(text!==undefined)rows.set(id,text);
  return rows.get(id)??'';
 }
 async function request(body){
  if(!active)throw Error('Select computer');
  const host=active,ticket=revision;
  const write=body.op==='create'||body.op==='send';
  if(write&&outbox.has(host))return {status:409,unresolved:true};
  const request=write?randomBytes(32).toString('hex'):undefined;
  const message={...body,request,host,token:paired.get(host)};
  if(write)outbox.set(host,message);
  const response=await exchange(host,message);
  if(write&&outbox.get(host)===message)outbox.delete(host);
  if(ticket!==revision)return {status:409,stale:true};
  return response;
 }
 async function retry(){
  const host=active,ticket=revision,message=outbox.get(host);
  if(!message)return {status:404};
  const result=await exchange(host,message);
  if(outbox.get(host)===message)outbox.delete(host);
  return ticket===revision?result:{status:409,stale:true};
 }
 async function tasks(){
  const rows=[],unavailable=[];
  const snapshot=new Map(paired);
  const current=host=>paired.get(host)===snapshot.get(host);
  for(const [host,token] of snapshot){
   if(!current(host))continue;
   let result;
   try{result=await exchange(host,{op:'events',host,token});}catch{result=null;}
   if(paired.get(host)!==token)continue;
   if(result?.status===200)rows.push(...result.rows.map(row=>({...row,host})));
   else unavailable.push(host);
  }
  return {rows:rows.filter(r=>current(r.host)),unavailable:unavailable.filter(current)};
 }
 async function refresh(host){
  const token=paired.get(host);
  if(!token)throw Error('Unknown computer');
  const ticket=Symbol();polls.set(host,ticket);
  const result=await exchange(host,{host,token,op:'events'});
  if(ticket!==polls.get(host)||token!==paired.get(host))return [];
  if(result.status!==200){events.delete(host);return [];}
  const old=events.get(host);
  events.set(host,new Map(result.rows.map(row=>[row.id,row.turn+':'+row.activity])));
  return result.rows.filter(row=>old&&old.get(row.id)!==row.turn+':'+row.activity)
   .map(row=>({...row,host}));
 }
 return {claim,collect,add,select,remove,request,retry,draft,refresh,tasks,computers:()=>[...paired.keys()]};
}
