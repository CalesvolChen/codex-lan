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
// Codex can insert its own trust tables before our trailing comment.
// Only the generated prefix belongs to CLS. Never move or regenerate trust entries.
function prefix(text){
 const a=text.indexOf(start),b=text.indexOf(end);
 if(a<0||b<a||a!==text.lastIndexOf(start)||b!==text.lastIndexOf(end))return '';
 const part=text.slice(a,b);
 const split=part.search(/^\s*\[hooks\.state(?:\.|\])/m);
 return (split<0?part:part.slice(0,split)).trimEnd();
}
export function installed(){
 return prefix(read(config)).replaceAll('\r\n','\n')===prefix(block())&&modules.every(([name,data])=>existsSync(join(runtime,name))&&readFileSync(join(runtime,name)).equals(data));
}
export function install(){
 if(installed())return false;
 const old=read(config);
 const a=old.indexOf(start),b=old.indexOf(end);
 if((a<0)!==(b<0)||b<a||a!==old.lastIndexOf(start)||b!==old.lastIndexOf(end))throw Error('全局 CLS 配置标记异常');
 const owned=prefix(old);
 const rest=a<0?old:old.slice(0,a)+old.slice(a+owned.length);
 if(a>=0&&owned.replaceAll('\r\n','\n').replaceAll(/[0-9a-f]{20}/g,'#')!==prefix(block()).replaceAll(/[0-9a-f]{20}/g,'#'))throw Error('全局 CLS 配置有自定义修改，已保留，请核对差异');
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
 const next=a<0?rest+(rest&&!rest.endsWith('\n')?'\n':'')+block():old.slice(0,a)+prefix(block())+old.slice(a+owned.length);
 writeFileSync(tmp,next,{flag:'wx',mode:0o600});
 renameSync(tmp,config);
 return true;
}
