// Serialized into the desktop bridge. Keep the protocol closed over explicit operations.
export async function desktopTools(manager,services,id,p,authorized){
 const {op}=p;
 const unavailable={error:'unavailable'};
 if(!authorized())return unavailable;
 if(op.startsWith('plugin')){
  const list=async()=>{
   const r=await manager.sendRequest('plugin/list',{cwds:[p.cwd],marketplaceKinds:['local']});
   try{
    const rows=[];
    for(const source of r.marketplaces||[])for(const v of source.plugins||[]){
     if(!v.id||!v.name)continue;
     const allowed=v.installPolicy==='AVAILABLE'&&v.availability==='AVAILABLE'&&!v.disabledReason&&!v.mustShowInstallationInterstitial;
     rows.push({id:v.id,name:v.name,market:source.name,version:v.version||'',installed:!!v.installed,
      enabled:!!v.enabled,description:String(v.interface?.shortDescription||'').slice(0,320),
      toggle:!!(allowed&&v.installed&&/^[\w-]+@[\w-]+$/.test(v.id)),
      install:!!(allowed&&!v.installed&&v.source?.type==='local'&&source.path&&v.authPolicy==='ON_USE'),
      path:source.path});
    }
    return rows;
   }finally{r?.[Symbol.dispose]?.()}
  };
  const rows=await list();
  if(op==='plugins')return {rows:rows.map(({path,...visible})=>visible)};
  const matches=rows.filter(v=>v.id===p.key&&v.version===p.version);
  if(matches.length!==1||!authorized())return {error:'stale'};
  const v=matches[0];
  let result;
  if(op==='pluginInstall'&&v.install){
   result=await manager.sendRequest('plugin/install',{marketplacePath:v.path,pluginName:v.name});
  }else if(op==='pluginToggle'&&v.toggle&&typeof p.enabled==='boolean'&&p.enabled!==v.enabled){
   result=await manager.sendRequest('config/batchWrite',{edits:[{keyPath:'plugins.'+v.id+'.enabled',mergeStrategy:'upsert',value:p.enabled}],reloadUserConfig:true});
  }else return unavailable;
  result?.[Symbol.dispose]?.();
  const after=(await list()).find(x=>x.id===v.id);
  return after?.installed&&(op==='pluginInstall'||after.enabled===p.enabled)?{ok:true}:unavailable;
 }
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
 if(op!=='timerCreate'&&(!old||!Number.isSafeInteger(old.updatedAt)||old.updatedAt!==p.updatedAt))return {error:'stale'};
 const fields={kind:'heartbeat',targetThreadId:id};
 if(op==='timerCreate'||op==='timerEdit'){
  if(!Number.isInteger(p.hours)||p.hours<1||p.hours>168||typeof p.name!=='string'||!p.name.trim()||p.name.length>100||
     typeof p.text!=='string'||!p.text.trim()||p.text.length>12000)return unavailable;
  Object.assign(fields,{name:p.name.trim(),prompt:p.text.trim(),rrule:'FREQ=HOURLY;INTERVAL='+p.hours,status:'PAUSED'});
 }else if(op==='timerPause'&&old.status==='ACTIVE')fields.status='PAUSED';
 else if(op==='timerResume'&&old.status==='PAUSED')fields.status='ACTIVE';
 else return unavailable;
 if(!authorized())return unavailable;
 const result=op==='timerCreate'?await api.create(fields):await api.update({...old,...fields});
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
