import {DatabaseSync} from 'node:sqlite';
import {createHash,randomUUID} from 'node:crypto';
import {homedir} from 'node:os';
import {join,relative,resolve,isAbsolute} from 'node:path';
import {readdirSync,readFileSync,existsSync} from 'node:fs';
import {storage,lookup} from './registry.mjs';
import {board} from './board.mjs';

// Map local signals to a closed vocabulary. Never transfer message text, commands,
// file contents or desktop conversation IDs to the shared board.
const topics=[
 [/项目管家|\bcls\b|hooks?|管家|自动登记|互相感知/i,'多会话协作'],
 [/模型|modelpanel|sessionmodel|推理强度/i,'模型与推理设置'],
 [/iroh|中继|蜂窝|局域网|wifi|wi-fi|重连|断线|lanroutes/i,'网络与重连'],
 [/回执|重发|发送|补发|快捷回复|sendrecovery|quickrecovery/i,'消息发送与恢复'],
 [/平板|横屏|tablet/i,'平板适配'],[/键盘|输入法|输入框/i,'输入交互'],
 [/语音|听写/i,'语音输入'],[/授权|权限|配对/i,'授权与权限'],
 [/聊天|气泡|滚动|消息列表/i,'聊天界面'],[/图像|图片|预览/i,'图片预览'],
 [/同步|多端/i,'多端同步'],[/技能|skill/i,'技能接入'],[/托盘|tray/i,'桌面托盘'],
 [/测试|验收|验证/i,'测试验收'],[/打包|构建|安装包|发布/i,'构建发布'],
 [/性能|卡顿|延迟/i,'性能优化'],[/接口|api\b/i,'接口'],[/数据库|sqlite/i,'数据存储'],
 [/样式|界面|布局|\bui\b/i,'界面布局'],[/审查|review/i,'代码审查']
];
export function topic(input){
 return topics.filter(([pattern])=>pattern.test(input)).slice(0,3).map(([,label])=>label).join('、');
}
export function sourcePaths(root,paths){
 const result=new Set();
 for(const path of paths){
  if(typeof path!=='string')continue;
  const name=relative(root,resolve(root,path)).replaceAll('\\','/');
  if(isAbsolute(name)||name.startsWith('../')||name.length>100)continue;
  if(!/^(?:[\w-]+\/)*[\w.-]+\.(?:[cm]?js|tsx?|jsx|java|kt|cs|rs|go|cpp|css|vue|py|ps1)$/i.test(name))continue;
  if(/secret|token|password|credential|private|passwd/i.test(name))continue;
  result.add(name);
 }
 return [...result].slice(0,6);
}
function signals(db,ids,root){
 const latest=db.prepare('SELECT turn_id,status,started_at FROM thread_turns WHERE thread_id=? ORDER BY rollout_ordinal DESC LIMIT 1');
 const messages=db.prepare("SELECT item_json FROM thread_items WHERE thread_id=? AND item_type='userMessage' ORDER BY rollout_ordinal DESC LIMIT 8");
 const changes=db.prepare(`SELECT json_extract(c.value,'$.path') path FROM thread_items t,json_each(t.item_json,'$.changes') c
  WHERE t.thread_id=? AND t.turn_id=? AND t.item_type='fileChange' AND json_extract(t.item_json,'$.status')='completed'
  ORDER BY t.rollout_ordinal DESC LIMIT 60`);
 const last=db.prepare('SELECT item_type,created_at_ms,json_extract(item_json,\'$.phase\') phase FROM thread_items WHERE thread_id=? AND turn_id=? ORDER BY rollout_ordinal DESC LIMIT 1');
 const events={commandExecution:'执行命令',fileChange:'修改文件',mcpToolCall:'调用工具',agentMessage:'回复',reasoning:'分析',imageView:'查看图片'};
 const rows=[];
 for(const session of ids){
  const turn=latest.get(session);
  if(!turn)continue;
  const event=last.get(session,turn.turn_id);
  const at=event?.created_at_ms||turn.started_at*1000;
  if(!Number.isFinite(at)||Date.now()-at>86400000)continue;
  const running=turn.status==='inProgress'&&event?.phase!=='final_answer';
  let task='';
  for(const row of messages.all(session)){
   const content=JSON.parse(row.item_json).content||[];
   const text=content.map(v=>v.text||'').join(' ').split('<skill>')[0];
   task=topic(text);
   if(task)break;
  }
  const edited=sourcePaths(root,changes.all(session,turn.turn_id).map(c=>c.path));
  rows.push({session,at,task:task||topic(edited.join(' '))||'主题待确认',running,edited,
   step:events[event?.item_type]||'等待更新',interrupted:turn.status==='interrupted'});
 }
 return rows;
}

