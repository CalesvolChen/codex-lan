import {createHash} from 'node:crypto';
import {resolve} from 'node:path';

export const gitLock='@版本管理';
const legacy='@构建安装',build='@构建',device='@设备';
const kind=s=>s.split('/')[0];
export function overlaps(a,b){
 if(a===b)return true;
 const x=kind(a),y=kind(b);
 if(a===legacy||b===legacy)return [build,device].includes(a===legacy?y:x);
 if(x!==y||![build,device].includes(x))return false;
 // Unknown targets cover the whole class. A transport number and a serial
 // may refer to the same device, so only compare like identifiers.
 return a===x||b===y||(x===device&&a.startsWith(device+'/transport-')!==b.startsWith(device+'/transport-'));
}
const digest=s=>createHash('sha256').update(s).digest('hex').slice(0,20);
function deviceKey(args){
 const pos=args.findIndex(a=>a==='-t'||a==='-s');
 const value=args[pos+1];
 if(pos<0||!value)return device;
 if(args[pos]==='-t')return /^\d+$/.test(value)?device+'/transport-'+Number(value):device;
 return /^[\w.:-]+$/.test(value)?device+'/serial-'+digest(value):device;
}
function verb(args){
 for(let i=0;i<args.length;i++){
  const arg=args[i];
  if(['-C','-c','--git-dir','--work-tree','--namespace','--config-env'].includes(arg)){i++;continue}
  if(!arg.startsWith('-'))return arg.toLowerCase();
 }
}
// Recognize common shell command positions. Quoted data, search patterns and
// comments are not commands. This is a coordination aid, not a shell sandbox.
function* statements(cmd){
 const tokens=cmd.matchAll(/"(?:[\x60\\][\s\S]|[^"\\\x60])*"|'(?:''|[^'])*'|#[^\r\n]*|[;|&\r\n{}()]|[^\s;|&'"\r\n{}()]+/g);
 let words=[];
 for(const [raw] of tokens){
  if(raw.startsWith('#'))continue;
  if(/^[;|&\r\n{}()]$/.test(raw)){
   if(words.length)yield words;
   words=[];
   continue;
  }
  const word=/^["']/.test(raw)?raw.slice(1,-1):raw;
  if(!words.length&&(/^\$[\w:]+=$/.test(word)||word==='='||word==='.'))continue;
  if(word==='='&&words.length===1&&words[0].startsWith('$')){words=[];continue}
  words.push(words.length?word:word.replace(/^\$[\w:]+=/,''));
 }
 if(words.length)yield words;
}
const leaf=s=>s.replaceAll('\\','/').split('/').at(-1).toLowerCase().replace(/\.exe$/,'');
export function commands(h,path){
 const t=h.tool_input||{},cmd=String(t.command||t.cmd||''),cwd=resolve(h.cwd,t.workdir||'.');
 const files=new Set(),resources=new Set(),git=[];
 function visit(line,depth){
  for(const [exe,...args] of statements(line)){
   const name=leaf(exe);
   if(name==='git'){
    const op=verb(args);
    if(op==='stash'&&['list','show'].includes(args[args.indexOf(op)+1]))continue;
    if(/^(add|commit|push|merge|rebase|switch|checkout|reset|restore|pull|stash|cherry-pick|revert|apply|am|update-index|update-ref|rm|mv|clean|fetch)$/.test(op)){
     resources.add(gitLock);git.push(op);
    }
   }else if(name==='adb'||name==='$adb'){
    const action=args.findIndex(a=>/^(install(-multiple|-multi-package)?|uninstall|push|reboot|shell)$/.test(a));
    if(action>=0&&!(args[action]==='shell'&&['getprop','dumpsys'].includes(args[action+1])&&args.length<=action+3))
     resources.add(deviceKey(args));
   }else if(/^(set-content|add-content|out-file|remove-item)$/.test(name)){
    const target=args.find(a=>!a.startsWith('-'));
    if(target&&!/[$*?]/.test(target))files.add(path(resolve(cwd,target)));
   }else{
    let script=exe;
    if(/^(pwsh|powershell|cmd|bash|sh)$/.test(name)){
     const i=args.findIndex(a=>/^(-command|-c|\/c)$/i.test(a));
     if(i!==-1&&depth<3){visit(args.slice(i+1).join(' '),depth+1);continue}
     const pos=args.findIndex(a=>/^-file$/i.test(a));
     script=pos<0?args.find(a=>!a.startsWith('-')):args[pos+1];
     if(!script)continue;
    }
    const base=leaf(script);
    if(/^(gradlew(\.bat)?|build-tray\.ps1)$/.test(base)||(name==='npm'&&args[0]==='run'&&args[1]==='build'))resources.add(build);
    if(base==='build.ps1'){
     // Only private Codex LAN snapshot roots can run in parallel. Unknown
     // scripts or a shared output directory remain serialized.
     const file=/[$%*?]/.test(script)?null:path(resolve(cwd,script));
     resources.add(/^work\/[^/]+\/src\/build\.ps1$/i.test(file)?build+'/'+file.split('/')[1]:build);
    }
   }
  }
 }
 visit(cmd,0);
 return {files:[...files].filter(Boolean),resources:[...resources],git,
  id:digest(JSON.stringify([h.tool_use_id??h.tool_call_id??'',cwd,cmd]))};
}
