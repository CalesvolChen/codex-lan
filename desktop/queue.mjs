import {randomUUID} from 'node:crypto';
export function queue(db,{claimed,state,deliver,authorized,timeout=16000,now=Date.now}){
 db.exec("CREATE TABLE IF NOT EXISTS queues(thread TEXT PRIMARY KEY,doc TEXT);CREATE TABLE IF NOT EXISTS queuedKeys(k TEXT PRIMARY KEY);");
 db.exec('CREATE TABLE IF NOT EXISTS queueReceipts(k TEXT PRIMARY KEY,thread TEXT,device TEXT)');
 const accepted=db.prepare('SELECT 1 FROM queueReceipts WHERE k=? AND thread=? AND device=?');
 const failures=new Map(),running=new Set();
 const read=db.prepare('SELECT doc FROM queues WHERE thread=?');
 const store=db.prepare('INSERT OR REPLACE INTO queues VALUES(?,?)');
 const load=id=>JSON.parse(read.get(id)?.doc||'null')||{revision:0,items:[],paused:false,reason:''};
 const save=(id,d)=>{d.revision++;store.run(id,JSON.stringify(d));return expose(d)};
 const expose=d=>({...d,held:held(d),items:d.items.map(({owner,attachments,...rest})=>rest)});
 const held=d=>d.items.some(i=>i.held);
 const lock=d=>{d.paused=true;d.reason='等待管理员接管 · 设备权限已撤销'};
 function affected(match,cancel=false,commit=false,names=new Map()){
  const found=[];
  for(const {thread,doc} of db.prepare('SELECT thread,doc FROM queues').all()){
   let d;try{d=JSON.parse(doc);if(!Array.isArray(d.items))continue}catch{continue}
   d.items=d.items.filter((item,index)=>{
    if(item.held||!match(item.owner,thread,item.project))return true;
    found.push({thread,key:item.key,owner:item.owner,busy:!!d.busy&&index===0});
    if(cancel&&!(d.busy&&index===0))return false;
    item.held=true;item.sourceName=names.get(item.owner);
    return true;
   });
   if(commit&&found.at(-1)?.thread===thread){
    if(held(d))lock(d);
    else if(!d.items.length){d.paused=false;d.reason=''}
    save(thread,d);
   }
  }
  return found;
 }
 const pause=(id,d,reason)=>{d.paused=true;d.reason=reason;return save(id,d)};
 function action(id,b,owner,cur,project,attachments){
  const d=load(id),op=b.op;
  if(!op)return expose(d);
  if(held(d)&&!['take','drop'].includes(op))return null;
  if(d.busy||claimed.has(id)||d.revision!==b.revision)return null;
  let i=d.items.findIndex(x=>x.key===b.key);
  if(op==='take'&&i>=0&&d.items[i].project&&d.items[i].project!==project)return null;
  if(op==='add'||op==='edit'){
   if(typeof b.text!=='string'||(!b.text.trim()&&!(op==='add'?attachments:d.items[i]?.attachments))||b.text.length>32000)return null;
   if(op==='add'){
    if(!cur.turn||cur.turn!==b.turn||d.items.length>=30||!/^[-a-f0-9]{36}$/.test(b.request))return null;
    if(!d.items.length){d.anchor=b.turn;d.paused=false;d.reason=''}
    d.items.push({key:randomUUID(),owner,project,text:b.text,...(attachments?{attachments,fileCount:b.files.length}:{}),model:b.model||'',fast:b.fast===true,effort:b.effort||'',at:Date.now()});
   }else if(i>=0){d.items[i].text=b.text;d.items[i].owner=owner;d.items[i].project=project}else return null;
  }else if(op==='take'&&i>=0&&d.items[i].held&&cur.turn&&cur.turn===b.turn){
   const item=d.items[i];delete item.held;delete item.project;item.owner=owner;
   if(!held(d)){d.anchor=cur.turn;d.paused=false;d.reason='';d.recovered=true}
  }else if(op==='pause')return pause(id,d,'手动暂停');
  else if(op==='resume'){
   if(!cur.turn||b.turn!==cur.turn)return null;
   d.anchor=cur.turn;d.paused=false;d.reason='';d.recovered=true;
  }else if(i>=0&&op==='drop')d.items.splice(i,1);
  else if(i>=0&&op==='move'&&Number.isInteger(b.index)&&b.index>=0&&b.index<d.items.length)d.items.splice(b.index,0,...d.items.splice(i,1));
  else return null;
  if(op==='drop'&&!held(d)&&d.paused&&d.items.length)d.reason='请核对剩余队列后恢复';
  if(!d.items.length){d.paused=false;d.reason='';d.recovered=false}
  if(op!=='add')return save(id,d);
  // One transaction keeps the deduplication key, receipt and item in sync.
  db.exec('SAVEPOINT enqueue');
  try{
   if(!db.prepare('INSERT OR IGNORE INTO queuedKeys VALUES(?)').run(b.request).changes)return null;
   db.prepare('INSERT INTO queueReceipts VALUES(?,?,?)').run(b.request,id,owner);
   db.exec('DELETE FROM queueReceipts WHERE rowid <= (SELECT rowid FROM queueReceipts ORDER BY rowid DESC LIMIT 1 OFFSET 256)');
   return save(id,d);
  }catch(error){
   db.exec('ROLLBACK TO enqueue');throw error;
  }finally{db.exec('RELEASE enqueue')}
 }
 async function run(id){
  if(claimed.has(id))return;
  let d=load(id);
  if(d.busy&&!claimed.has(id)){d.busy=false;return pause(id,d,'电脑服务重启，先核对是否已送达')}
  if(d.paused||held(d)||!d.items.length)return;

  const head=d.items[0];
  const last=failures.get(id);
  if(last?.revision===d.revision&&last.next>now())return;
  let timer,s;
  try{
   s=await Promise.race([state(id),new Promise((_,reject)=>{timer=setTimeout(()=>reject(Error('timeout')),timeout)})]);
   if(!s)throw Error('offline');
   failures.delete(id);
  }catch{
   if(load(id).revision!==d.revision||claimed.has(id))return;
   const count=last?.revision===d.revision?last.count+1:1;
   if(count>=3){failures.delete(id);return pause(id,d,'连续三次无法检查状态，请检查桌面连接后恢复')}
   failures.set(id,{revision:d.revision,count,next:now()+2000*2**(count-1)});
   return;
  }finally{clearTimeout(timer)}
  if(!s||claimed.has(id)||load(id).revision!==d.revision)return;
  if(s.turn!==d.anchor){
   if(Date.now()-(d.last?.at||0)<10000)return;
   return pause(id,d,'轮次已变化，请核对后继续')
  }
  if(['approval','input'].includes(s.activity))return pause(id,d,'等待审批或回复');
  if(s.status==='inProgress'||s.activity!=='idle')return;
  if(s.status!=='completed'&&!(d.recovered&&['interrupted','failed'].includes(s.status)))return pause(id,d,'上一轮未成功完成');
  if(!authorized(head.owner,id,head.project))return pause(id,d,'发送设备已移除');
  claimed.add(id);
  try{
   d.busy=true;save(id,d);
   const sent=await deliver(id,d.anchor,head);
   if(!sent?.turn||typeof sent.turn!=='string'||sent.turn===d.anchor)throw Error('uncertain');
   d=load(id); // Revocation may have held or removed later items during delivery.
   d.items.shift();
   if(!d.items.length){d.paused=false;d.reason=''}
   d.anchor=sent.turn;d.last={at:Date.now(),turn:sent.turn,key:head.key};d.busy=false;d.recovered=false;
   save(id,d);
  }catch{d=load(id);d.busy=false;pause(id,d,'送达未确认，请核对记录后再继续')}
  finally{claimed.delete(id)}
 }
 async function tick(){
  const rows=db.prepare("SELECT thread FROM queues WHERE CASE WHEN json_valid(doc) THEN json_array_length(doc,'$.items')>0 AND json_extract(doc,'$.paused')=0 END").all();
  await Promise.all(rows.map(async({thread})=>{
   if(running.has(thread))return;
   running.add(thread);
   try{await run(thread)}catch{console.error('Queue check failed')}finally{running.delete(thread)}
  }));
 }
 function issues(){
  const result=new Map();
  for(const {thread,doc} of db.prepare("SELECT thread,doc FROM queues").iterate()){
   try{const d=JSON.parse(doc);if(d.paused&&d.items.length)result.set(thread,d.reason)}
   catch{result.set(thread,'队列记录无法读取')}
  }
  return result;
 }
 db.exec("UPDATE queues SET doc=json_set(doc,'$.busy',0,'$.paused',1,'$.reason','电脑服务重启，先核对是否已送达') WHERE json_valid(doc) AND json_extract(doc,'$.busy')=1");
 return {action,tick,issues,affected,
  accepted(id,owner,key){return typeof key==='string'&&!!accepted.get(key,id,owner)},
  mine(id,owner){const d=load(id);return {revision:d.revision,paused:d.paused,items:d.items.filter(i=>i.owner===owner&&!i.held).map(({text,key,fileCount})=>({text,key,...(fileCount?{fileCount}:{})}))}},
  valid(id,key){return load(id).items.some(i=>i.key===key&&!i.held)}
 };
}
