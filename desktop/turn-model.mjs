// Historical labels are derived from the turn, never from current preferences.
import {DatabaseSync} from 'node:sqlite';
import {homedir} from 'node:os';
import {join,sep,basename,resolve} from 'node:path';
import {openSync,closeSync,readSync,realpathSync,fstatSync} from 'node:fs';

const cache=new Map();
const clean=value=>typeof value==='string'&&/^[a-z0-9._:-]{1,96}$/i.test(value)?value:null;
function settings(row,id){
 const p=row?.payload;
 if(row?.type==='event_msg'&&p?.type==='thread_settings_applied'&&p.thread_id===id)return p.thread_settings;
}
export function turnLabel(lines,start,id,turn,limit){
 const event=lines[start]?.payload;
 if(event?.type!=='task_started'||event.turn_id!==turn)return null;
 let applied=settings(lines[start-1],id),context;
 for(let i=start+1;i<lines.length&&i<start+limit;i++){
  const row=lines[i],p=row?.payload;
  if(p?.type==='task_started'||p?.type==='task_complete'||p?.type==='user_message'||p?.type==='item_completed'&&p.item?.type==='userMessage')break;
  if(row?.type==='turn_context'){
   if(p?.turn_id!==turn)break;
   context=p;
  }
  if(p?.type==='thread_settings_applied')applied=settings(row,id);
 }
 if(!context)return null;
 const model=clean(context.model),effort=clean(context.effort);
 if(!model&&!effort)return null;
 const matches=model&&effort&&applied?.model===model&&applied?.reasoning_effort===effort;
 const tier=context.service_tier??(matches?applied.service_tier:null);
 return {model,effort,fast:tier==='priority'?true:tier==='default'||tier==='standard'?false:null};
}

function parse(line){
 if(!line||line.length>65536)return null;
 try{return JSON.parse(line)}catch{return null}
}
function lookup(fd,stat,id,row,budget){
 const {turn,offset,limit}=row;
 if(!Number.isSafeInteger(offset)||offset<0||offset>=stat.size||limit<1)return null;
 const key=[stat.dev,stat.ino,id,turn,offset,limit].join('/');
 const hit=cache.get(key);
 if(hit&&hit.end<=stat.size)return hit.value;
 // Read only a bounded window around this turn. Do not retain message bodies.
 const before=Math.min(16384,offset),size=Math.min(before+524288,stat.size-offset+before,budget.left);
 if(size<=before)return null;
 let buf=Buffer.allocUnsafe(Math.min(size,32768)),n=0,cursor=before;
 const lines=[];
 while(n<size){
  if(n===buf.length){
   const bigger=Buffer.allocUnsafe(Math.min(size,buf.length*2));
   buf.copy(bigger);buf=bigger;
  }
  const bytes=readSync(fd,buf,n,buf.length-n,offset-before+n);
  if(!bytes)break;
  n+=bytes;budget.left-=bytes;
  if(!lines.length)lines.push(parse(buf.toString('utf8',0,before).trimEnd().split('\n').at(-1)));
  while(lines.length<=Math.min(limit,128)){
   const end=buf.subarray(0,n).indexOf(10,cursor);
   if(end<0)break;
   const line=buf.toString('utf8',cursor,Math.min(cursor+160,end));
   lines.push(line.includes('"turn_context"')||line.includes('"event_msg"')?parse(buf.toString('utf8',cursor,end)):null);
   cursor=end+1;
  }
  if(lines.length>Math.min(limit,128))break;
 }
 // Large attachments can exceed the window after a complete turn_context.
 // A matched context is still authoritative even if the message spans megabytes.
 const value=turnLabel(lines,1,id,turn,limit);
 if(value&&(lines.length>limit||value.fast!==null)){
  if(cache.size>=4096)cache.delete(cache.keys().next().value);
  cache.set(key,{value,end:offset+cursor-before});
 }
 return value;
}

export function labelTurns(db,id,users,result){
 if(!users.length||!/^[-a-f0-9]{36}$/i.test(id))return;
 let state,fd;
 try{
  const root=join(homedir(),'.codex');
  if(resolve(db.location())!==resolve(root,'thread_history_1.sqlite'))return;
  state=new DatabaseSync(join(root,'state_5.sqlite'),{readOnly:true,timeout:80});
  const path=state.prepare('SELECT rollout_path FROM threads WHERE id=?').get(id)?.rollout_path;
  if(!path)return;
  const file=realpathSync.native(path);
  if(!basename(file).endsWith(id+'.jsonl')||!['sessions','archived_sessions'].some(dir=>{
   try{return file.startsWith(realpathSync.native(join(root,dir))+sep)}catch{return false}
  }))return;
  fd=openSync(file,'r');
  const stat=fstatSync(fd,{bigint:false});
  if(!stat.isFile())return;
  const query=db.prepare(`SELECT t.turn_id AS turn,t.rollout_byte_offset AS offset,
   (SELECT min(i.rollout_ordinal) FROM thread_items i WHERE i.thread_id=t.thread_id AND i.turn_id=t.turn_id AND i.item_type='userMessage')-t.rollout_ordinal AS 'limit'
   FROM thread_turns t WHERE t.thread_id=? AND t.turn_id=?`);
  const budget={left:8*1024*1024};
  for(const user of users){
   const row=query.get(id,user.turn);
   const usage=row&&lookup(fd,stat,id,row,budget);
   if(usage)result.set(user.pos,{...result.get(user.pos),turnModel:usage});
  }
 }catch{/* Older history schemas and missing rollout files must not break chat. */}
 finally{if(fd!==undefined)closeSync(fd);state?.close()}
}
