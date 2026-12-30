import os from 'node:os';
import {createHash} from 'node:crypto';

export function historyDelta(page,request){
 const tag=createHash('sha256').update(JSON.stringify([page.messages,page.more,page.parent,page.turn,page.status])).digest('hex');
 if(!request.before&&request.messageTag===tag){
  const {messages,...metadata}=page;
  return {...metadata,messageTag:tag,metadataOnly:true};
 }
 return {...page,messageTag:tag};
}
let incoming=0,outgoing=0,trafficAt=Date.now(),traffic={};
export function trafficSample(rx=0,tx=0){
 incoming+=rx;outgoing+=tx;
 const now=Date.now(),span=now-trafficAt;
 if(span>=1000){
  traffic={rx:Math.round(incoming*1000/span),tx:Math.round(outgoing*1000/span)};
  incoming=outgoing=0;trafficAt=now;
 }
 return traffic;
}
import fs from 'node:fs';
import {execFile} from 'node:child_process';
import {join} from 'node:path';

export function coordination(db){
 db.exec("CREATE TABLE IF NOT EXISTS handoff(thread TEXT PRIMARY KEY, rev INTEGER NOT NULL, draft TEXT, pos INTEGER, updated INTEGER)");
 const get=db.prepare('SELECT rev,draft,pos,updated FROM handoff WHERE thread=?');
 const up=db.prepare('INSERT INTO handoff VALUES(?,?,?,?,?) ON CONFLICT(thread) DO UPDATE SET rev=excluded.rev,draft=excluded.draft,pos=excluded.pos,updated=excluded.updated');
 const read=id=>get.get(id)??{rev:0,draft:'',pos:null,updated:0};
 function exchange(id,b){
  const cur=read(id);
  if(!Object.hasOwn(b,'draft')&&!Object.hasOwn(b,'pos'))return cur;
  if(b.rev!==cur.rev)return {...cur,conflict:true};
  const {draft=cur.draft,pos=cur.pos}=b;
  if(typeof draft!=='string'||draft.length>32000||pos!==null&&(!Number.isSafeInteger(pos)||pos<0))return null;
  if(cur.draft!==draft||pos!==cur.pos)up.run(id,cur.rev+1,draft,pos,Date.now());
  return read(id);
 }
 const revisions=db.prepare('SELECT thread,rev FROM handoff');
 const queues=db.prepare("SELECT thread,json_extract(doc,'$.revision') AS revision,json_array_length(doc,'$.items') AS queued FROM queues WHERE json_valid(doc)");
 function annotate(page){
  const rev=new Map(revisions.all().map(x=>[x.thread,x.rev]));
  const q=new Map(queues.all().map(x=>[x.thread,x]));
  for(const t of page.threads){
   t.handoff=rev.get(t.id)||0;
   t.queueRevision=q.get(t.id)?.revision||0;
   t.queued=q.get(t.id)?.queued||0;
  }
  return page;
 }
 return {exchange,annotate};
}
function sample(){
 let idle=0,total=0;
 for(const {times} of os.cpus()){idle+=times.idle;total+=Object.values(times).reduce((a,b)=>a+b,0)}
 return {idle,total};
}
let last=sample(),previous=Date.now(),cpu=null,gpu=null,checked=0;
export function machine(){
 const now=Date.now();
 if(now-previous>=1000){
  const next=sample();
  if(next.total>last.total)cpu=Math.round(100*(1-(next.idle-last.idle)/(next.total-last.total)));
  last=next;previous=now;
 }
 if(now-checked>10000){
  checked=now;
  const exe=join(process.env.SystemRoot||'C:\\Windows','System32','nvidia-smi.exe');
  if(fs.existsSync(exe))execFile(exe,['--query-gpu=utilization.gpu,memory.used,memory.total','--format=csv,noheader,nounits'],{windowsHide:true,timeout:2500},(err,out)=>{
   const values=out?.trim().split(/\r?\n/)[0].split(',').map(Number);
   gpu=!err&&values?.length===3&&values.every(Number.isFinite)?values:null;
  });
 }
 let free=null;
 try{const s=fs.statfsSync(os.homedir());free=s.bavail*s.bsize}catch{}
 return {...trafficSample(),cpu,gpu,free,total:os.totalmem(),available:os.freemem(),uptime:Math.floor(process.uptime())};
}