// Observations carry neither a ticket nor a lease. An actual prompt replaces
// the observation through the normal hook path, using the same session key.
export function reconcile(db,rows,now=Date.now()){
 db.exec('PRAGMA busy_timeout=4000; BEGIN IMMEDIATE');
 try{
  const get=db.prepare('SELECT doc FROM jobs WHERE session=?');
  const put=db.prepare('INSERT OR REPLACE INTO jobs(session,doc) VALUES(?,?)');
  const result=[];
  for(const row of rows){
   const {session,at,running,task,step,interrupted}=row;
   const old=JSON.parse(get.get(session)?.doc||'null');
   let job=old;
   if(!old||old.observed){
    const status=running?'桌面运行中':interrupted?'桌面已中断':'桌面空闲';
    job={session,label:old?.label||randomUUID().slice(0,6),observed:true,active:false,at,
     status,task:'自动归纳 · '+task,progress:'最近事件 · '+step,files:[],edited:row.edited||[]};
   }else if(old.active&&now-old.at<1800000&&(!old.task||old.task.startsWith('自动归纳 · '))){
    job={...old,task:'自动归纳 · '+task};
   }
   if(JSON.stringify(old)!==JSON.stringify(job))put.run(session,JSON.stringify(job));
   if(job.task)result.push({session,label:job.label,task:job.task,progress:job.progress,edited:job.edited});
  }
  const live=new Set(rows.map(r=>r.session));
  for(const {session,doc} of db.prepare('SELECT session,doc FROM jobs').all()){
   const j=JSON.parse(doc);
   if(j.observed&&!live.has(session)&&j.status==='桌面运行中')put.run(session,JSON.stringify({...j,status:'桌面未加载'}));
  }
  db.exec('COMMIT');
  return result;
 }catch(e){db.exec('ROLLBACK');throw e}
}
export async function sync(root,call){
 const snapshot=await call(null,null,{clsProject:root,clsSnapshot:true});
 if(!Array.isArray(snapshot.sessions))throw Error('桌面会话列表暂不可用');
 const home=process.env.CODEX_HOME||join(homedir(),'.codex');
 const history=new DatabaseSync(join(home,'thread_history_1.sqlite'),{readOnly:true,timeout:500});
 let rows;
 try{rows=signals(history,snapshot.sessions,root)}finally{history.close()}
 if(lookup(root)!==root)return [];
 board(root,storage).close();
 const key=createHash('sha256').update(process.platform==='win32'?root.toLowerCase():root).digest('hex');
 const db=new DatabaseSync(join(storage,key+'.sqlite'));
 try{return reconcile(db,rows)}finally{db.close()}
}
export function watch(call){
 let busy=false;
 const tick=async()=>{
  if(busy)return;
  busy=true;
  try{
   const dir=join(storage,'projects');
   if(!existsSync(dir))return;
   for(const file of readdirSync(dir)){
    if(!/^[a-f0-9]{64}\.json$/.test(file))continue;
    try{
     const {root,global}=JSON.parse(readFileSync(join(dir,file),'utf8'));
     if(global&&existsSync(root)&&lookup(root)===root)await sync(root,call);
    }catch{/* Retry when the desktop or project becomes available again. */}
   }
  }finally{busy=false}
 };
 const run=()=>tick().catch(()=>{});
 run();
 return setInterval(run,15000);
}

// During a live upgrade follow only the current tray child. Its replacement
// starts the built-in monitor, so no additional login task is needed.
if(process.argv[2]==='--follow-cls-service'&&import.meta.main){
 const pid=Number(process.argv[3]);
 if(!Number.isSafeInteger(pid)||pid<=0)throw Error('Missing service PID');
 const status=join(process.env.LOCALAPPDATA,'CodexLAN','phone','tray.status');
 const alive=()=>{
  try{
   process.kill(pid,0);
   return readFileSync(status,'utf8').trim().endsWith('child='+pid);
  }catch{return false}
 };
 if(alive()){
  const {call}=await import('../bridge.mjs');
  const timer=watch(call);
  const check=setInterval(()=>{if(!alive()){clearInterval(timer);clearInterval(check)}},3000);
 }
}
