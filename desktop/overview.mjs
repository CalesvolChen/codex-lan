import {question} from './answers.mjs';
import {call} from './bridge.mjs';
export function groups(db,strict=false){
 const buckets=new Map(),pins=new Map(),rank=new Map(),threadOrder=new Map();
 const projectKey=x=>typeof x==='string'&&x.startsWith('codex:project:')?x.slice(14):null;
 const names=new Map(),assign=new Map(),none=new Set(),alias=new Map(),order=[];
 try{
  db('state_5',d=>{
   for(const p of d.prepare('SELECT id,name FROM projects').all())names.set(p.id,p.name);
  });
  db('.codex-global-state',d=>{
   const read=d.prepare('SELECT value FROM settings WHERE key=?');
   const get=(k,f)=>JSON.parse(read.get(k)?.value??JSON.stringify(f));
   const local=Object.values(get('local-projects',{}));
   for(const p of local)names.set(p.id,p.name);
   // Unified order retains removed pins. Only trust explicit membership
   // when the desktop pane is unavailable and there is a single profile.
   const profiles=Object.values(get('chatgpt-sidebar-state-v2',{}));
   if(profiles.length===1){
    const linked=new Map(local.filter(p=>p.chatGptBacking?.projectId).map(p=>[p.chatGptBacking.projectId,p.id]));
    for(const [i,{project}] of (profiles[0].pinnedProjects||[]).entries()){
     const key=linked.get(project?.id);
     if(key){pins.set(key,i);if(project.name)names.set(key,project.name)}
    }
   }
   for(const [host,map] of Object.entries(get('app-server-project-id-by-legacy-project-id-by-host',{}))){
    if(host.startsWith('local:'))for(const [legacy,id] of Object.entries(map))alias.set(id,legacy);
   }
   for(const [key,p] of Object.entries(get('thread-project-assignments',{})))if(p.projectKind==='local')assign.set(key,p.projectId);
   for(const t of get('projectless-thread-ids',[]))none.add(t);
   for(const [i,x] of get('unified-sidebar-pinned-order-v1',[]).entries()){
    if(typeof x==='string'&&x.startsWith('codex:thread:local:'))threadOrder.set(x.slice('codex:thread:local:'.length),i);
   }
   for(const [i,x] of get('unified-sidebar-project-order-v1',[]).entries()){
    const k=projectKey(x);if(k)rank.set(k,i);
   }
   const configs=Object.values(get('sidebar-custom-sections-v3',{}));
   const score=c=>(c.sections||[]).flatMap(s=>s.itemKeys||[]).filter(x=>names.has(projectKey(x))).length;
   const config=configs.sort((a,b)=>score(b)-score(a))[0];
   for(const [j,section] of (config?.sections||[]).entries()){
    const pos=config.sectionOrder?.indexOf('custom:'+section.id)??-1;
    for(const [i,item] of (section.itemKeys||[]).entries()){
     const k=projectKey(item);
     if(k)buckets.set(k,{section:section.name,sectionOrder:pos<0?j:pos,order:i});
    }
   }
   for(const p of [...get('pinned-project-ids',[]),...get('project-order',[])])order.push(p);
  });
 }catch(error){if(strict)throw error;/* Desktop metadata may be unavailable during an upgrade. */}
 return t=>{
  const raw=none.has(t.id)?null:assign.get(t.id)||t.project_id;
  const key=alias.get(raw)||raw;
  const index=rank.get(key)??order.indexOf(key);
  const bucket=buckets.get(key);
  return {threadPinOrder:threadOrder.get(t.id),pinOrder:pins.get(key),projectKey:key||'none',project:names.get(key)||names.get(raw)||(key?'未命名项目':'常规会话'),section:key?'项目':'会话',sectionOrder:key?10000:10001,order:!key?10000:index<0?999:index,...bucket};
 };
}
// Async questions can be present without a waitingOnUserInput runtime flag.
export function withQuestion(d,meta,state,answered){
 if(state==='approval'||state==='input')return state;
 // History may still advance after completion, even with the same turn ID.
 const q=question(d,meta);
 return q&&!answered?.(q.key)?'input':state;
}
export function activity(meta,live){
 if(!live)return meta.status==='inProgress'?'unknown':'idle';
 const item=live[meta.id];
 if(!item)return 'idle';
 if(item.flags.includes('waitingOnApproval'))return 'approval';
 if(item.flags.includes('waitingOnUserInput')||item.pending)return 'input';
 return item.running?'running':'idle';
}
// A persistent turn can remain steerable after the final answer. Only change
// presentation, never the turn status used for sends, approvals or queue delivery.
export function displayActivity(d,meta,state){
 if(state!=='running'||meta.status!=='inProgress')return state;
 const last=d.prepare(`SELECT CASE WHEN item_type='agentMessage'
   THEN json_extract(item_json,'$.phase') END AS phase FROM thread_items
   WHERE thread_id=? AND turn_id=? ORDER BY rollout_ordinal DESC LIMIT 1`).get(meta.id,meta.turn);
 return last?.phase==='final_answer'?'idle':state;
}
let last,expires=0;
export function liveState(ids){
 const now=Date.now();
 if(now>=expires){
  expires=now+1600;
  last=call(ids).then(v=>v?.states??null).catch(()=>null);
 }
 return last;
}
// Older Codex databases may have only second-resolution timestamps.
export function recentColumns(d){
 const columns=new Set(d.prepare('PRAGMA table_info(threads)').all().map(row=>row.name));
 const times=name=>[columns.has(name+'_ms')?name+'_ms':null,columns.has(name)?name+' * 1000':null].filter(Boolean);
 const value=(...names)=>{
  const fields=names.flatMap(times);
  return fields.length?'COALESCE('+fields.join(', ')+', 0)':'0';
 };
 return value('recency_at','updated_at')+' AS recencyAt, '+value('created_at')+' AS createdAt';
}
// Only the list may omit placeholders. Access checks and revocation planning
// need the full set in its original order, including branches with inherited history.
export function listThreads(db,threads,origin){
 const candidates=threads.filter(t=>!t.title?.trim()&&t.tokens_used===0);
 if(!candidates.length)return threads;
 const empty=db('state_5',d=>{
  const columns=new Set(d.prepare('PRAGMA table_info(threads)').all().map(row=>row.name));
  if(!['has_user_event','first_user_message','preview'].every(key=>columns.has(key)))return [];
  const blank=d.prepare(`SELECT 1 FROM threads WHERE id=? AND has_user_event=0
   AND COALESCE(first_user_message,'')='' AND COALESCE(preview,'')=''`);
  return candidates.filter(t=>blank.get(t.id)&&!origin(t.id));
 });
 if(!empty.length)return threads;
 const hidden=db('thread_history_1',d=>{
  const history=d.prepare(`SELECT 1 WHERE EXISTS(SELECT 1 FROM thread_turns WHERE thread_id=?)
   OR EXISTS(SELECT 1 FROM thread_items WHERE thread_id=?)`);
  return new Set(empty.filter(t=>!history.get(t.id,t.id)).map(t=>t.id));
 });
 return threads.filter(t=>!hidden.has(t.id));
}
export async function overview(db,threads,projects=[],answered){
 const group=groups(db);
 const live=await liveState(threads.filter(t=>!t.archived).map(t=>t.id));
 const data=db('thread_history_1',d=>{
  const read=d.prepare('SELECT turn_id AS turn,status,started_at AS started,duration_ms AS durationMs,completed_at AS finished FROM thread_turns WHERE thread_id=? ORDER BY rollout_ordinal DESC LIMIT 1');
  const step=d.prepare("SELECT item_type AS step,created_at_ms AS progressAt FROM thread_items WHERE thread_id=? AND turn_id=? ORDER BY rollout_ordinal DESC LIMIT 1");
  return threads.map(t=>{
   const meta=read.get(t.id)||{turn:'',status:'unknown'};
   if(meta.status==="inProgress")Object.assign(meta,step.get(t.id,meta.turn));
   meta.recencyAt=t.recencyAt;
   meta.createdAt=t.createdAt;
   const current={...meta,id:t.id};
   return {id:t.id,archived:!!t.archived,title:t.title?.slice(0,100)||'未命名对话',...group(t),effort:t.reasoning_effort,model:t.model||'',updated:t.updated_at,...meta,
    activity:t.archived?'idle':displayActivity(d,current,withQuestion(d,current,activity(current,live),answered))};
  });
 });
 return {threads:data,live:!!live,...(projects.length?{sidebar:projects.map(p=>group({project_id:p.id}))}:{})};
}
