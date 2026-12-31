import {join} from 'node:path';
import {homedir} from 'node:os';
import {existsSync,readFileSync,mkdirSync,renameSync,writeFileSync,lstatSync} from 'node:fs';
import {createHash} from 'node:crypto';

const home=process.env.CODEX_HOME||join(homedir(),'.codex');
export const config=join(home,'config.toml');
const modules=['host.mjs','board.mjs','registry.mjs'].map(name=>[name,readFileSync(new URL(name,import.meta.url))]);
const hash=createHash('sha256');
for(const [,data] of modules)hash.update(data);
const runtime=join(home,'cls-runtime',hash.digest('hex').slice(0,20));
export const host=join(runtime,'host.mjs');
const start='# >>> CLS global',end='# <<< CLS global';
const read=f=>existsSync(f)?readFileSync(f,'utf8'):'';
function block(){
 const quote=JSON.stringify;
 const lines=[start,'[mcp_servers.project_steward]','command = '+quote(process.execPath),'args = '+quote(['--no-warnings',host,'global-mcp'])];
 if(/[\r\n"$`%]/.test(host+process.execPath))throw Error('全局运行目录包含特殊字符');
 const command='node --no-warnings "'+host.replaceAll('\\','/')+'" global-hook';
 for(const event of ['UserPromptSubmit','PreToolUse','PostToolUse','Stop','SessionEnd']){
  lines.push('[[hooks.'+event+']]');
  if(event.endsWith('ToolUse'))lines.push('matcher = "^(Bash|apply_patch|Edit|Write)$"');
  lines.push('[[hooks.'+event+'.hooks]]','type = "command"','command = '+quote(command),'timeout = 8');
 }
 return lines.concat(end,'').join('\n');
}
export function installed(){
 return read(config).replaceAll('\r\n','\n').includes(block().trimEnd())&&modules.every(([name,data])=>existsSync(join(runtime,name))&&readFileSync(join(runtime,name)).equals(data));
}
export function install(){
 if(installed())return false;
 const old=read(config);
 const a=old.indexOf(start),b=old.indexOf(end);
 if((a<0)!==(b<0)||b<a||a!==old.lastIndexOf(start)||b!==old.lastIndexOf(end))throw Error('全局 CLS 配置标记异常');
 const rest=a<0?old:old.slice(0,a)+old.slice(b+end.length).replace(/^\r?\n/,'');
 if(/\[\s*mcp_servers\s*\.\s*["']?project_steward\b/.test(rest))throw Error('已有同名全局 MCP，未覆盖');
 if(existsSync(config)&&lstatSync(config).isSymbolicLink())throw Error('全局配置重定向');
 mkdirSync(runtime,{recursive:true});
 for(const [name,data] of modules){
  const dest=join(runtime,name);
  if(!existsSync(dest))writeFileSync(dest,data,{flag:'wx'});
  if(!readFileSync(dest).equals(data))throw Error('运行组件校验失败');
 }
 const tmp=config+'.cls-'+process.pid;
 if(read(config)!==old)throw Error('全局配置已变化，请重试');
 writeFileSync(tmp,rest+(rest&&!rest.endsWith('\n')?'\n':'')+block(),{flag:'wx',mode:0o600});
 renameSync(tmp,config);
 return true;
}
