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
  const row=db.prepare(`SELECT cwd FROM threads WHERE id=? AND archived=0
    AND source='vscode' AND creator_account_id=? AND creator_user_id=?`);
  const valid=()=>{
   const target=row.get(thread,account,user);
   if(!target||realpathSync.native(resolve(target.cwd))!==realpathSync.native(resolve(cwd)))return false;
   const history=new DatabaseSync(join(homedir(),'.codex','thread_history_1.sqlite'),{readOnly:true,timeout:500});
   try{
    const last=history.prepare('SELECT turn_id,status FROM thread_turns WHERE thread_id=? ORDER BY rollout_ordinal DESC LIMIT 1').get(thread);
    return last?.turn_id===turn&&['completed','failed','interrupted'].includes(last.status);
   }finally{history.close()}
  };
  if(!valid())return false;
  const live=await call([thread]);
  if(!live?.states||live.states[thread])return false;
  const owner={account,user,cwd};
  const text='CLS 单次发布恢复，批次 '+batch+'。仅继续本会话原授权的发布。先核对管家、批次、验收、暂存范围和远端，按原约束审查交付并结案。审批被拒或状态不明时停止，不再唤醒。';
  const result=await guardedFollowUp({call,id:thread,previous:turn,owner,valid,
    prompt:{text,items:[],queued:true,clsRecovery:true,lanReceiptKey:'cls-'+batch}});
  return !!result?.turn;
 }finally{db.close()}
}
try{
 const sent=await deliver(JSON.parse(readFileSync(0,'utf8')));
 console.log(JSON.stringify({sent}));
}catch{console.log(JSON.stringify({sent:false}))}
