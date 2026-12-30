import {createHash} from 'node:crypto';

// Share one desktop snapshot among listening phones. No history or prompts.
export function watcher(read){
 let next=0,result;
 const sleepers=new Set();
 function pageFor(rows){
  const tag=createHash('sha256').update(JSON.stringify(rows)).digest('hex');
  return {tag,rows};
 }
 function snapshot(){
  if(Date.now()>=next){
   next=Date.now()+2000;
   result=read().then(({threads,live})=>{
    if(!live)throw Error('offline');
    const rows=threads.map(({id,turn,status,activity,title,project,projectKey,unread,folder,pin,durationMs,started,finished,queueRevision,queued,handoff,progressAt})=>({id,turn,status,activity,title,project,projectKey,unread,folder,pin,durationMs,started,finished,queueRevision,queued,handoff,progressAt}));
    return pageFor(rows);
   });
  }
  return result;
 }
 // Patch only the revision. No draft text or full overview refresh on each edit.
 wait.handoff=(id,rev)=>{
  if(!result)return;
  result=result.then(page=>{
   if(!page.rows.some(r=>r.id===id&&(r.handoff??0)<rev))return page;
   return pageFor(page.rows.map(r=>r.id===id?{...r,handoff:rev}:r));
  });
  result.catch(()=>{});
  for(const wake of sleepers)wake();
 };
 return wait;
 async function wait(tag,connected){
  const until=Date.now()+12000;
  while(connected()){
   const pending=snapshot(),page=await pending;
   if(pending!==result)continue;
   if(page.tag!==tag)return page;
   if(Date.now()>=until)return {tag,same:true};
   await new Promise(resolve=>{
    function wake(){clearTimeout(timer);sleepers.delete(wake);resolve()}
    const timer=setTimeout(wake,Math.max(300,Math.min(2000,next-Date.now()+10)));
    sleepers.add(wake);
   });
  }
  return null;
 };
}
