import fs from 'node:fs';
import {createHash} from 'node:crypto';

export function release(xml){
 const version=/android:versionName="(\d+\.\d+\.\d+)"/.exec(xml)?.[1];
 const code=Number(/android:versionCode="(\d+)"/.exec(xml)?.[1]);
 if(!version||!code)throw Error('Missing LAN version');
 return {version,code,protocol:2};
}
export function verifiedApk(build,dir='../dist'){
 try{
  const meta=fs.readFileSync(dir+'/Codex-LAN.sha256','ascii').trim();
  const data=fs.readFileSync(dir+'/Codex-LAN.apk');
  const hash=createHash('sha256').update(data).digest('hex').toUpperCase();
  if(meta===[build.version,build.code,hash].join(' '))return data;
 }catch{}
 return null;
}
export function schema(db){
 try{
  db('state_5',d=>d.prepare('SELECT id,archived,project_id,name,title,updated_at,model,tokens_used,reasoning_effort,cwd,source,creator_account_id,creator_user_id FROM threads LIMIT 0').all());
  db('thread_history_1',d=>{
   d.prepare('SELECT thread_id,turn_id,status,started_at,duration_ms,completed_at,rollout_ordinal,final_agent_item_id FROM thread_turns LIMIT 0').all();
   d.prepare('SELECT thread_id,turn_id,rollout_ordinal,created_at_ms,item_json,item_type FROM thread_items LIMIT 0').all();
  });
  return true;
 }catch{return false}
}
export function missing(features){
 return Object.entries({live:'任务状态',send:'发送',stop:'停止',create:'新建',fork:'分支',dictate:'听写',answer:'问答',review:'审批'})
  .filter(([name])=>!features.includes(name)).map(([,label])=>label);
}
// Both receipt endpoints must distinguish a refusal from an unknown outcome.
export function unresolved(result){
 if(result==='')return {state:'notSent',confirmed:false};
 if(result==null)return {state:'pending',confirmed:false,pending:true};
 return null;
}
export function deliveries(db){
 db.exec('CREATE TABLE IF NOT EXISTS delivery_owner(request TEXT PRIMARY KEY,device TEXT,creating INTEGER)');
 db.exec('CREATE TABLE IF NOT EXISTS delivery_refusal(request TEXT PRIMARY KEY,reason TEXT)');
 const reason=db.prepare('SELECT reason FROM delivery_refusal WHERE request=?');
 const add=db.prepare('INSERT INTO sent VALUES (?,?,NULL)');
 const own=db.prepare('INSERT INTO delivery_owner VALUES(?,?,?)');
 const lookup=db.prepare('SELECT result,creating FROM sent JOIN delivery_owner ON request=id WHERE request=? AND device=?');
 return {
  begin(request,stamp,device,create){
   db.exec('BEGIN IMMEDIATE');
   try{add.run(request,stamp);own.run(request,device,Number(create));db.exec('COMMIT')}
   catch(e){db.exec('ROLLBACK');throw e}
  },
  // Empty result is a definitive refusal before dispatch. NULL stays indeterminate.
  notSent(request,device,why){
   const updated=db.prepare(`UPDATE sent SET result='' WHERE id=? AND result IS NULL AND EXISTS
    (SELECT 1 FROM delivery_owner WHERE request=sent.id AND device=? AND creating=0)`).run(request,device);
   if(updated.changes&&['unavailable','connection','access','changed'].includes(why))
    db.prepare('INSERT INTO delivery_refusal VALUES(?,?)').run(request,why);
  },
  status(request,device){
   const row=lookup.get(request,device);
   if(!row)return {state:'unknown'};
   const outcome=unresolved(row.result);
   if(outcome?.state==='notSent'){
    const why=reason.get(request);
    if(why)return {...outcome,reason:why.reason};
   }
   if(outcome)return outcome;
   return {state:'delivered',...(row.creating?JSON.parse(row.result):{turn:row.result})};
  }
 };
}
