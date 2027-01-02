// Serialized into the desktop bridge. Keep the protocol closed over explicit operations.
export async function desktopTools(manager,services,id,p,authorized){
 const {op}=p;
 const unavailable={error:'unavailable'};
 if(!authorized())return unavailable;
 if(!['timers','timerResume','timerPause'].includes(op))return unavailable;
 const api=services.localAutomations;
 if(!api)return unavailable;
 const list=async()=>{
  const result=await api.list();
  try{return (result.items||[]).filter(x=>x.kind==='heartbeat'&&x.targetThreadId===id&&!x.remoteHost&&['ACTIVE','PAUSED'].includes(x.status))
   .map(x=>({id:x.id,name:x.name,status:x.status,rrule:x.rrule,nextRunAt:x.nextRunAt,updatedAt:x.updatedAt,prompt:x.prompt,
    model:x.model,reasoningEffort:x.reasoningEffort,kind:'heartbeat',targetThreadId:id}))}
  finally{result?.[Symbol.dispose]?.()}
 };
 const rows=await list();
 if(op==='timers')return {rows};
 const old=rows.find(x=>x.id===p.key);
 if(!old||!Number.isSafeInteger(old.updatedAt)||old.updatedAt!==p.updatedAt)return {error:'stale'};
 const fields={kind:'heartbeat',targetThreadId:id};
 if(op==='timerPause'&&old.status==='ACTIVE')fields.status='PAUSED';
 else if(op==='timerResume'&&old.status==='PAUSED')fields.status='ACTIVE';
 else return unavailable;
 if(!authorized())return unavailable;
 const result=await api.update({...old,...fields});
 try{
  const x=result?.item;
  return x?.targetThreadId===id&&x.status===fields.status?{ok:true}:unavailable;
 }finally{result?.[Symbol.dispose]?.()}
}

export function children(db,target,identity){
 const rows=db('state_5',d=>d.prepare(
  'SELECT t.id,t.agent_nickname AS name,t.agent_role AS role,e.status FROM thread_spawn_edges e JOIN threads t ON t.id=e.child_thread_id JOIN threads p ON p.id=e.parent_thread_id WHERE p.id=? AND t.cwd=p.cwd AND (t.project_id IS NULL OR t.project_id=p.project_id) AND t.creator_account_id=? AND t.creator_user_id=? ORDER BY t.updated_at DESC LIMIT 100'
 ).all(target.id,identity.account,identity.user));
 return db('thread_history_1',d=>{
  const latest=d.prepare('SELECT turn_id,status FROM thread_turns WHERE thread_id=? ORDER BY rollout_ordinal DESC LIMIT 1');
  const message=d.prepare("SELECT item_json FROM thread_items WHERE thread_id=? AND turn_id=? AND item_type='agentMessage' ORDER BY rollout_ordinal DESC LIMIT 1");
  return {rows:rows.map(row=>{
   const t=latest.get(row.id);
   const item=t&&message.get(row.id,t.turn_id);
   const text=item?JSON.parse(item.item_json).text:'';
   return {name:row.name,role:row.role,status:t?.status||row.status,text:typeof text==='string'?text.slice(0,16000):''};
  })};
 });
}
