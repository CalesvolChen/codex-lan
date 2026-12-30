import {randomUUID} from 'node:crypto';
export function queue(db,{claimed,state,deliver,authorized,timeout=16000,now=Date.now}){
 db.exec("CREATE TABLE IF NOT EXISTS queues(thread TEXT PRIMARY KEY,doc TEXT);CREATE TABLE IF NOT EXISTS queuedKeys(k TEXT PRIMARY KEY);");
 const failures=new Map(),running=new Set();
 const read=db.prepare('SELECT doc FROM queues WHERE thread=?');
 const store=db.prepare('INSERT OR REPLACE INTO queues VALUES(?,?)');
 const load=id=>JSON.parse(read.get(id)?.doc||'null')||{revision:0,items:[],paused:false,reason:''};
 const save=(id,d)=>{d.revision++;store.run(id,JSON.stringify(d));return expose(d)};
 const expose=d=>({...d,items:d.items.map(({owner,...rest})=>rest)});
 const pause=(id,d,reason)=>{d.paused=true;d.reason=reason;return save(id,d)};
 function action(id,b,owner,cur){
  const d=load(id),op=b.op;
  if(!op)return expose(d);
  if(d.busy||claimed.has(id)||d.revision!==b.revision)return null;
  let i=d.items.findIndex(x=>x.key===b.key);
  if(op==='add'||op==='edit'){
   if(typeof b.text!=='string'||!b.text.trim()||b.text.length>32000)return null;
   if(op==='add'){
    if(!cur.turn||cur.turn!==b.turn||d.items.length>=30||!/^[-a-f0-9]{36}$/.test(b.request))return null;
    if(!db.prepare('INSERT OR IGNORE INTO queuedKeys VALUES(?)').run(b.request).changes)return null;
    if(!d.items.length){d.anchor=b.turn;d.paused=false;d.reason=''}
    d.items.push({key:randomUUID(),owner,text:b.text,model:b.model||'',fast:b.fast===true,effort:b.effort||'',at:Date.now()});
   }else if(i>=0){d.items[i].text=b.text;d.items[i].owner=owner}else return null;
  }else if(op==='pause')return pause(id,d,'手动暂停');
  else if(op==='resume'){
   if(!cur.turn||b.turn!==cur.turn)return null;
   d.anchor=cur.turn;d.paused=false;d.reason='';d.recovered=true;
  }else if(i>=0&&op==='drop')d.items.splice(i,1);
  else if(i>=0&&op==='move'&&Number.isInteger(b.index)&&b.index>=0&&b.index<d.items.length)d.items.splice(b.index,0,...d.items.splice(i,1));
  else return null;
  if(!d.items.length){d.paused=false;d.reason='';d.recovered=false}
  return save(id,d);
 }
 async function run(id){
  if(claimed.has(id))return;
  let d=load(id);
  if(d.paused||!d.items.length)return;
  if(d.busy){d.busy=false;return pause(id,d,'电脑服务重启，先核对是否已送达')}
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
  if(!authorized(head.owner))return pause(id,d,'发送设备已移除');
  claimed.add(id);
  try{
   d.busy=true;save(id,d);
   const sent=await deliver(id,d.anchor,head);
   if(!sent?.turn||typeof sent.turn!=='string'||sent.turn===d.anchor)throw Error('uncertain');
   d.items.shift();d.anchor=sent.turn;d.last={at:Date.now(),turn:sent.turn,key:head.key};d.busy=false;d.recovered=false;
   save(id,d);
  }catch{d.busy=false;pause(id,d,'送达未确认，请核对记录后再继续')}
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
 return {action,tick,issues};
}
