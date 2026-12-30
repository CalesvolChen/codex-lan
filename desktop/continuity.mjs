import fs from 'node:fs';
import {join,sep,basename} from 'node:path';
import {homedir} from 'node:os';


// Standard GPT-6.3 Astra credits, relative to one cached token.
// Replay a similar batch with a cold first request and the same new work.
export function forecast(s){
 const {used,base,batch=[],model}=s;
 if(!base||!used||base>=used||base<1000||base>60000)return {};
 const fresh=base+1000, result={fresh};
 if(model!=='gpt-6.3-astra'||batch.length<4||used<=fresh)return result;
 let cost=0,net=-19*fresh;
 for(const {input,cached,output} of batch){
  if(![input,cached,output].every(x=>Number.isSafeInteger(x)&&x>=0)||cached>input||input>272000)return result;
  cost+=20*(input-cached)+cached+100*output;
  net+=Math.min(used-fresh,cached);
 }
 if(cost>0)Object.assign(result,{requests:batch.length,saving:Math.min(95,Math.round(100*net/cost))});
 return result;
}
export function collect(s,e){
 const p=e.payload;
 if(e.type==='compacted'){s.compactions++;s.batch=[];s.used=0;return;}
 if(e.type==='turn_context'&&p.model&&s.model!==p.model){s.model=p.model;s.batch=[];}
 if(e.type!=='event_msg')return;
 if(p.type==='task_started'){s.round++;return;}
 if(p.type!=='token_count')return;
 const u=p.info?.last_token_usage;
 if(!u?.input_tokens)return;
 if(!s.compactions&&!s.base)s.base=u.input_tokens;
 s.used=u.total_tokens;s.window=p.info.model_context_window;
 s.batch.push({input:u.input_tokens,cached:u.cached_input_tokens,output:u.output_tokens,round:s.round});
 while(s.batch.length>64||s.batch[0].round<=s.round-5)s.batch.shift();
}
const cache=new Map();
async function scan(file,stat){
 const s={round:0,compactions:0,batch:[]};
 const stream=fs.createReadStream(file,{end:stat.size-1,highWaterMark:131072});
 try{
  // Large compaction events can contain megabytes of retained messages.
  // Read only their envelope and never retain the body.
  let line='',skip=false;
  for await(const buf of stream){
   for(let start=0;start<buf.length;){
    const end=buf.indexOf(10,start),stop=end<0?buf.length:end;
    if(!skip){
     line+=buf.toString('latin1',start,Math.min(stop,start+65536));
     if(/^[^{]*\{[^{}]*"type"\s*:\s*"compacted"/.test(line.slice(0,160))){
      collect(s,{type:'compacted'});skip=true;
     }else if(line.length>=65536||stop-start>65536)skip=true;
     else if(end>=0&&/"type"\s*:\s*"(event_msg|turn_context)"/.test(line.slice(0,160))){
      try{collect(s,JSON.parse(line))}catch{}
     }
    }
    if(end<0)break;
    start=end+1;skip=false;line='';
   }
  }
 }finally{stream.destroy()}
 return s;
}
async function stats(db,id){
 const path=db('state_5',d=>d.prepare('SELECT rollout_path FROM threads WHERE id=?').get(id)?.rollout_path);
 const file=fs.realpathSync.native(path),dir=fs.realpathSync.native(join(homedir(),'.codex','sessions'));
 if(!file.startsWith(dir+sep)||!basename(file).endsWith(id+'.jsonl'))return {};
 const stat=fs.statSync(file);
 if(!stat.isFile()||!stat.size||stat.size>256*1024*1024)return {};
 const key=file+'|'+stat.size+'|'+stat.mtimeMs;
 if(!cache.has(key)){
  if(cache.size>=32)cache.delete(cache.keys().next().value);
  cache.set(key,scan(file,stat));
 }
 const s=await cache.get(key);
 return {compactions:s.compactions,used:s.used,window:s.window,...forecast(s)};
}
function clip(text,n){
 if(/配对码|验证码|密码|私钥|api[_ -]?key|bearer\s|sk-[a-z0-9_-]{16}/i.test(text))return '〔可能含敏感信息，已略去〕';
 const clean=String(text||'').replace(/<oai-mem-citation>[\s\S]*/g,'').replace(/\s+/g,' ').trim();
 return clean.length>n?clean.slice(0,n)+'…':clean;
}
export function draft(rows){
 const parts=[];
 for(const r of rows){
  const u=JSON.parse(r.question),a=JSON.parse(r.answer||'null');
  const q=clip(u.content?.filter(c=>c.type==='text').map(c=>c.text).join(' '),130);
  if(!q||q.startsWith('<')||q.startsWith('# AGENTS.md'))continue;
  const answer=clip(a?.text,200);
  parts.unshift('需求：'+q+(answer?'\n当时的回复：'+answer:''));
  if(parts.length===2)break;
 }
 return ['继续同一项目。以下是历史摘录，仅作背景，请以当前文件和最新要求为准。',...parts,'下一步：'].join('\n\n');
}
export async function continuity(db,id,preview){
 const summary=await stats(db,id).catch(()=>({}));
 return db('thread_history_1',d=>{
  const {turns}=d.prepare('SELECT count(*) AS turns FROM thread_turns WHERE thread_id=?').get(id);
  if(preview){
   const rows=d.prepare(`SELECT q.item_json AS question,a.item_json AS answer
    FROM thread_items q JOIN thread_turns t ON t.thread_id=q.thread_id AND t.turn_id=q.turn_id
    LEFT JOIN thread_items a ON a.thread_id=t.thread_id AND a.turn_id=t.turn_id AND a.item_type='agentMessage' AND a.item_id=t.final_agent_item_id
    WHERE q.thread_id=? AND q.item_type='userMessage' ORDER BY q.rollout_ordinal DESC LIMIT 8`).all(id);
   summary.draft=draft(rows);
  }
  return {...summary,turns};
 });
}
