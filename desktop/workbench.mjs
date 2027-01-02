import fs from 'node:fs';
import path from 'node:path';
import {createHash,randomUUID} from 'node:crypto';
import {execFile} from 'node:child_process';
import {promisify} from 'node:util';
import {projectFile,safe} from './library.mjs';

const exec=promisify(execFile);
const digest=data=>createHash('sha256').update(data).digest('hex');
const reject=()=>{throw Error('unavailable')};
const same=(a,b)=>a.toLowerCase()===b.toLowerCase();
const conflict={conflict:true};
const locked=new Set();
function destination(base,name){
 if(!safe(name)||name.split('/').some(s=>s.startsWith('.'))||/[\u202a-\u202e\u2066-\u2069]/u.test(name))reject();
 const f=path.resolve(base,name),parent=path.dirname(f);
 if(!f.startsWith(base+path.sep)||!same(fs.realpathSync.native(parent),parent))reject();
 return f;
}
function read(base,name){
 destination(base,name);
 const {path:file,size}=projectFile(base,name);
 if(size>1048576)reject();
 const bytes=fs.readFileSync(file);
 const data=bytes.toString('utf8');
 if(data.includes('\0')||!Buffer.from(data).equals(bytes))reject();
 return {data,stamp:digest(bytes)};
}
function edit(base,b){
 const file=destination(base,b.path);
 if(b.op==='open')return read(base,b.path);
 if(b.op!=='create'&&read(base,b.path).stamp!==b.stamp)return conflict;
 if(b.op==='move'){
  const dest=destination(base,b.to);
  fs.linkSync(file,dest);
  try{fs.unlinkSync(file)}catch(e){fs.unlinkSync(dest);throw e}
  return {ok:true};
 }
 if(b.op==='delete'){fs.unlinkSync(file);return {ok:true}}
 if(typeof b.data!=='string'||b.data.includes('\0')||Buffer.byteLength(b.data)>1048576||Buffer.from(b.data).toString()!==b.data)reject();
 if(b.op==='create')fs.writeFileSync(file,b.data,{flag:'wx'});
 else{
  const tmp=path.join(path.dirname(file),'.'+randomUUID()+'.tmp');
  try{
   fs.writeFileSync(tmp,b.data,{flag:'wx',mode:fs.statSync(file).mode});
   if(read(base,b.path).stamp!==b.stamp)return conflict;
   fs.renameSync(tmp,file);
  }finally{fs.rmSync(tmp,{force:true})}
 }
 return {ok:true,stamp:digest(b.data)};
}
async function gitDesk(base,b,guard){
 const git=async(...args)=>{
  guard();
  return (await exec('git',['--no-pager','--literal-pathspecs','-c','core.fsmonitor=false','-c','core.quotePath=false',...args],
   {cwd:base,windowsHide:true,timeout:15000,maxBuffer:6000000,env:{...process.env,GIT_TERMINAL_PROMPT:'0',GCM_INTERACTIVE:'Never'}})).stdout;
 };
 if(!same(path.resolve((await git('rev-parse','--show-toplevel')).trim()),base))reject();
 if(b.op==='log'){
  if(!Number.isSafeInteger(b.offset)||b.offset<0)reject();
  const lines=(await git('log','--skip='+b.offset,'-51','--format=%h  %s')).trimEnd().split('\n');
  return {data:lines.slice(0,50).join('\n'),more:lines.length>50};
 }
 if(b.op==='refs')return {data:await git('branch','-a','--format=%(HEAD) %(refname:short)')};
 if(b.op==='trees'){
  const rows=(await git('worktree','list','--porcelain')).split('\n\n').filter(Boolean);
  return {data:rows.map(r=>[path.basename(r.split('\n')[0].slice(9)),r.match(/branch refs\/heads\/(.+)/)?.[1]||'HEAD',r.match(/HEAD (\w{10})/)?.[1]].join('  ')).join('\n')};
 }
 const head=await git('rev-parse','--verify','HEAD').catch(()=>'');
 const branch=(await git('branch','--show-current')).trim();
 const index=await git('ls-files','--stage','-z');
 const state=digest(JSON.stringify([head,branch,index]));
 if(b.op==='summary'||b.op==='commit'){
  const names=(await git('diff','--cached','--name-only','--no-renames','-z')).split('\0').filter(Boolean);
  if(!names.length||names.some(n=>!safe(n)||n.split('/').some(x=>x.startsWith('.'))))reject();
  if(b.op==='summary')return {stamp:state,data:names.join('\n'),branch};
  if(b.stamp!==state)return conflict;
  if(!branch||typeof b.message!=='string'||!b.message.trim()||b.message.length>4096)reject();
  await git('commit','-m',b.message);
  return {ok:true};
 }
 if(b.op==='branch'){
  if(!/^[a-zA-Z0-9][a-zA-Z0-9._/-]{0,149}$/.test(b.name)||typeof b.name!=='string')reject();
  await git('branch',b.name);
  return {ok:true};
 }
 if(!['patch','stage','unstage'].includes(b.op)||typeof b.staged!=='boolean')reject();
 const name=b.path,file=destination(base,name);
 const exists=fs.existsSync(file);
 if(exists)projectFile(base,name);
 const args=['diff','--src-prefix=a/','--dst-prefix=b/','--no-color','--no-ext-diff','--no-textconv','--no-renames',...(b.staged?['--cached']:[]),'--',name];
 const patch=await git(...args);
 const data=patch||(!b.staged&&exists?read(base,name).data:'');
 const stamp=digest(JSON.stringify([state,name,b.staged,data]));
 if(patch.includes('\ufffd')||/^Binary files /m.test(patch))reject();
 const [header,...chunks]=patch.split(/(?=^@@ -\d)/m);
 const hunks=chunks.length>1&&!/^(new file|deleted file|old mode|new mode)/m.test(header)?chunks:[];
 if(b.op==='patch')return {stamp,data,hunks:hunks.map(h=>h.split('\n',1)[0])};
 if(b.stamp!==stamp)return conflict;
 if(b.hunk!==undefined){
  if(!Number.isSafeInteger(b.hunk)||!hunks[b.hunk]||b.staged!==(b.op==='unstage'))reject();
  // Apply only server-generated bytes from this exact revision, never a client patch.
  guard();
  await new Promise((resolve,fail)=>{
   const child=execFile('git',['-c','core.fsmonitor=false','apply','--cached','--whitespace=nowarn',...(b.staged?['--reverse']:[]),'-'],
    {cwd:base,windowsHide:true,timeout:10000},err=>err?fail(err):resolve());
   child.stdin.on('error',fail);child.stdin.end(header+hunks[b.hunk]);
  });
  return {ok:true};
 }
 if(b.op==='stage'&&!b.staged)await git('add','--',name);
 else if(b.op==='unstage'&&b.staged){
  if(head)await git('restore','--staged','--',name);
  else await git('rm','--cached','--',name);
 }else reject();
 return {ok:true};
}

