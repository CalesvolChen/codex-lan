import fs from 'node:fs';
import {randomUUID} from 'node:crypto';
import {thumbnail} from './poster.mjs';
import path from 'node:path';
import {execFile} from 'node:child_process';
import {promisify} from 'node:util';
import {createHash} from 'node:crypto';
const exec=promisify(execFile);
const allowed=/\.(md|txt|css|html|java|cs|py|js|mjs|jsx|tsx?|vue|rs|go|swift|cpp|hpp|c|h|kt|sql|xml|json|yaml|yml|ps1|sh|toml|gradle|dart|bat|cmd)$/i;
// Bind disk reads to a real local project root, even for nested working directories.
export function projectRoot(cwd,projects){
 if(typeof cwd!=='string')return;
 const native=p=>path.resolve(p.replace(/^\\\\\?\\/,'')),folder=native(cwd);
 const real=p=>fs.realpathSync.native(p).toLowerCase()===p.toLowerCase();
 try{
  if(!real(folder))return;
  return projects.flatMap(p=>p.rootPaths).map(native).filter(root=>root!==path.parse(root).root&&
   (folder.toLowerCase()===root.toLowerCase()||folder.toLowerCase().startsWith(root.toLowerCase()+path.sep)))
   .sort((a,b)=>b.length-a.length).find(real);
 }catch{return;}
}
export function safe(s){
 return typeof s==='string'&&s.split('/').every(x=>x&&!sensitive.test(x)&&!/^\.(?:config|codex|agents|local|npmrc|netrc|docker|pypirc)(?:$|[._-])/i.test(x)&&
  !/[\\:*?"<>|\x00-\x1f]|[ .]$|~\d|^(?:con|prn|aux|nul|com\d|lpt\d)(?:\.|$)|\.(?:pem|pfx|p12|jks|keystore|key)$/i.test(x));
}
function transferSize(base,name){
 const st=fs.lstatSync(path.join(base,name));
 return !allowed.test(name)||st.size>4194304?st.size:undefined;
}
export function projectFile(base,name){
 if(!safe(name)||base===path.parse(base).root)throw Error('name');
 return checkedFile(base,name);
}
// Images linked by an authorized reply may live in build or hidden tool folders.
const sensitive=/(?:^|[._ -])(?:git|svn|hg|ssh|aws|azure|gcloud|kube|gnupg|env|secrets?|credentials?|private|auth|tokens?|passwords?|passwd|keys?|api[_-]?key|id_rsa|cookies?|sessions?|wallet|certs?|keystore|recovery)(?:[._ -]|$)/i;
export function replyImage(base,name){
 if(!safe(name)||base===path.parse(base).root||!/\.(png|jpe?g|gif|webp)$/i.test(name)||
    name.split('/').some(x=>/^config$/i.test(x))||
    path.basename(name).startsWith('.'))throw Error('name');
 return checkedFile(base,name);
}
function checkedFile(base,name){
 const file=path.resolve(base,name);
 if(!file.startsWith(base+path.sep)||fs.realpathSync.native(file).toLowerCase()!==file.toLowerCase())throw Error('outside');
 const st=fs.lstatSync(file);
 if(!st.isFile()||st.nlink!==1)throw Error('file');
 return {path:file,name:path.basename(file),size:st.size};
}
function child(base,name){
 if(!safe(name))throw Error('name');
 const file=path.resolve(base,name);
 if(!file.startsWith(base+path.sep)||fs.realpathSync.native(file).toLowerCase()!==file.toLowerCase())throw Error('outside');
 const st=fs.lstatSync(file);
 if(st.isSymbolicLink()||(!st.isDirectory()&&(!st.isFile()||st.nlink!==1)))throw Error('type');
 return {file,st}
}
// A cursor holds traversal state only. Every returned path is checked again on open.
const searches=new Map();
async function* scan(base,q){
 const dirs=[''];
 while(dirs.length){
  const f=dirs.pop();
  let items;
  try{items=await fs.promises.readdir(f?child(base,f).file:base,{withFileTypes:true})}catch{continue}
  for(const e of items){
   const name=f?f+'/'+e.name:e.name;
   if(!safe(name)||e.isSymbolicLink())continue;
   if(e.isDirectory())dirs.push(name);
   else if(e.isFile()&&name.toLowerCase().includes(q)){
    try{const {st}=child(base,name);yield {path:name,size:!allowed.test(name)||st.size>4194304?st.size:undefined}}catch{}
   }
  }
  yield null;
 }
}
async function searchFiles(base,b){
 const q=String(b.query||'').toLowerCase(),rows=[],start=Date.now();
 for(const [key,value] of searches)if(value.until<start)searches.delete(key);
 const state=b.cursor?searches.get(b.cursor):{base,q,iter:scan(base,q),count:0};
 if(!state||state.base!==base||state.q!==q)return {reset:true,rows:[]};
 if(b.cursor)searches.delete(b.cursor);
 while(rows.length<100&&Date.now()-start<800){
  const {done,value}=await state.iter.next();
  if(done)return {rows,total:state.count+rows.length};
  if(value)rows.push(value);
 }
 const cursor=randomUUID();
 if(searches.size>=48)searches.delete(searches.keys().next().value);
 state.count+=rows.length;state.until=Date.now()+180000;
 searches.set(cursor,state);
 return {rows,total:state.count,cursor};
}
export async function review(base,b){
 if(!base||path.parse(base).root===base||fs.realpathSync.native(base).toLowerCase()!==base.toLowerCase())throw Error('base');
 const git=async args=>(await exec('git',['--no-pager','--no-optional-locks','-c','core.fsmonitor=false','-c','core.quotePath=false',...args],{cwd:base,windowsHide:true,timeout:6000,maxBuffer:6000000})).stdout;
 if(b.op==='preview'){
  const item=projectFile(base,b.path);

  if(b.name&&b.name!==item.name)throw Error('name');
  if(b.offset!=null)return part(item,b.offset);
  if(b.screen===true){
   const image=await thumbnail(item,true);
   if(!image)throw Error('preview');
   return image;
  }
  if(item.size>16777216)throw Error('limit');
  return {data:fs.readFileSync(item.path).toString('base64')};
 }
 if(b.op==='tree'){
  const dir=b.path?child(base,b.path).file:base;
  const rows=[];
  for(const entry of fs.readdirSync(dir,{withFileTypes:true})){
   const name=(b.path?b.path+'/':'')+entry.name;
   if(safe(name)&&!entry.isSymbolicLink()&&(entry.isDirectory()||entry.isFile()))rows.push({path:name,dir:entry.isDirectory(),size:entry.isFile()?transferSize(base,name):undefined})
  }
  rows.sort((a,b)=>Number(b.dir)-Number(a.dir)||a.path.localeCompare(b.path));
  return {rows:rows.slice(b.offset||0,(b.offset||0)+120),total:rows.length}
 }
 if(b.op==='read'){
  const {file,st}=child(base,b.path);
  if(st.isDirectory()||st.size>4194304)throw Error('limit');
  const data=fs.readFileSync(file,'utf8');
  if(data.includes('\0'))throw Error('binary');
  return {data}
 }
 if(b.op==='search')return searchFiles(base,b);
 if((await git(['rev-parse','--show-toplevel'])).trim().replaceAll('\\','/').toLowerCase()!==base.replaceAll('\\','/').toLowerCase())throw Error('repo');
 if(['git','diff','changes'].includes(b.op)){
  const top=(await git(['rev-parse','--show-toplevel'])).trim();
  if(path.resolve(top).toLowerCase()!==path.resolve(base).toLowerCase())throw Error('outside');
 }
 if(b.op==='git'){
  const [branch,log,refs,trees]=await Promise.all([git(['branch','--show-current']),git(['log','-20','--format=%h  %s']).catch(()=>''),git(['branch','--list','--format=%(refname:short)']),git(['worktree','list','--porcelain'])]);
  return {branch:branch.trim()||'分离 HEAD',log,refs,trees:trees.split('\n').filter(l=>l.startsWith('worktree ')).join('\n')}
 }
 const cmd=['diff','--no-ext-diff','--no-textconv','--no-color',...(b.staged?['--cached']:[])];
 if(b.baseRef!==undefined){
  if(typeof b.baseRef!=='string'||!b.baseRef||b.staged||!['diff','changes'].includes(b.op))throw Error('ref');
  const refs=(await git(['for-each-ref','--format=%(objectname) %(refname)','refs/heads/'])).split('\n');
  const line=refs.find(s=>s.split(' ')[1]==='refs/heads/'+b.baseRef);
  if(!line||!/^[a-f0-9]{40,64} /.test(line))throw Error('unknown branch');
  cmd.push(line.split(' ')[0],'HEAD')
 }
 if(b.op==='changes'){
  const lines=await git([...cmd,'--no-renames','--numstat','-z','--']);
  const rows=lines.split('\0').filter(Boolean).map(s=>{const [plus,minus,name]=s.split('\t');return {path:name,plus,minus}}).filter(x=>safe(x.path));
  if(!b.staged&&!b.baseRef)for(const name of (await git(['ls-files','--others','--exclude-standard','-z'])).split('\0'))if(safe(name))rows.push({path:name,new:true});
  return {rows,total:rows.length}
 }
 if(b.op==='diff'&&safe(b.path)){
  if(fs.existsSync(path.resolve(base,b.path)))child(base,b.path);
  return {data:await git([...cmd,'--',':(literal)'+b.path])}
 }
 throw Error('operation')
}
const sha=b=>createHash('sha256').update(b).digest('hex');
function requireSpace(dir,bytes){
 const {bavail,bsize}=fs.statfsSync(dir);
 if(bytes+64*1024*1024>bavail*bsize)throw Error('space');
}
export function transfer(root,device,b){
 if(!/^[a-f0-9]{64}$/.test(b.digest)||!Number.isSafeInteger(b.size)||b.size<0)throw Error('size');
 const dir=path.join(root,'chunks',device),file=path.join(dir,b.digest);
 fs.mkdirSync(dir,{recursive:true});
 const length=fs.statSync(file,{throwIfNoEntry:false})?.size||0;
 if(b.data==null){
  requireSpace(dir,b.size-length);
  if(!b.size&&b.digest===sha(Buffer.alloc(0)))fs.closeSync(fs.openSync(file,'a'));
 }
 if(b.data==null||length!==b.offset)return {offset:length};
 const bytes=Buffer.from(b.data,'base64');
 if(!bytes.length||bytes.length>524288||length+bytes.length>b.size||sha(bytes)!==b.check)throw Error('part');
 fs.appendFileSync(file,bytes);
 return {offset:length+bytes.length}
}
export async function assemble(root,device,text,files,manifest){
 if(!Array.isArray(files)||files.length>128)throw Error('sum');
 const items=[];let i=0;
 for(const f of files){
  if(!/^[a-f0-9]{64}$/.test(f.digest)||!Number.isSafeInteger(f.size)||f.size<0)throw Error('metadata');
  const src=path.join(root,'chunks',device,f.digest);
  if(fs.statSync(src).size!==f.size)throw Error('incomplete');
  const h=createHash('sha256');let header;
  for await(const buf of fs.createReadStream(src)){header??=buf.subarray(0,12);h.update(buf)}
  if(h.digest('hex')!==f.digest)throw Error('digest');
  const name=String(f.name).replace(/[^\p{L}\p{N}._ -]/gu,'_').slice(-120).replace(/[ .]+$/,'')||'file';
  const dst=path.join(root,'attachments',device,f.digest,(++i)+'-'+name);
  if(f.image&&!/^(89504e470d0a1a0a|ffd8ff|52494646........57454250)/.test(header.toString('hex')))throw Error('image');
  fs.mkdirSync(path.dirname(dst),{recursive:true});
  requireSpace(root,f.size);
  await fs.promises.copyFile(src,dst);
  manifest?.push({name,path:dst,size:f.size,image:!!f.image,digest:f.digest});
  if(f.image)items.push({type:'localImage',path:dst});
  else text+='\n[附件 '+name+']('+dst.replaceAll('\\','/')+')';
 }
 return {items,text}
}
export function part(item,offset){
 if(!Number.isSafeInteger(offset)||offset<0||(offset>=item.size&&item.size!==0)||offset>item.size)throw Error('range');
 const fd=fs.openSync(item.path,'r');
 try{
  const stat=fs.fstatSync(fd),buf=Buffer.alloc(Math.min(524288,item.size-offset));
  if(stat.size!==item.size||fs.readSync(fd,buf,0,buf.length,offset)!==buf.length)throw Error('changed');
  return {size:item.size,version:stat.mtimeMs+':'+stat.size,data:buf.toString('base64'),check:sha(buf)}
 }finally{fs.closeSync(fd)}
}
