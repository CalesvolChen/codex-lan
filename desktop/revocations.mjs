import {createHash} from 'node:crypto';

// Scope every decision to the exact device, project and turn seen at confirmation.
export function revocations(store,jobs,devices){
 store.exec(`CREATE TABLE IF NOT EXISTS lan_starts(thread TEXT,turn TEXT,owner TEXT,PRIMARY KEY(thread,turn));
 CREATE TABLE IF NOT EXISTS lan_handover(thread TEXT PRIMARY KEY,turn TEXT,name TEXT)`);
 const start=store.prepare('INSERT OR IGNORE INTO lan_starts VALUES(?,?,?)');
 const pending=store.prepare('INSERT OR REPLACE INTO lan_handover VALUES(?,?,?)');
 const lookup=store.prepare('SELECT name FROM lan_handover WHERE thread=? AND turn=?');
 function plan(changes,rows,all=false,unknown=false){
  const names=new Map(),scope=new Map();
  for(const {device,project} of changes){
   const d=devices.byId(device);
   if(!d)continue;
   names.set(device,d.alias||d.mobileName||d.systemName||d.name);
   if(!scope.has(device))scope.set(device,new Set());
   scope.get(device).add(project);
  }
  const projects=new Map(rows.map(t=>[t.id,t.projectKey]));
  const match=(id,thread,project)=>scope.has(id)&&(all||scope.get(id).has(project??projects.get(thread)));
  const queue=jobs.affected(match);
  const turns=[];
  const owner=store.prepare('SELECT owner FROM lan_starts WHERE thread=? AND turn=?');
  for(const t of rows){
   if(!t.turn||!['running','approval','input','unknown'].includes(t.activity))continue;
   const id=owner.get(t.id,t.turn)?.owner;
   if(id&&match(id,t.id))turns.push({id:t.id,turn:t.turn,activity:t.activity,owner:id});
  }
  const token=createHash('sha256').update(JSON.stringify([changes,queue,turns,unknown])).digest('hex');
  const count=kind=>turns.filter(t=>t.activity===kind).length;
  const impact={token,queued:queue.length,running:count('running'),approval:count('approval'),input:count('input'),uncertain:unknown||!!count('unknown')||queue.some(q=>q.busy)};
  return {impact,commit(stop=false){
   jobs.affected(match,stop,true,names);
   for(const t of turns)pending.run(t.id,t.turn,names.get(t.owner));
   return stop?turns:[];
  }};
 }
 return {plan,started(thread,turn,id){
  if(turn)try{start.run(thread,turn,id)}catch{console.error('Task origin unavailable')}
 },label:t=>lookup.get(t.id,t.turn)?.name};
}
export async function stopRevoked(turns,{claimed,current,interrupt}){
 const results=await Promise.all(turns.map(async t=>{
  if(claimed.has(t.id))return false;
  claimed.add(t.id);
  try{
   const fresh=current(t.id);
   if(fresh.turn!==t.turn||fresh.status!=='inProgress')return false;
   return !!(await interrupt(t.id,t.turn))?.ok;
  }catch{return false}finally{claimed.delete(t.id)}
 }));
 return {requested:turns.length,unconfirmed:results.filter(x=>!x).length};
}