// Only a locally registered companion chooses a listener and the application it shares.
async function companion(root,base,b,guard){
 const kind=['screen','click'].includes(b.op)?'window':'terminal';
 const file=path.join(root,'desk-'+kind+'-'+digest(base.toLowerCase())+'.json');
 if(!fs.existsSync(file))return {offline:true};
 const {id,port,token}=JSON.parse(fs.readFileSync(file,'utf8'));
 if(!Number.isInteger(port)||port<1024||port>65535||!id||!token)reject();
 const input=b.op==='line'||b.op==='click';
 if(input&&b.session!==id)return conflict;
 if(b.op==='line'&&(typeof b.line!=='string'||b.line.length>4096||/[\x00-\x1f]/.test(b.line)))reject();
 if(b.op==='click'&&![b.x,b.y].every(x=>Number.isFinite(x)&&x>=0&&x<1))reject();
 guard();
 const r=await fetch('http://127.0.0.1:'+port+'/',{method:'POST',redirect:'error',signal:AbortSignal.timeout(4500),
  headers:{Authorization:'Bearer '+token},body:JSON.stringify({op:b.op,line:b.line,x:b.x,y:b.y,frame:b.frame})});
 if(!r.ok)reject();
 const data=await r.json();
 if(data.session!==id)reject();
 return data;
}
export async function workbench(root,base,b,guard){
 if(!base||path.parse(base).root===base||!same(fs.realpathSync.native(base),base))reject();
 guard();
 if(['screen','click','terminal','line'].includes(b.op))return companion(root,base,b,guard);
 const key=base.toLowerCase();
 if(locked.has(key))return conflict;
 locked.add(key);
 try{
  if(['open','save','create','move','delete'].includes(b.op))return edit(base,b);
  return await gitDesk(base,b,guard);
 }finally{locked.delete(key)}
}
