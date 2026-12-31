// Serialized into the desktop renderer. Never return the full settings object.
export async function selection(manager,id,change,authorized,requireLive=false){
 if(!authorized())return {error:'access'};
 if(typeof manager.getConversationActionSettings!=='function')return {error:'unsupported'};
 async function read(){
  const state=await manager.getConversationActionSettings(id);
  let summary;
  try{
   const s=state?.latestThreadSettings;
   // Never synthesize a selection from different generations or from global defaults.
   if(s?.model&&s.effort)return {model:s.model,effort:s.effort,fast:s.serviceTier==='priority'};
   if(requireLive||s?.model||s?.effort)return null;
   if(authorized())summary=await manager.getThreadListSummary?.(id);
   const saved=summary?.savedModelSettings;
   const model=saved?.model,effort=saved?.reasoningEffort;
   if(!model||!effort)return null;
   return {model,effort,fast:saved?.serviceTier==='priority'};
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

// Persist only model settings and the verified source, never prompts or credentials.
export function selectionHistory(db){
 db.exec('CREATE TABLE IF NOT EXISTS selection_history(thread TEXT PRIMARY KEY, state TEXT NOT NULL)');
 const read=db.prepare('SELECT state FROM selection_history WHERE thread=?');
 const put=db.prepare('INSERT OR REPLACE INTO selection_history(thread,state) VALUES(?,?)');
 const load=id=>JSON.parse(read.get(id)?.state||'{"events":[]}');
 const pick=({model,effort,fast})=>({model,effort,fast:fast===true});
 const same=(a,b)=>a&&a.model===b.model&&a.effort===b.effort&&a.fast===b.fast;
 const pending=new Map();
 return {
  list:id=>load(id).events,
  async observe(id,device,change,run){
   // Discard reads that overlap another request. A late read cannot undo a write.
   const ticket={write:!!change};
   const overlap=pending.get(id)?.write;
   if(!overlap)pending.set(id,ticket);
   try{
    const result=await run();
    if(!result?.model||pending.get(id)!==ticket)return result;
    const state=load(id);
    const written=change&&result.conflict===false&&same(result,change);
    if(!written&&same(state.last,result))return result;
    const append=(before,after,source)=>{
     if(before&&!same(before,after))state.events.unshift({at:Date.now(),before:pick(before),after:pick(after),source});
    };
    const external='电脑端观察到（来源未确认）';
    if(written){
     append(state.last,change.base,external);
     append(change.base,result,device.name+' · '+device.id.slice(0,5));
    }else append(state.last,result,external);
    state.last=pick(result);
    state.events.length=Math.min(30,state.events.length);
    put.run(id,JSON.stringify(state));
    return result;
   }finally{if(pending.get(id)===ticket)pending.delete(id)}
  }
 };
}
