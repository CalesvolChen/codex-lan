import {config} from './global.mjs';
import {spawn} from 'node:child_process';
import {createInterface} from 'node:readline';
import {resolve,join} from 'node:path';

// Read only project hook metadata. Never inspect conversations or change trust.
export async function inspectHooks(root,host){
 const unknown={status:'未能核实，请在目标项目检查 /hooks'};
 const win=process.platform==='win32';
 const p=spawn(win?'cmd.exe':'codex',win?['/d','/c','codex app-server']:['app-server'],{
  cwd:win?join(process.env.SystemRoot,'System32'):undefined,
  windowsHide:true,stdio:['pipe','pipe','ignore']
 });
 p.stdin.on('error',()=>{});
 p.on('error',()=>{});
 const close=()=>{p.stdin.end();p.stdout.destroy();p.unref()};
 const timer=setTimeout(close,8000);
 const send=(id,method,params)=>p.stdin.write(JSON.stringify({id,method,params})+'\n');
 try{
  send(1,'initialize',{clientInfo:{name:'steward_check',version:'1.0'},capabilities:{experimentalApi:true}});
  for await(const line of createInterface({input:p.stdout})){
   const r=JSON.parse(line);
   if(r.error)return unknown;
   if(r.id===1)send(2,'hooks/list',{cwds:[root]});
   if(r.id!==2)continue;
   const hooks=r.result.data.flatMap(x=>x.hooks).filter(h=>h.source==='user'&&
    resolve(h.sourcePath)===resolve(config)&&h.command?.replaceAll('\\','/').includes(host.replaceAll('\\','/')));
   const pending=hooks.filter(h=>!h.enabled||h.trustStatus!=='trusted').map(h=>h.eventName);
   const missing=['userPromptSubmit','preToolUse','postToolUse','stop'].filter(k=>!hooks.some(h=>h.eventName===k));
   return {status:missing.length?'未完整加载':pending.length?'待审阅或启用':'已信任',count:hooks.length,pending,missing};
  }
 }catch{return unknown}
 finally{clearTimeout(timer);close()}
 return unknown;
}
