// Serialized into the desktop renderer. Never return the full settings object.
export async function selection(manager,id,change,authorized){
 if(!authorized())return {error:'access'};
 if(typeof manager.getConversationActionSettings!=='function')return {error:'unsupported'};
 async function read(){
  const state=await manager.getConversationActionSettings(id);
  let summary;
  try{
   const s=state?.latestThreadSettings;
   if((!s?.model||!s.effort)&&authorized())summary=await manager.getThreadListSummary?.(id);
   const saved=summary?.savedModelSettings;
   const model=s?.model||saved?.model,effort=s?.effort||saved?.reasoningEffort;
   if(!model||!effort)return null;
   return {model,effort,fast:(s?.serviceTier??saved?.serviceTier)==='priority'};
  }finally{summary?.[Symbol.dispose]?.();state?.[Symbol.dispose]?.()}
 }
 const same=(a,b)=>a&&b&&a.model===b.model&&a.effort===b.effort&&a.fast===b.fast;
 const current=await read();
 if(!authorized()||!current)return {error:'unavailable'};
 if(!change||same(current,change))return current;
 if(!same(current,change.base))return {...current,conflict:true};
 const {model,effort,fast}=change;
 if(typeof manager.updateThreadSettingsForNextTurn!=='function')return {error:'unsupported'};
 const ok=await manager.updateThreadSettingsForNextTurn(id,{model,effort,serviceTier:fast?'priority':'default'});
 if(!authorized())return {error:"access"};
 let after=await read();
 // The desktop RPC may resolve before its local snapshot is published.
 for(let i=0;i<5&&ok!==false&&same(after,current)&&authorized();i++){
  await new Promise(resolve=>setTimeout(resolve,80));
  if(!authorized())return {error:"access"};
  after=await read();
 }
 if(!after||!authorized())return {error:'unavailable'};
 return {...after,conflict:ok===false||!same(after,change)};
}

// A saved sidebar selection is readable even when the app server has no live
// thread. Prepare it separately so a late resume cannot dispatch a write.
export async function guardedSelection({call,id,owner,change,latest,guard}){
 const select=()=>call(id,null,{selection:true,change,followUpOwner:owner},null,null,guard);
 if(!change){
  const saved=await select();
  if(saved?.error!=='unavailable')return saved;
 }
 const previous=latest();
 if(previous){
  const ready=await call(id,previous,{prepareHistory:owner},null,null,guard);
  guard();
  if(ready?.blocked==='changed'||previous!==latest())return {error:'changed'};
  if(ready?.ready!==true)return {error:'unavailable'};
 }
 // selection reads the live base again and rejects concurrent edits.
 return select();
}
