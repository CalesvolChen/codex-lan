import fs from 'node:fs';
import {join} from 'node:path';
import {homedir} from 'node:os';

export function inventory(home=homedir()){
 const rows=[],seen=new Set();
 const dirs=p=>{try{return fs.readdirSync(p,{withFileTypes:true}).filter(x=>x.isDirectory()&&!x.isSymbolicLink()).map(x=>x.name)}catch{return []}};
 function skills(root,source){
  for(const name of dirs(root)){
   if(name==='.system'){skills(join(root,name),source);continue}
   const file=join(root,name,'SKILL.md');
   if(!/^[\p{L}\d._-]{1,120}$/u.test(name)||!fs.lstatSync(file,{throwIfNoEntry:false})?.isFile())continue;
   const key=source?source+':'+name:name;
   if(!seen.has(key)){rows.push({name:key,type:'skill'});seen.add(key)}
  }
 }
 for(const dir of ['.codex','.agents'])skills(join(home,dir,'skills'),'');
 const cache=join(home,'.codex','plugins','cache');
 for(const market of dirs(cache))for(const name of dirs(join(cache,market))){
  if(!/^[\w.-]+$/.test(name))continue;
  const dir=join(cache,market,name),version=dirs(dir).sort((a,b)=>a.localeCompare(b,undefined,{numeric:true})).at(-1);
  if(!version)continue;
  rows.push({name,type:'plugin'});skills(join(dir,version,'skills'),name)
 }
 return {rows:rows.slice(0,600)}
}
export const stepFailed=m=>m.status==='failed'||typeof m.exitCode==='number'&&m.exitCode!==0;
export function activityCard(d,id,turn){
 const raw=d.prepare("SELECT item_json,created_at_ms AS time FROM thread_items WHERE thread_id=? AND turn_id=? AND item_type IN ('commandExecution','fileChange','plan','collabAgentToolCall','mcpToolCall','webSearch') ORDER BY rollout_ordinal DESC LIMIT 100").all(id,turn);
 let plus=0,minus=0,fail=0,agents=0,plan='';
 const paths=new Map(),recent=[];
 for(const r of raw){
  const m=JSON.parse(r.item_json);
  if(m.type==='plan'&&!plan)plan=String(m.text||'').slice(0,5000);
  if(m.type==='collabAgentToolCall')agents++;
  if(stepFailed(m))fail++;
  for(const c of m.changes||[]){
   const file=paths.get(c.path)||{name:String(c.path).split(/[\\/]/).pop(),plus:0,minus:0};
   paths.set(c.path,file);
   for(const line of String(c.diff||'').split('\n')){
    if(line.startsWith('+')&&!line.startsWith('+++ ')){plus++;file.plus++}
    if(line.startsWith('-')&&!line.startsWith('--- ')){minus++;file.minus++}
   }
  }
  if(recent.length<6)recent.push({type:m.type,state:m.status,time:r.time})
 }
 return {count:raw.length,files:paths.size,changes:Array.from(paths.values()).slice(0,100),plus,minus,agents,fail,plan,recent}
}
export function related(db,t,b,root,media){
 const rows=[];const offset=Number.isSafeInteger(b.offset)&&b.offset>=0?b.offset:0;
 const items=db('thread_history_1',d=>d.prepare("SELECT thread_id AS id,rollout_ordinal AS pos,created_at_ms AS time,item_json FROM thread_items WHERE thread_id=? AND item_type IN ('userMessage','agentMessage') ORDER BY created_at_ms DESC,rollout_ordinal DESC LIMIT 120 OFFSET ?").all(t.id,offset));
 for(const r of items){
  const target=t;
  const msg=JSON.parse(r.item_json);
  media(msg,target,root).forEach(({name,size},index)=>rows.push({id:r.id,title:target.title,time:r.time,pos:r.pos,index,name,size,uploaded:msg.type==='userMessage'}))
 }
 return {rows,next:items.length===120?offset+120:null}
}

// Only use a bounded, authenticated thread's own Codex usage events.
export function usage(db,id){
 try{
  const path=db('state_5',d=>d.prepare('SELECT rollout_path FROM threads WHERE id=?').get(id)?.rollout_path);
  if(!path||!path.endsWith('.jsonl')||!path.includes(id))return {};
  const f=fs.realpathSync.native(path),dir=fs.realpathSync.native(join(homedir(),'.codex','sessions'));
  if(!f.toLowerCase().startsWith(dir.toLowerCase()+'\\')||!fs.statSync(f).isFile())return {};
  const fd=fs.openSync(f,'r');
  try{
   const size=fs.fstatSync(fd).size,n=Math.min(size,2*1024*1024),buf=Buffer.alloc(n);
   fs.readSync(fd,buf,0,n,size-n);
   for(const line of buf.toString('utf8').split('\n').reverse()){
    if(!line.includes('"token_count"'))continue;
    let e;try{e=JSON.parse(line)}catch{continue}
    const info=e.payload?.info;
    if(e.type!=='event_msg'||e.payload.type!=='token_count'||!info?.last_token_usage)continue;
    const {total_tokens:used,input_tokens:input,output_tokens:output}=info.last_token_usage;
    return {used,input,output,window:info.model_context_window,at:e.timestamp};
   }
  }finally{fs.closeSync(fd)}
 }catch{}
 return {}
}
export async function expandMentions(text,cwd,authorized,call){
 const re=/【(技能|插件)·([^】\r\n]{1,160})】/gu;
 const all=Array.from(text.matchAll(re));
 if(!all.length)return {text,items:[]};
 if(!authorized||all.length>15)throw Error('mentions');
 const catalog=await call(null,null,{catalog:cwd});
 const items=[];const rendered=text.replace(re,(match,kind,name)=>{
  const skill=kind==='技能';
  const options=catalog.rows.filter(r=>r.type===(skill?'skill':'plugin')&&r.name===name&&r.enabled!==false);
  if(options.length!==1)throw Error('missing or ambiguous reference');
  const x=options[0];
  const item=skill?{type:'skill',name,path:x.path}:{type:'mention',name,path:'plugin://'+x.pluginId};
  if(!items.some(y=>y.path===item.path))items.push(item);
  return '$'+name
 });
 return {text:rendered,items}
}
