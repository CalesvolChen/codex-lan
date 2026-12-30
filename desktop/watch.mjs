import {createHash} from 'node:crypto';

// Share one desktop snapshot among listening phones. No history or prompts.
export function watcher(read){
 let next=0,result;
 function snapshot(){
  if(Date.now()>=next){
   next=Date.now()+2000;
   result=read().then(({threads,live})=>{
    if(!live)throw Error('offline');
    const rows=threads.map(({id,turn,status,activity,title,project,projectKey,unread,folder,pin,durationMs,started,finished,queueRevision,queued,handoff,progressAt})=>({id,turn,status,activity,title,project,projectKey,unread,folder,pin,durationMs,started,finished,queueRevision,queued,handoff,progressAt}));
    const tag=createHash('sha256').update(JSON.stringify(rows)).digest('hex');
    return {tag,rows};
   });
  }
  return result;
 }
 return async function wait(tag,connected){
  const until=Date.now()+12000;
  while(connected()){
   const page=await snapshot();
   if(page.tag!==tag)return page;
   if(Date.now()>=until)return {tag,same:true};
   await new Promise(resolve=>setTimeout(resolve,Math.max(300,Math.min(2000,next-Date.now()+10))));
  }
  return null;
 };
}
