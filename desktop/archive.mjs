// The desktop owns archive state. Old LAN-only folders are recovery markers.
export async function changeArchive(target,body,{claimed,jobs,desk,call,latest,read,authorized}){
 const {id}=target;
 if(typeof body.archived!=='boolean')return 400;
 if(claimed.has(id))return 409;
 claimed.add(id);
 try{
  const archived=body.archived;
  if(archived!==!!target.archived){
   if(archived){
    const queue=jobs.action(id,{});
    if(queue.busy||queue.items.length||latest().status==='inProgress')return 423;
    const live=await call([id]);
    if(!live?.states)return 412;
    if(live.states[id])return 423;
   }
   if(!authorized())return 403;
   const result=await call(id,null,{archived});
   if(result?.archived!==archived)return 412;
   for(let i=0;i<10&&!!read()?.archived!==archived;i++)await new Promise(r=>setTimeout(r,100));
   const row=read();
   if(!row||!!row.archived!==archived)return 409;
  }
  desk.mark(id,'folder','');
  return 200;
 }finally{claimed.delete(id)}
}
