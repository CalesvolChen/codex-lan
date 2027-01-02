import fs from 'node:fs';
import {projectFile,replyImage} from './library.mjs';
import path from 'node:path';
import {homedir,tmpdir} from 'node:os';
export function models(){
 try{return JSON.parse(fs.readFileSync(path.join(homedir(),'.codex','models_cache.json'),'utf8')).models.filter(m=>m.visibility==='list').map(m=>({model:m.slug,fast:!!m.service_tiers?.some(t=>t.id==='priority'),levels:m.supported_reasoning_levels.map(l=>l.effort)}))}
 catch{return []}
}
export function defaultModel(){
 const available=models();
 if(!available.length)return {};
 let slug,effort;
 try{
  const header=fs.readFileSync(path.join(homedir(),'.codex','config.toml'),'utf8').split(/^\s*\[/m)[0];
  slug=header.match(/^\s*model\s*=\s*['"]([^'"]+)/m)?.[1];
  effort=header.match(/^\s*model_reasoning_effort\s*=\s*['"]([^'"]+)/m)?.[1];
 }catch{}
 const selected=available.find(x=>x.model===slug)||available[0];
 return {model:selected.model,effort:selected.levels.includes(effort)?effort:selected.levels.includes('medium')?'medium':selected.levels[0]};
}
export function settings(b){
 if(!b.model&&!b.fast)return {};
 if(!models().some(m=>m.model===b.model&&(b.fast!==true||m.fast)&&m.levels.includes(b.effort)))throw Error('model');
 return {model:b.model,reasoningEffort:b.effort,...(b.fast===true?{serviceTier:'priority'}:{})}
}
export function workspace(record){
 record.exec("CREATE TABLE IF NOT EXISTS marks(id TEXT PRIMARY KEY,pin INTEGER DEFAULT 0,folder TEXT DEFAULT '',seen TEXT DEFAULT '')");
 const get=record.prepare('SELECT * FROM marks WHERE id=?');
 function mark(id,key,value){
  if(!['folder','seen'].includes(key))return false;
  if(key==='folder'&&!['','trash','archive'].includes(value))return false;
  record.prepare('INSERT INTO marks(id,'+key+') VALUES(?,?) ON CONFLICT(id) DO UPDATE SET '+key+'=excluded.'+key).run(id,value);
  return true;
 }
 function enrich(page,flags){
  for(const t of page.threads){
   let m=get.get(t.id);
   if(!m&&t.archived)m={folder:''};
   if(!m){mark(t.id,'seen',t.turn+'|'+t.status);m=get.get(t.id)}
   t.folder=t.archived||m.folder?'archive':'';
   t.legacyFolder=t.archived?'':m.folder;
   const state=t.turn+'|'+t.status;
   const pc=flags?.[t.id];
   const completed=t.status==='completed'&&(t.activity??'idle')==='idle'&&!t.folder&&!(t.queued>0)&&!t.queueIssue;
   t.unread=completed&&(typeof pc==='boolean'?pc:m.seen!==state);
   if(!t.archived&&pc===false&&m.seen!==state)mark(t.id,'seen',state);
  }
  return page
 }
 return {enrich,mark}
}
export function find(db,available,b,group=t=>t){
 const term=String(b.query||'').trim().toLowerCase().slice(0,120),matches=[];
 const directory=b.directory===true&&!!b.id;
 if(!term&&!directory)return {matches};
 return db('thread_history_1',d=>{
  const q=d.prepare("SELECT rollout_ordinal AS pos,created_at_ms AS time,item_json FROM thread_items WHERE thread_id=? AND rollout_ordinal<? AND item_type IN ('agentMessage','userMessage') ORDER BY rollout_ordinal DESC LIMIT 100");
  let n=0;
  const start=b.cursor?available.findIndex(t=>t.id===b.cursor):Math.max(0,b.index|0);
  for(let i=Math.max(0,start);i<available.length;i++){
   const t=available[i];if(b.id&&b.id!==t.id)continue;
   const g=group(t);
   if(b.project&&b.project!==g.projectKey)continue;
   let before=i===start&&Number.isSafeInteger(b.before)?b.before:Number.MAX_SAFE_INTEGER;
   for(;;){
    const rows=q.all(t.id,before);
    for(const row of rows){
     before=row.pos;
     const m=JSON.parse(row.item_json),user=m.type==='userMessage';
     if((directory?user:!b.role||b.role===(user?'user':'assistant'))&&(!b.since||row.time>=b.since)){
      const image=user&&m.content?.some(c=>['image','localImage'].includes(c.type));
      let s=String((user?m.content?.filter(c=>c.type==='text').map(c=>c.text).join(' '):assistantText(m.text))||'');
      if(!s&&image)s='〔图片〕';
      if(s.startsWith('<send_user_message_question_reply>')){
       try{s=JSON.parse(s.slice(s.indexOf('>')+1,s.lastIndexOf('</'))).map(x=>x.answer).join(' ')}catch{}
      }
      const at=s.toLowerCase().indexOf(term);
      const picture=image||/!\[[^\]]*\]\(/.test(s);
      const type=!b.kind||b.kind==='image'&&picture||b.kind==='code'&&/~~~|\x60{3}/.test(s)||b.kind==='text'&&!picture&&!/~~~|\x60{3}/.test(s);
      if(at>=0&&type&&(s||directory))matches.push({id:t.id,title:t.title?.slice(0,60),project:g.project,user,time:row.time,pos:before,text:s.slice(Math.max(at-28,0),at+100)||'〔附件〕'});
     }
     if(++n>=1500||matches.length>=30)return {matches,next:{index:i,cursor:t.id,before}};
    }
    if(rows.length<100)break;
   }
  }
  return {matches};
 })
}
// Resolve only bytes actually embedded in the selected tool call. Never open a tool-provided URI.
const formats=new Map([['image/png','png'],['image/jpeg','jpg'],['image/gif','gif'],['image/webp','webp'],
 ['audio/wav','wav'],['audio/mpeg','mp3'],['audio/mp4','m4a'],['application/pdf','pdf']]);
export function toolParts(m){
 const content=m.result?.content;
 if(m.type!=='mcpToolCall'||!Array.isArray(content))return [];
 return content.flatMap((p,index)=>{
  const data=p?.resource?.blob??p?.data;
  if(typeof data!=='string'||!data.length||!['image','audio','resource'].includes(p.type))return [];
  const ext=formats.get(p.resource?.mimeType||p.mimeType)||'bin';
  const size=Buffer.byteLength(data,'base64');
  return [{index,name:'tool-'+(index+1)+'.'+ext,size,data}];
 });
}
export function tasks(db,t,b={}){
 const steps=db('thread_history_1',d=>d.prepare("SELECT rollout_ordinal AS pos,item_json FROM thread_items WHERE thread_id=? AND rollout_ordinal<? AND item_type IN ('commandExecution','fileChange','plan','collabAgentToolCall','mcpToolCall','webSearch') ORDER BY rollout_ordinal DESC LIMIT ?").all(t.id,b.before||Number.MAX_SAFE_INTEGER,b.detail===true?1:30).map(r=>{
  const m=JSON.parse(r.item_json);
  let title=m.command||m.tool||m.query||m.type;
  if(b.compact===true&&m.type==='mcpToolCall')return {pos:r.pos,title:String(title).slice(0,100),type:m.type,state:m.status||'',deferred:true};
  let body=m.aggregatedOutput??m.text??'';
  if(m.type==='commandExecution'&&typeof body==='string'&&body.includes('\uFFFD')){
   // The stored text has already lost bytes. Preserve readable lines and mark any gaps.
   body=body.replace(/^.*\uFFFD.*$/gm,'[这行命令输出编码异常，无法还原]').replace(/(\[这行命令输出编码异常，无法还原\]\r?\n)+/g,'[部分命令输出编码异常，无法还原]\n');
  }
  if(m.type==='fileChange')body=(m.changes||[]).map(c=>c.path+'\n'+c.diff).join('\n');
  if(m.agentsStates)body=JSON.stringify(m.agentsStates,null,2);
  if(m.type==='mcpToolCall'){
   const result=m.result||{},parts=[];
   if(m.error)parts.push(JSON.stringify(m.error,null,2));
   for(const part of Array.isArray(result.content)?result.content:[]){
    if(part.type==='text')parts.push(part.text);
    else if(part.type==='image'||part.type==='audio')parts.push('['+part.type+' · '+(part.mimeType||'')+']');
    else parts.push(JSON.stringify(part,(k,v)=>k==='blob'?'[binary]':v,2));
   }
   const structured=result.structuredContent??result.structured_content;
   if(structured!=null)parts.push(JSON.stringify(structured,null,2));
   if(!parts.length)parts.push(JSON.stringify(result,null,2));
   body=parts.join('\n');
  }
  return {assets:toolParts(m).map(({index,name,size})=>({index,name,size})),pos:r.pos,title:String(title).slice(0,4096),type:m.type,state:m.status||'',body:String(body).slice(b.offset||0,(b.offset||0)+65536),cut:String(body).length>(b.offset||0)+65536}
 }));
 return {model:t.model,effort:t.reasoning_effort,tokens:t.tokens_used,steps}
}
// Coalesce a trailing group of creation cards without exposing desktop IDs.
function creationSummary(value,partial){
 if(!value.includes('::created-thread')&&!(partial&&value.includes('::')))return value;
 const lines=value.trimEnd().split('\n');
 let i=lines.length-1,count=0;
 const last=lines[i];
 if(partial&&last.startsWith('::')&&('::created-thread{'.startsWith(last)||
    (last.startsWith('::created-thread{')&&!last.includes('}'))))i--;
 while(i>=0){
  if(!lines[i].trim()){i--;continue}
  if(!/^::created-thread\{\s*threadId="[\da-f]{8}(?:-[\da-f]{4}){3}-[\da-f]{12}"\s*\}\s*$/iu.test(lines[i]))break;
  count++;i--;
 }
 if(!count&&i===lines.length-1)return value;
 // A streamed Markdown example may not have its closing fence yet.
 let fence='';
 for(let j=0;j<=i;j++){
  const marker=lines[j].match(/^ {0,3}(`{3,}|~{3,})(.*)$/);
  if(!marker)continue;
  if(!fence)fence=marker[1];
  else if(marker[1].startsWith(fence)&&!marker[2].trim())fence='';
 }
 if(fence)return value;
 const body=lines.slice(0,i+1).join('\n').trimEnd();
 return count?[body,`已创建 ${count} 个会话。`].filter(Boolean).join('\n\n'):body;
}

// Convert stand-alone desktop events only. Preserve examples, code and user messages.
export function assistantText(value,partial=false){
 if(typeof value!=='string')return value;
 // A desktop inbox action is an envelope, not part of the Markdown reply.
 // Only handle a standalone trailing directive. Leave examples and code intact.
 const tail=value.trimEnd(),start=tail.lastIndexOf('\n')+1;
 const last=tail.slice(start);
 if(last.startsWith('::inbox-item{')||(partial&&last.startsWith('::')&&'::inbox-item{'.startsWith(last))){
  const prefix=tail.slice(0,start).trimEnd();
  const match=last.match(/^::inbox-item\{\s*title="((?:\\.|[^"\\])*)"\s+summary="((?:\\.|[^"\\])*)"\s*\}$/u);
  if(match)return creationSummary(prefix,false)||[match[1],match[2]].filter(Boolean).join('\n\n').replace(/\\(["\\])/g,'$1');
  if(partial)return creationSummary(prefix,true);
 }
 value=creationSummary(value,partial);
 const body=value.trim();
 if(body.startsWith('::browser-complete{')){
  const match=body.match(/^::browser-complete\{\s*title="((?:\\.|[^"\\])*)"\s*\}$/u);
  if(match)return match[1].replace(/\\(["\\])/g,'$1');
  if(partial&&!body.includes('}'))return '';
 }
 if(body.startsWith('<heartbeat>')){
  if(partial&&!body.includes('</heartbeat>'))return '';
  const envelope=body.match(/^<heartbeat>\s*<automation_id>[^<]+<\/automation_id>\s*<decision>([A-Z_]+)<\/decision>\s*(?:<message>([\s\S]*?)<\/message>)?\s*<\/heartbeat>$/);
  if(envelope){
   const text=(envelope[2]||'').trim();
   return text?text.replace(/^<!\[CDATA\[([\s\S]*)\]\]>$/,'$1').replace(/&lt;/g,'<').replace(/&gt;/g,'>').replace(/&quot;/g,'"').replace(/&apos;/g,"'").replace(/&amp;/g,'&'):'自动检查已完成';
  }
 }
 return value;
}

// Validate embedded project media before advertising it to the mobile renderer.
function imageHeader(file,video=false){
 const fd=fs.openSync(file,'r');
 try{
  const header=Buffer.alloc(12);
  fs.readSync(fd,header,0,12,0);
  if(video)return header.toString("ascii",4,8)==="ftyp"||header.readUInt32BE(0)===0x1a45dfa3;
  return /^(89504e470d0a1a0a|ffd8ff|474946383[79]61|52494646........57454250)/.test(header.toString('hex'));
 }finally{fs.closeSync(fd)}
}
// Only a structured desktop paste may reference Temp. Never resolve a
// clipboard path from Markdown, the attachment preamble or an assistant reply.
const clipboardName=/^codex-clipboard-[\da-f]{8}-(?:[\da-f]{4}-){3}[\da-f]{12}\.(?:png|jpe?g|webp|gif)$/i;
function clipboardImage(file){
 if(!file||!path.isAbsolute(file)||!clipboardName.test(path.basename(file)))return;
 const dir=path.dirname(file).toLowerCase();
 if(dir!==path.resolve(tmpdir()).toLowerCase()&&
   (!process.env.LOCALAPPDATA||dir!==path.resolve(process.env.LOCALAPPDATA,'Temp').toLowerCase()))return;
 const p=path.resolve(file);
 try{
  const stat=fs.lstatSync(p);
  if(!stat.isFile()||stat.nlink!==1||stat.size>16777216||
     fs.realpathSync.native(p).toLowerCase()!==p.toLowerCase()||!imageHeader(p))return;
  return {name:path.basename(p),size:stat.size,path:p};
 }catch{return;}
}
// Only explicitly linked deliverables in this thread's dated visualization directory.
function threadAsset(file,id,root){
 if(!/^[a-f0-9-]{36}$/i.test(id)||!path.isAbsolute(file)||file.split(/[\\/]/).includes('..'))return false;
 const parts=path.relative(root,file).split(path.sep);
 if(parts.length<5||parts.slice(4).some(x=>x.startsWith(".")||/[<>:"|?*]/.test(x))||!/^20\d\d\/\d\d\/\d\d$/.test(parts.slice(0,3).join('/'))||
    parts[3]!==id||!/^[^:<>\\/?*|"]+\.(png|jpe?g|gif|webp|html|zip)$/i.test(parts.at(-1)))return false;
 return fs.realpathSync.native(file)===path.join(fs.realpathSync.native(root),...parts);
}
export function media(m,t,root,visualRoot=path.join(homedir(),'.codex','visualizations')){
 const links=[];
 const cwd=t.cwd.startsWith('\\\\?\\')?t.cwd.slice(4):t.cwd;
 const dirs=[path.join(root,'attachments'),...(/^[a-z]:[\\/]/i.test(cwd)?[path.join(cwd,'outputs')]:[])];
 const user=m.type==='userMessage';
 for(const item of user?m.content||[]:[{type:'text',text:m.text}]){
  const local=user&&item.type==='localImage';
  const v=local?item.path:item.type==='text'?item.text:'';
  if(local){
   const image=clipboardImage(v);
   if(image){links.push(image);continue;}
  }
  if(!v)continue;
  const paths=Array.from(v.matchAll(/\]\((<[^<>\r\n]{1,1024}>|(?:[^()\r\n]|\([^()\r\n]{0,256}\)){1,1024}?)(?:[ \t]+(?:"[^"\r\n]*"|'[^'\r\n]*'))?\)/g),x=>({
   path:x[1],embedded:/!\[[^\]\r\n]*$/.test(v.slice(Math.max(0,x.index-512),x.index))
  }));
  if(local)paths.push({path:v});
  for(const {path:source,embedded} of paths)try{
   let p=source;
   p=decodeURIComponent(p.replace(/^<(.+)>$/,'$1')).replace(/^\/([A-Za-z]:)/,'$1');
   const agent=m.type==='agentMessage';
   if(agent&&/\.(png|jpe?g|gif|webp)$/i.test(p)){
    // Reject traversal before normalization. Denied images never fall through to downloads.
    if(p.split(/[\\/]/).includes('..')||/^(?:[\\/]|[a-z]:(?![\\/]))/i.test(p))continue;
    const project=/^[a-z]:[\\/]/i.test(cwd);
    if(!project&&!path.isAbsolute(p))continue;
    const resolved=path.resolve(project?cwd:'.',p);
    const inside=dir=>resolved.toLowerCase().startsWith((path.resolve(dir)+path.sep).toLowerCase());
    let base;
    if(inside(visualRoot)){
     if(!threadAsset(p,t.id,visualRoot))continue;
     base=path.join(visualRoot,...path.relative(visualRoot,resolved).split(path.sep).slice(0,4));
    }else if(inside(dirs[0])&&path.isAbsolute(p))base=dirs[0];
    else if(project&&inside(cwd))base=path.resolve(cwd);
    else continue;
    const item=replyImage(base,path.relative(base,resolved).replaceAll('\\','/'));
    if(imageHeader(item.path))links.push({...item,source});
    continue;
   }
   if(agent&&/^[a-z]:[\\/]/i.test(cwd)&&!p.split(/[\\/]/).includes('..')&&!/^(?:[\\/]{2}|[a-z]+:\/\/)/i.test(p)){
    const base=path.resolve(cwd),resolved=path.resolve(base,p);
    if(resolved.startsWith(base+path.sep)){
     const relative=path.relative(base,resolved).replaceAll('\\','/');
     const video=/\.(mp4|m4v|mov|webm)$/i.test(p);
     if(video||t.projectFiles){
      const item=projectFile(base,relative);
      if(video&&!imageHeader(resolved,true))continue;
      links.push({...item,source,projectDoc:!video});continue;
     }
    }
   }
   if(!/^[a-z]:[\\/][^:*?"<>|]+$/i.test(p)||!/\.(png|jpe?g|webp|gif|txt|md|pdf|json|csv|java|py|js|ts|html|mp4|mov|m4v|webm|mp3|wav|m4a|kt|cs|rs|go|css|xml|7z|zip|docx|xlsx|pptx)$/i.test(p))continue;
   const originalPath=p;
   p=path.resolve(p);
   const deliverable=m.type==='agentMessage'&&!embedded&&/\.(html|zip)$/i.test(p);
   if(!dirs.some(d=>p.startsWith(path.resolve(d)+path.sep))&&
      !(deliverable&&threadAsset(originalPath,t.id,visualRoot)))continue;
   if(fs.realpathSync.native(p).toLowerCase()!==p.toLowerCase())continue;
   const stat=fs.lstatSync(p);if(!stat.isFile()||stat.nlink!==1)continue;
   const name=path.basename(p),original=name.replace(/^\d+-/,'');
   const fileName=m.type==='userMessage'&&v.includes('[附件 '+original+'](')&&p.startsWith(path.resolve(dirs[0])+path.sep)?original:undefined;
   links.push({name,size:stat.size,path:p,fileName,source:deliverable||m.type==="agentMessage"&&/\.(mp4|mov|m4v|webm)$/i.test(p)?source:undefined});
  }catch{}
 }
 return links
}
