// Local, single-use delivery. No device API and no message supplied by a job.
import {DatabaseSync} from 'node:sqlite';
import {homedir} from 'node:os';
import {join,resolve} from 'node:path';
import {readFileSync,realpathSync} from 'node:fs';
import {call} from './bridge.mjs';
import {guardedFollowUp} from './follow-up.mjs';

async function deliver({thread,turn,cwd,batch}){
 if(thread!==process.env.CODEX_THREAD_ID||!thread||!turn||!/^\w{16}$/.test(batch))return false;
 const {account,user,compatible}=await call(null,null,{identity:true});
 if(!account||!user||!compatible)return false;
 const db=new DatabaseSync(join(homedir(),'.codex','state_5.sqlite'),{readOnly:true,timeout:500});
 try{
  const row=db.prepare(`SELECT cwd,project_id FROM threads WHERE id=? AND archived=0
    AND source='vscode' AND creator_account_id=? AND creator_user_id=?`);
  const valid=()=>{
   const target=row.get(thread,account,user);
   if(!target||realpathSync.native(resolve(target.cwd))!==realpathSync.native(resolve(cwd)))return false;
   const settings=new DatabaseSync(join(homedir(),'.codex','.codex-global-state.sqlite'),{readOnly:true,timeout:500});
   try{
    const read=key=>JSON.parse(settings.prepare('SELECT value FROM settings WHERE key=?').get(key)?.value||'null');
    const bound=read('thread-project-assignments')?.[thread];
    if(read('projectless-thread-ids')?.includes(thread)||bound&&bound.projectKind!=='local')return false;
    const project=bound?.projectId||target.project_id;
    if(!project||target.project_id&&target.project_id!==project)return false;
    const entry=Object.values(read('local-projects')||{}).find(p=>p.id===project);
    if(!entry?.rootPaths?.some(p=>realpathSync.native(resolve(p))===realpathSync.native(resolve(cwd))))return false;
   }finally{settings.close()}
   const history=new DatabaseSync(join(homedir(),'.codex','thread_history_1.sqlite'),{readOnly:true,timeout:500});
   try{
    const last=history.prepare('SELECT turn_id,status FROM thread_turns WHERE thread_id=? ORDER BY rollout_ordinal DESC LIMIT 1').get(thread);
    return last?.turn_id===turn&&last.status==='completed';
   }finally{history.close()}
  };
  if(!valid())return false;
  const live=await call([thread]);
  if(!live?.states||live.states[thread])return false;
  const owner={account,user,cwd};
  const text='CLS 单次发布恢复，批次 '+batch+'。仅在原授权范围内接续。合并查询看板、申请 @发布 和 @版本管理 并执行 python -B tools/agent/release.py review '+batch+' --diff。复审完整差异、回执和目标，确认可交付后执行同入口 deliver '+batch+' --commit-tree 审查过的树哈希 --message 提交说明，核实结果并释放资源。审批被拒或状态不明时停止，不再唤醒。';
  const result=await guardedFollowUp({call,id:thread,previous:turn,owner,valid,
    prompt:{text,items:[],queued:true,clsRecovery:true,lanReceiptKey:'cls-'+batch}});
  return !!result?.turn;
 }finally{db.close()}
}
try{
 const sent=await deliver(JSON.parse(readFileSync(0,'utf8')));
 console.log(JSON.stringify({sent}));
}catch{console.log(JSON.stringify({sent:false}))}
