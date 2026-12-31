import fs from 'node:fs';
import {createHash} from 'node:crypto';
import {join} from 'node:path';

export function release(xml){
 const version=/android:versionName="(\d+\.\d+\.\d+)"/.exec(xml)?.[1];
 const code=Number(/android:versionCode="(\d+)"/.exec(xml)?.[1]);
 if(!version||!code)throw Error('Missing LAN version');
 return {version,code,protocol:2};
}
function accepted(home,build,hash){
 // Download approval is opt-in and independent of device registration.
 if(!home)return true;
 let rules;
 try{rules=JSON.parse(fs.readFileSync(join(home,'policy.json')))}
 catch(error){if(error.code==='ENOENT')return true;throw error}
 if(rules.schema!==1||typeof rules.acceptedDownloadsOnly!=='boolean')return false;
 if(!rules.acceptedDownloadsOnly)return true;
 if(rules.orderedAcceptance!==true)return false;
 const bytes=fs.readFileSync(join(home,'profile.json'));
 const profile=JSON.parse(bytes);
 const tests=profile.devices.filter(d=>d.role==='test');
 if(profile.schema!==1||!['maintainer','contributor'].includes(profile.role)||!tests.length)return false;
 const record=JSON.parse(fs.readFileSync(join(home,'acceptance',hash+'.json')));
 return record.profile===createHash('sha256').update(bytes).digest('hex').toUpperCase()
  &&record.apk===hash&&record.version===build.version&&record.code===String(build.code)
  &&Array.isArray(record.passed)&&record.passed.length===tests.length
  &&tests.every((d,i)=>d.id===record.passed[i]);
}
export function verifiedApk(build,dir='../dist',home=process.env.LOCALAPPDATA&&join(process.env.LOCALAPPDATA,'CodexLAN','development')){
 try{
  const meta=fs.readFileSync(dir+'/Codex-LAN.sha256','ascii').trim();
  const data=fs.readFileSync(dir+'/Codex-LAN.apk');
  const hash=createHash('sha256').update(data).digest('hex').toUpperCase();
  if(meta===[build.version,build.code,hash].join(' ')&&accepted(home,build,hash))return data;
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
 db.exec('CREATE TABLE IF NOT EXISTS delivery_dispatch(request TEXT PRIMARY KEY,token TEXT NOT NULL,pid INTEGER NOT NULL,started INTEGER NOT NULL DEFAULT 0)');
 const stage=db.prepare('INSERT INTO delivery_dispatch(request,token,pid) VALUES(?,?,?)');
 const launch=db.prepare('UPDATE delivery_dispatch SET started=1 WHERE request=? AND token=? AND started=0');
 const release=db.prepare('DELETE FROM delivery_dispatch WHERE request=? AND token=? AND started=0');
 const pending=db.prepare('SELECT token,creating FROM delivery_dispatch JOIN delivery_owner USING(request) JOIN sent ON id=request WHERE request=? AND device=? AND started=1 AND result IS NULL');
 function abandon(request,token){
  db.exec('BEGIN IMMEDIATE');
  try{
   if(release.run(request,token).changes){
    if(!db.prepare('DELETE FROM sent WHERE id=? AND result IS NULL').run(request).changes)throw Error('Already settled');
    db.prepare('DELETE FROM delivery_owner WHERE request=?').run(request);
    db.prepare('DELETE FROM delivery_refusal WHERE request=?').run(request);
   }
   db.exec('COMMIT');
  }catch(e){db.exec('ROLLBACK');throw e}
 }
 const reason=db.prepare('SELECT reason FROM delivery_refusal WHERE request=?');
 const add=db.prepare('INSERT INTO sent VALUES (?,?,NULL)');
 const own=db.prepare('INSERT INTO delivery_owner VALUES(?,?,?)');
 const lookup=db.prepare('SELECT result,creating FROM sent JOIN delivery_owner ON request=id WHERE request=? AND device=?');
 return {
  begin(request,stamp,device,create,token){
   db.exec('BEGIN IMMEDIATE');
   try{add.run(request,stamp);own.run(request,device,Number(create));if(token)stage.run(request,token,process.pid);db.exec('COMMIT')}
   catch(e){db.exec('ROLLBACK');throw e}
  },
  dispatch(request,token){
   if(!launch.run(request,token).changes)throw Error('Dispatch no longer owned');
  },
  abandon,
  recover(){
   // Only release work that could not have crossed the send boundary.
   db.exec('DELETE FROM delivery_dispatch WHERE request IN (SELECT id FROM sent WHERE result IS NOT NULL)');
   for(const row of db.prepare('SELECT * FROM delivery_dispatch WHERE started=0').all()){
    try{process.kill(row.pid,0)}catch(e){if(e.code==='ESRCH')abandon(row.request,row.token)}
   }
  },
  preparing(request){
   return !!db.prepare('SELECT 1 FROM delivery_dispatch WHERE request=? AND started=0').get(request);
  },
  async reconcile(request,device,read){
   const row=pending.get(request,device);
   if(!row)return;
   const result=await read(row.token);
   if(typeof result?.turn!=='string'||!result.turn)return;
   if(row.creating&&(typeof result.id!=='string'||!result.id))return;
   const value=row.creating?JSON.stringify({id:result.id,turn:result.turn}):result.turn;
   db.prepare('UPDATE sent SET result=? WHERE id=? AND result IS NULL').run(value,request);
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
