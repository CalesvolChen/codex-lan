import {existsSync,readFileSync,writeFileSync,mkdirSync,realpathSync,renameSync,unlinkSync} from 'node:fs';
import {join} from 'node:path';
import {fileURLToPath} from 'node:url';
import {board} from './board.mjs';

const [action,folder]=process.argv.slice(2);
if(!['enable','disable','status'].includes(action)||!folder)throw Error('node desktop/steward/manage.mjs enable|disable|status <项目目录>');
const root=realpathSync.native(folder);
if(action==='status'){
 const db=board(root);
 console.log(JSON.stringify(db.list(),null,2));
 db.close();
}else{
 const dir=join(root,'.codex'),file=join(dir,'config.toml');
 const start='# >>> Codex LAN project steward',end='# <<< Codex LAN project steward';
 const old=existsSync(file)?readFileSync(file,'utf8'):'';
 const at=old.indexOf(start),last=old.indexOf(end);
 if((at<0)!==(last<0)||last<at||at!==old.lastIndexOf(start)||last!==old.lastIndexOf(end))throw Error('管家配置标记异常，未修改');
 let next=at<0?old:old.slice(0,at)+old.slice(last+end.length).replace(/^\r?\n/,'');
 if(action==='enable'){
  if(/\[mcp_servers\.project_steward\]/.test(next))throw Error('已有同名服务，未修改');
  const host=fileURLToPath(new URL('./host.mjs',import.meta.url));
  const args=['--no-warnings',host,'hook',root];
  if([host,root].some(s=>/[\r\n"$`%]/.test(s)))throw Error('路径含 shell 特殊字符，未修改');
  const command='node '+args.map(s=>'"'+s.replaceAll('\\','/')+'"').join(' ');
  const quote=JSON.stringify;
  const lines=[start,'[mcp_servers.project_steward]','command = '+quote(process.execPath),'args = '+quote(['--no-warnings',host,'mcp',root])];
  for(const event of ['UserPromptSubmit','PreToolUse','PostToolUse','Stop','Interrupt','SessionEnd']){
   lines.push('[[hooks.'+event+']]');
   if(event.endsWith('ToolUse'))lines.push('matcher = "^(Bash|apply_patch|Edit|Write)$"');
   lines.push('[[hooks.'+event+'.hooks]]','type = "command"','command = '+quote(command),'timeout = 8');
  }
  next+=(next&&!next.endsWith('\n')?'\n':'')+lines.concat(end,'').join('\n');
 }
 if(next!==old){
  mkdirSync(dir,{recursive:true});
  if(realpathSync.native(dir)!==dir)throw Error('配置目录重定向，未修改');
  if(!next)unlinkSync(file);
  else{
   const tmp=file+'.'+process.pid+'.tmp';
   writeFileSync(tmp,next,{flag:'wx',mode:0o600});
   renameSync(tmp,file);
  }
 }
 console.log(action==='enable'?'已写入项目配置，请在 Codex 审阅 /hooks 并检查 /mcp 后开启新会话。':'已移除管家配置，重新加载项目生效。');
}
