import {createHash} from 'node:crypto';

// Only successful creation receipts establish provenance. Never infer it from replies.
export function annotateCreators(db,devices,viewer,threads){
 const shared=threads.filter(t=>t.shared);
 if(!shared.length)return;
 const owners=new Map();
 for(const {device,result} of db.prepare(`SELECT device,result FROM delivery_owner JOIN sent ON request=id
   WHERE creating=1 AND result IS NOT NULL ORDER BY sent.rowid`).iterate()){
  try{
   const id=JSON.parse(result)?.id;
   if(typeof id==='string'&&!owners.has(id))owners.set(id,device);
  }catch{/* Old or incomplete receipt. */}
 }
 for(const t of shared){
  const id=owners.get(t.id),d=id&&devices.byId(id);
  t.creator=d?(d.alias||d.mobileName||d.systemName||d.name):id?'已移除设备':'来源未知';
  t.creatorKey=id?createHash('sha256').update(id).digest('hex'):'unknown';
  t.createdHere=!!id&&id===viewer;
  if(d?.model)t.creatorModel=d.model;
 }
}
