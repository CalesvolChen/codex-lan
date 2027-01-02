import {firstSelection,firstTurnChecks} from './first-turn.mjs';
import {visualization} from './visualization.mjs';
import {turnFlow,commandGroup,failureSummary} from './turn-flow.mjs';
import {continuity} from './continuity.mjs';
import {inventory,activityCard,related,usage,expandMentions} from './mobile.mjs';
import {taskPreviews} from './task-previews.mjs';
import {videoInfo,videoPoster,thumbnail} from './poster.mjs';
import {changeArchive} from './archive.mjs';
import {alerts,coordination,sentDraft,machine,historyDelta,trafficSample} from './coordination.mjs';
import {applySidebar} from './sidebar.mjs';
import {revocations,stopRevoked} from './revocations.mjs';
import {queue} from './queue.mjs';
import {review,transfer,assemble,part,projectRoot} from './library.mjs';
import {workbench} from './workbench.mjs';
import {children} from './native-tools.mjs';
import {preview,disconnectPreview} from './preview.mjs';
import {dirname,basename,resolve,relative} from 'node:path';
import {workspace,models,defaultModel,settings,find,tasks,media,assistantText,toolParts} from './workspace.mjs';
import {createSocket} from 'node:dgram';
import {answerReceipts,answerOnce} from './answer-receipts.mjs';
import {question,batch,validate,questionStream} from './answers.mjs';
import {liveStreams} from './live-streams.mjs';
import {watcher} from './watch.mjs';
import {wav} from './dictation.mjs';
let dictating=false;
import {projects,prepare,validMessage} from './compose.mjs';
import {permissions,guestAllowed} from './access.mjs';
import {registry} from './devices.mjs';
import {annotateCreators} from './creators.mjs';
import {senderLog} from './senders.mjs';
import {overlayConfig} from './overlay.mjs';
import {createServer} from 'node:https';
import {DatabaseSync} from 'node:sqlite';
import {createHash,randomBytes,X509Certificate} from 'node:crypto';
import {homedir,networkInterfaces} from 'node:os';
import {join} from 'node:path';
import {spawn,spawnSync} from 'node:child_process';
import fs from 'node:fs';
import {groups,overview,listThreads,activity,liveState,withQuestion,displayActivity,recentColumns} from './overview.mjs';
import {describe,resolveReview} from './reviews.mjs';
import {composerSync} from './composer-sync.mjs';
import {recovery} from './send-recovery.mjs';
import {call,follow} from './bridge.mjs';
import {guardedSelection,selectionHistory} from './selection.mjs';
import {guardedFollowUp,historyGate} from './follow-up.mjs';
import {createInterface} from 'node:readline';
import {release,verifiedApk,schema,missing,deliveries,unresolved} from './health.mjs';
process.chdir(import.meta.dirname);
const build=release(fs.readFileSync('../android/AndroidManifest.xml','utf8'));
const test=process.argv.includes('--test');
const managed=process.argv.includes('--tray');
const fixture=process.env.CODEX_LAN_TEST_THREAD||'sandbox-empty';
const addr=test?'127.0.0.1':process.argv[2];
const privateIp=x=>/^(10\.|192\.168\.|172\.(1[6-9]|2\d|3[01])\.)/.test(x);
const net=Object.values(networkInterfaces()).flat().find(x=>x.address===addr);
function local(x){
 if(!privateIp(x)||!net)return false;
 const a=addr.split('.'),m=net.netmask.split('.');
 return x.split('.').every((v,i)=>(v&m[i])===(a[i]&m[i]))
}
if(!test&&(!privateIp(addr)||!Object.values(networkInterfaces()).flat().some(x=>x.address===addr)))throw Error('Check LAN address');
const port=test?18774:Number(process.env.CODEX_LAN_PORT||18773);if(!Number.isInteger(port)||port<1024||port>65535)throw Error('port');
const root=join(process.env.LOCALAPPDATA,'CodexLAN',test?'sandbox':'phone');
fs.mkdirSync(root,{recursive:true});
const file=n=>join(root,n);
const hash=v=>createHash('sha256').update(v).digest('hex');
const secret=()=>randomBytes(32).toString('hex');
const pem=file('tls.pem');
if(!fs.existsSync(pem)&&spawnSync('python',['cert.py',root],{windowsHide:true}).status!==0)throw Error('TLS setup failed');
const key=fs.readFileSync(pem);
const pin=hash(new X509Certificate(key).raw);
const record=new DatabaseSync(file('receipts.sqlite'));
record.exec('CREATE TABLE IF NOT EXISTS sent (id TEXT PRIMARY KEY,stamp TEXT,result TEXT)');
const modelLog=selectionHistory(record);
const answers=answerReceipts(record);
const delivery=deliveries(record);
const firstTurns=firstTurnChecks(record);
const probes=recovery(record,fn=>db('thread_history_1',fn),id=>threads().some(t=>t.id===id));
async function deliveryStatus(request,device){
 const status=delivery.status(request,device);
 if(status.state!=='pending'||delivery.preparing(request))return status;
 try{
  await delivery.reconcile(request,device,token=>call({lanReceiptQuery:token}));
  const current=delivery.status(request,device);
  if(current.state==='delivered'){firstTurns.delivered(request);probes.forget(request)}
  return probes.resolve(request,current);
 }catch{try{return probes.resolve(request,status)}catch{return status}}
}
const desk=workspace(record),seen=new Map();
record.exec("CREATE TABLE IF NOT EXISTS branches(child TEXT PRIMARY KEY, source TEXT, target TEXT)");
const origin=id=>record.prepare("SELECT source,target FROM branches WHERE child=?").get(id);
const claimed=new Set();
const devices=registry(file);
const senders=senderLog(record,devices);
const lastUser=id=>db('thread_history_1',d=>d.prepare("SELECT max(rollout_ordinal) AS pos FROM thread_items WHERE thread_id=? AND item_type='userMessage'").get(id).pos??-1);
const admin=id=>devices.byId(id)?.role==='admin';
const access=()=>permissions(devices,test?[]:projects(db));
function maySend(id,t){
 if(admin(id))return true;
 const device=devices.byId(id);
 if(!t||!device||test)return false;
 const catalog=projects(db),key=groups(db,true)(t).projectKey;
 return permissions(devices,catalog).level(device,key)===2&&!!projectRoot(t.cwd,catalog.filter(p=>p.id===key));
}
let code='',expires=0,expiry,grantReview=false;
function clearCode(){
 clearTimeout(expiry);
 code='';for(const name of ['pair.png','pair.txt','pair-role'])fs.rmSync(file(name),{force:true});
}
function pair(review=false){
 grantReview=review;
 clearCode();code=secret();expires=Date.now()+300000;
 const data=[test?'10.0.2.2':addr,port,pin,code].join('-');
 if(!test||process.argv.includes('--qr-test')){
  const res=spawnSync('java',['-cp','../lib/core.jar','Pair.java',file('pair.png')],{input:data+'\n',windowsHide:true,timeout:15000});
  if(res.status!==0)throw Error('QR generation failed');
 }
 fs.writeFileSync(file('pair-role'),review?'review':'chat');
 fs.writeFileSync(file('pair.txt'),data);
 expiry=setTimeout(clearCode,300000);expiry.unref();
}
function db(name,fn){
 const d=new DatabaseSync(join(homedir(),'.codex',name+'.sqlite'),{readOnly:true,timeout:300});
 try{d.exec('PRAGMA query_only=ON');return fn(d)}finally{d.close()}
}
let issue="",storage=false,identity,until=0,pending;
async function identify(force=false){
 if(test)return true;
 if(!force&&Date.now()<until)return !!identity;
 if(pending)return pending;
 storage=schema(db);
 issue='桌面接口不可用，请检查登录和桌面版本';
 pending=call(null,null,{identity:true}).then(i=>{
  if(!i.account||!i.user)throw Error('incompatible');
  issue='桌面账号与绑定不符或尚未绑定';
  const current=hash(JSON.stringify([i.account,i.user]));
  const anchor=file('account.sha256');
  if(i.compatible&&!fs.existsSync(anchor))fs.writeFileSync(anchor,current,{flag:'wx'});
  if(fs.readFileSync(anchor,'utf8')!==current)throw Error('account changed');
  issue="";identity=i;until=Date.now()+2500;return true;
 }).catch(()=>{identity=null;until=Date.now()+1500;return false}).finally(()=>pending=null);
 return pending
}
function threads(includeArchived=false,extraId=null){
 if(!test&&!identity)return [];
 return db('state_5',d=>d.prepare(`SELECT id,archived,project_id,COALESCE(NULLIF(name,''),title) AS title,updated_at,${recentColumns(d)},model,tokens_used,reasoning_effort,cwd FROM threads
 WHERE source='vscode' AND (archived=0 OR ?=1 OR id=?) AND (? IS NULL OR id=?)
 AND (?=1 OR (creator_account_id=? AND creator_user_id=?))
 ORDER BY updated_at DESC`).all(includeArchived?1:0,extraId,test?fixture:null,test?fixture:null,test?1:0,identity?.account??null,identity?.user??null));
}
function latest(d,id){
 return d.prepare('SELECT turn_id AS turn,status,started_at AS started,duration_ms AS durationMs,completed_at AS finished FROM thread_turns WHERE thread_id=? ORDER BY rollout_ordinal DESC LIMIT 1').get(id)||{turn:'',status:'unknown'};
}
function history(id,before,t,offset=0,anchor,viewer){
 return db('thread_history_1',d=>{
  let rows=d.prepare("SELECT i.turn_id AS turnId,i.rollout_ordinal AS pos,i.created_at_ms,i.item_json,t.final_agent_item_id AS finalId,t.duration_ms AS durationMs,t.started_at AS started,t.completed_at AS finished FROM (SELECT * FROM thread_items WHERE thread_id=? AND rollout_ordinal<? AND item_type IN ('agentMessage','userMessage') ORDER BY rollout_ordinal DESC LIMIT 41) i LEFT JOIN thread_turns t ON t.thread_id=i.thread_id AND t.turn_id=i.turn_id AND t.status='completed' ORDER BY i.rollout_ordinal DESC").all(id,before||Number.MAX_SAFE_INTEGER);
  const more=rows.length>40;
  const page=rows.slice(0,40).reverse();
  const focus=Number.isSafeInteger(anchor)?(anchor<0?page.length-1:page.findIndex(r=>r.pos===anchor)):-1;
  let budget=2;
  const flow=turnFlow(d,id,page);
  const labels=viewer?senders.page(d,id,page,viewer):null;
  const messages=page.map((r,index)=>{
   const m=JSON.parse(r.item_json);
   let text=m.type==='userMessage'?m.content?.map(c=>c.type==='text'?c.text:c.type==='localImage'||c.type==='image'?'〔图片〕':'').join('\n'):assistantText(m.text);
   const questionOnly=m.type==='agentMessage'&&!!m.questions?.length;
   if(m.type==='userMessage'&&text?.startsWith('<send_user_message_question_reply>')){
    try{text=JSON.parse(text.slice(text.indexOf('>')+1,text.lastIndexOf('</'))).map(x=>x.answer).join('\n')}catch{}
   }
   const progress=m.phase==='commentary'||flow.get(r.pos)?.progress===true;
   const timing=!progress&&m.type==='agentMessage'&&m.id&&m.id===r.finalId?{durationMs:r.durationMs,started:r.started,finished:r.finished}:{};
   const files=media(m,t,root).map(f=>{
    const info=videoInfo(f);
    // Warm at most two nearby frames while the status query is in flight.
    if(info&&budget&&focus>=0&&Math.abs(index-focus)<=1&&text?.includes('![')){
     budget--;void videoPoster(f,info.posterKey);
    }
    return {name:f.name,size:f.size,fileName:f.fileName,source:f.source,...(f.projectDoc&&t.folder&&/\.html?$/i.test(f.name)?{webPath:relative(t.folder,f.path).replaceAll('\\','/')}:{}),...info};
   });
   return {...flow.get(r.pos),...timing,...firstTurns.label(d,id,r,flow.get(r.pos)?.turnModel,labels?.get(r.pos)),...(questionOnly?{questionOnly:true}:{}),time:r.created_at_ms,files,id:m.id,pos:r.pos,user:m.type==='userMessage',text:(text||'〔非文本消息〕').slice(offset,offset+65000),total:text?.length||0,progress};
  });
  const meta=latest(d,id);return {...meta,messages,more,question:withQuestion(d,{...meta,id},null,answers.done)==="input"};
 });
}
async function currentQuestion(id){
 const m=db('thread_history_1',d=>({...latest(d,id),id}));
 if(m.status==='inProgress'){
  const {request}=await call(id,m.turn,{question:'read'});
  if(request)return {q:batch(id,m.turn,'tool',request.id,request.questions),request};
 }
 return {q:db('thread_history_1',d=>question(d,m))};
}
async function withReadState(page){
 const rows=page.threads.filter(t=>!t.archived&&t.status==='completed'&&t.turn).map(t=>[t.id,t.turn]);
 const flags=!test&&rows.length?(await call(rows,null,{readFlags:true}).catch(()=>null))?.flags:null;
 return desk.enrich(page,flags);
}
async function markRead(rows){
 const completed=rows.filter(t=>t.status==='completed'&&t.turn).map(t=>[t.id,t.turn]);
 if(!test&&completed.length)await call(completed,null,{readFlags:true,mark:true});
 for(const t of rows)desk.mark(t.id,'seen',t.turn+'|'+t.status);
}
const watch=watcher(async()=>{if(!await identify())throw Error('offline');return withReadState(sync.annotate(await overview(db,threads(),[],answers.done)))});
// Only use a server-resolved workspace. Recheck account, access and turn
// after hydration while the original per-thread claim is still held.
function followUp(target,cur,prompt,device,response,request,dispatch){
 const id=target.id,previous=cur.turn;
 if(test)return call(id,previous,prompt,null,null,dispatch);
 const owner={account:identity?.account,user:identity?.user,cwd:target.cwd};
 const valid=()=>{
  if(response?.destroyed||!devices.has(device)||!identity?.compatible||
     owner.account!==identity.account||owner.user!==identity.user)return false;
  const fresh=threads().find(t=>t.id===id);
  if(!fresh||!maySend(device,fresh)||fresh.cwd!==owner.cwd)return false;
  const latestTurn=db('thread_history_1',d=>latest(d,id));
  if(!latestTurn.turn){
   const parent=origin(id);
   return !!parent&&parent.target===previous&&cur.status==='completed'&&threads().some(t=>t.id===parent.source);
  }
  return latestTurn.turn===previous&&latestTurn.status===cur.status;
 };
 let after;
 const send=(thread,prior,body)=>call(thread,prior,body,null,null,body.followUpOwner?()=>{
  if(!valid())throw Error('Access changed');
  dispatch?.();
 }:undefined);
 return guardedFollowUp({call:send,id,previous,owner,valid,prompt,
  beforeSend:()=>{after=lastUser(id);if(request)probes.watch(request,id,prompt)}}).then(sent=>{
   if(sent?.turn&&sent.turn!==previous)handover.started(id,sent.turn,device);
   if(sent?.turn)senders.record(id,sent.turn,device,prompt,after);
   return sent;
  });
}
function queueAllowed(owner,id,project){
 if(!project)return admin(owner);
 const t=threads().find(t=>t.id===id);
 return !!t&&groups(db,true)(t).projectKey===project&&maySend(owner,t);
}
const jobs=queue(record,{claimed,authorized:queueAllowed,
 async state(id){
  if(!await identify()||!storage||!identity?.compatible)return null;
  const t=threads().find(t=>t.id===id);if(!t)return null;
  const cur=db('thread_history_1',d=>latest(d,id));
  const live=await liveState(threads().map(x=>x.id));if(!live)return null;
  const a=db('thread_history_1',d=>withQuestion(d,{...cur,id},activity({...cur,id},live),answers.done));
  return {...cur,activity:a}
 },
 async deliver(id,turn,item){
  if(!await identify(true)||!storage||!identity?.compatible||!queueAllowed(item.owner,id,item.project))throw Error('device');
  const cur=db('thread_history_1',d=>latest(d,id));
  if(cur.turn!==turn||cur.status==='inProgress')throw Error('stale');
  const target=threads().find(x=>x.id===id);if(!target)throw Error('missing thread');
  const input=await mentions(item.text,target.cwd);
  const files=item.attachments||{items:[],text:''};
  return followUp(target,cur,{text:input.text+files.text,items:[...files.items,...input.items],queued:true},item.owner,null,null,()=>{
   if(!jobs.valid(id,item.key)||!queueAllowed(item.owner,id,item.project))throw Error('Queue permission changed');
  })
 }});
const handover=revocations(record,jobs,devices);
function reductions(scope,changes){
 return changes.filter(c=>c&&scope.level(devices.byId(c.device),c.project)>c.level);
}
async function inspectLoss(changes,all=false){
 let rows=[],unknown=false;
 if(changes.length){
  try{
   if(!await identify()||!storage)throw Error('offline');
   const list=threads(),group=groups(db,true);
   const page=await overview(db,list,[],answers.done);
   rows=page.threads.map((t,i)=>({...t,projectKey:group(list[i]).projectKey}));
   unknown=!page.live;
  }catch{unknown=true}
 }
 return handover.plan(changes,rows,all,unknown);
}
function interruptTurns(turns){
 return stopRevoked(turns,{claimed,current:id=>db('thread_history_1',d=>latest(d,id)),
  interrupt:(id,turn)=>call(id,turn,{control:'stop'})});
}
function disconnect(id){
 feeds.get(id)?.end();streams.closeDevice(id);disconnectPreview(id);
 for(const response of transfers.get(id)||[])response.destroy();
}
function revokeDevice(id,remove){
 const plan=handover.plan([{device:id}],[],true);
 if(remove)devices.remove(id);else devices.role(id,false);
 plan.commit();disconnect(id);
 try{prune(id)}catch{console.error('Upload cleanup failed')}
}
const sync=coordination(record),notices=alerts(record);
const desktopFirst=!test&&fs.existsSync(file('desktop-draft-sync.enabled'));
const mirror=composerSync({
 exchange:(id,b)=>{
  const row=sync.exchange(id,b);
  if(row&&!row.conflict&&row.rev>b.rev)watch.handoff(id,row.rev);
  return row;
 },
 allowed:(owner,id)=>(admin(owner)||!!devices.byId(owner)&&maySend(owner,threads().find(t=>t.id===id)))&&!!identity?.compatible&&storage&&db('state_5',d=>
  !!d.prepare("SELECT 1 FROM threads WHERE id=? AND source='vscode' AND archived=0 AND creator_account_id=? AND creator_user_id=?").get(id,identity.account,identity.user)),
 reflect:(id,{draft,previous,observe})=>call(id,null,{mirrorDraft:{draft,previous,observe},account:identity.account,user:identity.user})
});
if(!test)setInterval(()=>mirror.tick(true).catch(()=>{}),160).unref();
if(!test)setInterval(()=>jobs.tick().catch(()=>console.error('Queue storage unavailable')),1800).unref();
function mentions(text,cwd){
 return expandMentions(text,cwd.replace(/^\\\\\?\\/,''),true,call);
}
async function pack(device,b,cwd){
 const input=await mentions(b.text,cwd);
 const packed=b.files?.some(f=>f.digest)?await assemble(root,device.id,input.text,b.files):prepare(root,input.text,b.files);
 packed.items.push(...input.items);
 return packed
}
const feeds=new Map();
const transfers=new Map();
function prune(revoked){
 const base=file('chunks');if(!fs.existsSync(base))return;
 for(const device of fs.readdirSync(base)){
  if(!/^[a-f0-9-]{36}$/.test(device))continue;
  const dir=join(base,device);if(!fs.lstatSync(dir).isDirectory())continue;
  for(const name of fs.readdirSync(dir))if(/^[a-f0-9]{64}$/.test(name)){
   const f=join(dir,name),s=fs.lstatSync(f);
   if(s.isFile()&&(device===revoked||s.mtimeMs<Date.now()-86400000))fs.unlinkSync(f);
  }
 }
}
setInterval(()=>{try{prune()}catch{}},3600000).unref();
const waiting=new Set();
const streams=liveStreams(follow);
function receiptStamp(b,create){
 return hash(JSON.stringify([...(create?[b.project]:[b.id,b.turn]),b.text,b.files,b.model,b.effort,...(b.fast===true?['fast']:[]),...(create&&b.plan===true?['plan']:[])]));
}
function receipt(b,device){
 const create=typeof b.id==='string'&&b.id.startsWith('new:');
 const old=record.prepare('SELECT stamp,result FROM sent WHERE id=?').get(b.request);
 if(!old||old.stamp!==receiptStamp(b,create))return {confirmed:false};
 const outcome=unresolved(old.result);
 if(outcome)return deliveryStatus(b.request,device);
 return create?JSON.parse(old.result):{turn:old.result};
}
async function route(q,b,reply,r){
 if(q.url==='/pair'){
  if(!code||Date.now()>expires||b.code!==code)return reply(403);
  clearCode();const token=secret();
  devices.add(token,b.model,test||grantReview,b.deviceName);
  return reply(200,{token,iroh,relayProfile});
 }
 const auth=q.headers.authorization||'';
 const device=devices.find(auth);
 if(!device)return reply(401);
 if(q.url==='/device-name'){
  if(!b||('name' in b&&typeof b.name!=='string'))return reply(400);
  return reply(200,devices.profile(device.id,b.model,b.name));
 }
 if(['/info','/list','/events'].includes(q.url)&&b?.model)devices.profile(device.id,b.model);
 if(['/info','/list','/events'].includes(q.url)&&b?.deviceName)devices.rename(device.id,b.deviceName);
 if(Date.now()-(seen.get(device.id)||0)>12000){
  seen.set(device.id,Date.now());
  try{fs.writeFileSync(file('last-'+device.id),new Date().toISOString())}catch{}
 }
 let grant=0,bound;
 const canReview=()=>devices.byId(device.id)===device&&(device.role==='admin'||grant===2);
 if(q.url==='/unpair'){revokeDevice(device.id,true);return reply(200,{removed:true})}
 if(typeof b!=='object'||!b)return reply(400);
 const current=()=>devices.byId(device.id)===device;
 const guard=()=>{if(!current())throw Error('Permission changed')};
 if(['/chunk','/media','/files','/attachments','/review','/text'].includes(q.url)){
  if(!transfers.has(device.id))transfers.set(device.id,new Set());
  const set=transfers.get(device.id);set.add(r);
  r.once('close',()=>{set.delete(r);if(!set.size)transfers.delete(device.id)});
 }
 const guest=device.role!=='admin';
 const respond=reply;
 reply=(status,data)=>current()?respond(status,data):respond(403);
 if(q.url==='/access'){
  if(guest)return reply(403);
  const scope=access();
  if(['save','remove','preview'].includes(b.action)){
   const remove=b.action==='remove'||b.action==='preview'&&b.remove===true;
   if(b.revision!==scope.summary().revision||remove&&devices.byId(b.device)?.role!=='guest')return reply(409);
   if(!remove&&!Array.isArray(b.changes))return reply(400);
   const changes=remove?[{device:b.device}]:reductions(scope,b.changes);
   const plan=await inspectLoss(changes,remove);
   if(!current()||b.revision!==access().summary().revision)return reply(409);
   if(b.action==='preview')return reply(200,plan.impact);
   if((b.stop||b.confirm)&&b.confirm!==plan.impact.token)return reply(409);
   if(remove)devices.remove(b.device);
   else{
    const status=scope.update(b);
    if(status!==200)return reply(status);
   }
   const turns=plan.commit(b.stop===true);
   for(const {device:id} of remove?changes:b.changes)disconnect(id);
   const result=await interruptTurns(turns);
   return reply(200,{removed:remove,...result,uncertain:plan.impact.uncertain});
  }
  if(b.action==='invite'){
   if(code)return reply(409);
   pair(false);return reply(200,{invite:fs.readFileSync(file('pair.txt'),'utf8')});
  }
  if(b.action==='cancel'){
   if(code&&!grantReview&&b.invite===fs.readFileSync(file('pair.txt'),'utf8'))clearCode();
   return reply(200,{});
  }
  return reply(200,scope.summary());
 }
 const known=await identify(q.url==='/mark'&&['pin','unread'].includes(b.key)||q.url==='/selection'&&Object.hasOwn(b,'base')||['/archive','/quota','/create','/send','/control','/answer','/decision','/project'].includes(q.url));
 if(!current())return reply(403);
 const catalog=()=>test?[]:projects(db);
 const localProjects=guest?catalog():null;
 const scope=guest||q.url==='/list'?permissions(devices,localProjects||catalog()):null;
 const level=id=>scope.level(device,id);
 const group=guest?groups(db,true):null;
 const visible=t=>!guest||level(group(t).projectKey)>0;
 const archivedRead=['/history','/tasks','/media','/text','/attachments','/files','/turnfiles','/review','/preview'];
 if(!test&&(q.url==='/preview'||q.url==='/review'||q.url==='/media'&&b.projectPath!=null)&&typeof b.id==='string'&&b.id.startsWith('project:')){
  const key=b.id.slice(8);
  if(guest&&level(key)<1)return reply(403);
  const p=(localProjects||catalog()).find(p=>p.id===key);
  const folder=p&&projectRoot(p.rootPaths[0],[p]);
  if(!folder)return reply(403);
  if(q.url==='/preview'){
   try{return reply(200,await preview(root,folder,b,device.id,!guest||level(b.id.startsWith('project:')?b.id.slice(8):bound.key)===2))}
   catch{return reply(422)}
  }
  const request=q.url==='/media'?{op:'preview',path:b.projectPath,name:b.name,offset:b.offset,screen:b.screen}:b;
  try{return reply(200,await review(folder,request))}catch{return reply(422)}
 }
 if(guest){
  // Only pre-thread operations may use a project supplied by the device.
  if(q.url==='/create'||q.url==='/receipt'&&String(b.id).startsWith('new:'))grant=level(b.project);
  else if(['/chunk','/dictate','/inventory'].includes(q.url)&&typeof b.id==='string'&&b.id.startsWith('new:'))grant=level(b.id.slice(4));
  else if(q.url==='/seen'){
   if(!Array.isArray(b.rows)||b.rows.length>1000)return reply(400);
   const writable=new Set(threads().filter(t=>visible(t)&&level(group(t).projectKey)===2).map(t=>t.id));
   if(!b.rows.every(row=>writable.has(row?.id)))return reply(403);
  }else if(!guestAllowed(q.url,0,b)){
   if(!guestAllowed(q.url,2,b)||typeof b.id!=='string')return reply(403);
   const thread=threads(false,archivedRead.includes(q.url)||q.url==='/archive'?b.id:null).find(t=>t.id===b.id);
   if(thread&&visible(thread)){
    const key=group(thread).projectKey;
    grant=level(key);bound={key,cwd:thread.cwd};
    if((!guestAllowed(q.url,1,b)||['/files','/media','/attachments','/review','/turnfiles','/preview'].includes(q.url))&&
       !projectRoot(thread.cwd,localProjects.filter(p=>p.id===key)))return reply(403);
   }
  }
  if(q.url!=='/seen'&&!guestAllowed(q.url,grant,b))return reply(403);
  if(['/create','/send','/receipt'].includes(q.url)&&typeof b.request==='string'){
   const old=record.prepare('SELECT device FROM delivery_owner WHERE request=?').get(b.request);
   if(old&&old.device!==device.id)return reply(403);
  }
 }
 if(q.url==='/apk'&&!test){
  const apk=verifiedApk(build);
  return apk?reply(200,{data:apk.toString('base64')}):reply(412);
 }
 if(q.url==='/machine')return reply(200,{...machine(),version:build.version,connected:known&&storage&&!!identity?.compatible});
 if(q.url==='/info'){
  const features=identity?.features||[],apk=!!verifiedApk(build);
  const compatible=known&&storage&&!!identity?.compatible;
  let connected=false;
  try{connected=known&&storage&&!!await liveState(threads().map(t=>t.id))}catch{}
  const issues=[issue,mirror.unsupported()&&'桌面输入框接口不兼容，已暂停该会话的电脑回显',!storage&&'会话数据库不可用或结构不兼容',known&&!connected&&'实时状态不可用',
   known&&missing(features).length&&('缺少接口 · '+missing(features).join('、')),!apk&&'安装包未构建或校验失败'].filter(Boolean);
  return reply(200,{...build,iroh,relayProfile,code:apk?build.code:0,desktop:process.env.CODEX_LAN_DESKTOP_VERSION||'未知',issues,
   admin:!guest,defaultModel:defaultModel(),features,readonly:!compatible,models:models(),review:canReview(),connected,compatible});
 }
 if(!known)return reply(412);
 if(q.url==='/delivery'){
  if(typeof b.request!=='string'||!/^[-a-f0-9]{36}$/.test(b.request))return reply(400);
  return reply(200,await deliveryStatus(b.request,device.id));
 }
 if(!test&&q.url!=='/receipt'){
  if(!storage)return reply(412);
  const need=({'/create':'create','/dictate':'dictate','/answer':'answer','/decision':'review'})[q.url]||
    (q.url==='/control'&&b.action==='stop'?'stop':null);
  if(need&&!identity.features.includes(need))return reply(412);
  if(!identity.compatible&&!['/list','/history','/tasks','/media','/text','/attachments','/files','/find'].includes(q.url))return reply(412);
 }
 if(q.url==='/receipt'){
  if(typeof b.request!=='string'||!/^[-a-f0-9]{36}$/.test(b.request)||!validMessage(b))return reply(400);
  return reply(200,await receipt(b,device.id));
 }
 if(!test&&q.url==='/quota'){
  const {account,user}=identity;
  try{
   const result=await call(null,null,{quota:true,account,user});
   if(!devices.find(auth))return reply(401);
   if(result.error||!Array.isArray(result.windows))return reply(412);
   return reply(200,{...result,checkedAt:Date.now()});
  }catch{return reply(503)}
 }
 if(!test&&q.url==='/inventory'){
  if(!canReview())return reply(403);
  const cwd=b.id?.startsWith('new:')?projects(db).find(p=>p.id===b.id.slice(4))?.rootPaths[0]:threads().find(x=>x.id===b.id)?.cwd;
  if(!cwd)return reply(404);
  try{
   const cat=await call(null,null,{catalog:cwd.replace(/^\\\\\?\\/,'')});
   if(cat.skills||cat.plugins)return reply(200,{native:true,rows:cat.rows.map(({name,type,enabled,description,displayName})=>({name,type,enabled,description,displayName}))})
  }catch{}
  return reply(200,inventory())
 }
 if(!test&&q.url==='/chunk')return reply(200,transfer(root,device.id,b));
 if(!test&&q.url==='/alert-primary')return reply(200,notices.preference(device.id,b.enable));
 if(!test&&q.url==='/alert-claim'){
  const result=await notices.claim(device.id,b,id=>feeds.has(id));
  return result?reply(200,result):reply(400);
 }
 function filterPage(page){
  if(!guest||!page?.rows)return page;
  const fresh=access(),resolve=groups(db,true);
  const ids=new Set(threads().filter(t=>fresh.level(device,resolve(t).projectKey)).map(t=>t.id));
  return {...page,rows:page.rows.filter(t=>ids.has(t.id)&&fresh.level(device,t.projectKey))};
 }
 if(q.url==='/events'){
  const prev=feeds.get(device.id);if(prev)prev.end();feeds.set(device.id,r);
  r.writeHead(200,{'Content-Type':'application/x-ndjson','Cache-Control':'no-store'});r.flushHeaders();
  let tag='',last=new Map();
  try{
   while(!r.destroyed&&!r.writableEnded&&devices.find(auth)){
    const page=filterPage(await watch(tag,()=>!r.destroyed&&!r.writableEnded&&current()));
    if(!page||!current()||r.destroyed||r.writableEnded)break;
    if(page.same){r.write('{}\n');continue}
    const next=new Map(page.rows.map(x=>[x.id,JSON.stringify(x)]));
    if(r.writableLength>2097152)break;
    const rows=page.rows.filter(x=>last.get(x.id)!==next.get(x.id));
    r.write(JSON.stringify({initial:!tag,rows,removed:[...last.keys()].filter(k=>!next.has(k))})+'\n');
    last=next;tag=page.tag
   }
  }finally{if(feeds.get(device.id)===r)feeds.delete(device.id);r.end()}
  return
 }

 if(q.url==='/watch'){
  if(waiting.has(device.id))return reply(429);
  const socket=q.socket;
  waiting.add(device.id);
  try{
   const page=await watch(b.tag,()=>!socket.destroyed&&devices.find(auth)!=null);
   if(socket.destroyed)return;
   if(!page||!devices.find(auth))return reply(401);
   return reply(200,filterPage(page));
  }finally{waiting.delete(device.id)}
 }
 if(!test&&q.url==='/dictate'){
  if(dictating)return reply(429);
  let audio;
  try{audio=wav(b.pcm)}catch{return reply(400)}
  dictating=true;
  try{
   const result=await call(null,null,{wav:audio});
   if(!devices.find(auth))return reply(401);
   return reply(200,{text:result.text||''});
  }finally{dictating=false}
 }
 if(!test&&q.url==='/project'){
  if(!canReview())return reply(403);
  if(b.folder!==undefined){
   if(typeof b.folder!=='string'||!/^[a-z]:[\\/][^:*?"<>|]+$/i.test(b.folder))return reply(400);
   const folder=resolve(b.folder);
   if(!fs.statSync(folder,{throwIfNoEntry:false})?.isDirectory()||!basename(folder)||
      fs.realpathSync.native(folder).toLowerCase()!==folder.toLowerCase())return reply(422);
   const known=projects(db).find(p=>p.rootPaths.some(r=>resolve(r).toLowerCase()===folder.toLowerCase()));
   const name=known?.name||basename(folder);
   const created=known||await call({projectRoot:folder,name});
   return created.id?reply(200,{id:created.id,name}):reply(412);
  }
  if(typeof b.name!=='string'||!/^[\p{L}\p{N}_-][\p{L}\p{N}_ -]{0,59}$/u.test(b.name)||b.name!==b.name.trim()||/^(con|prn|aux|nul|com\d|lpt\d)$/i.test(b.name))return reply(400);
  const base=process.env.CODEX_LAN_PROJECTS||dirname(dirname(import.meta.dirname));
  if(fs.realpathSync.native(base).toLowerCase()!==base.toLowerCase())return reply(412);
  const projectRoot=join(base,b.name);
  if(fs.existsSync(projectRoot))return reply(409);
  fs.mkdirSync(projectRoot);
  const created=await call({projectRoot,name:b.name});
  if(!created.id)return reply(412);
  return reply(200,{id:created.id})
 }
 if(!test&&q.url==='/projects')return reply(200,{restricted:guest,projects:projects(db).filter(p=>(!guest||level(p.id)===2)&&p.rootPaths.every(r=>fs.statSync(r,{throwIfNoEntry:false})?.isDirectory())).map(({id,name})=>({id,name}))});
 if(!test&&q.url==='/create'){
  if(typeof b.request!=='string'||!/^[-a-f0-9]{36}$/.test(b.request))return reply(400);
  const general=b.project===''&&b.id==='new:';
  const project=general?{id:null,rootPaths:[join(homedir(),'Documents','Codex','LAN',b.request)]}:projects(db).find(p=>p.id===b.project);
  if(!project||!general&&!project.rootPaths.every(r=>fs.statSync(r,{throwIfNoEntry:false})?.isDirectory())||!validMessage(b)||!/^[-a-f0-9]{36}$/.test(b.request))return reply(400);
  const stamp=receiptStamp(b,true);
  const old=record.prepare('SELECT * FROM sent WHERE id=?').get(b.request);
  if(old)return old.stamp===stamp&&old.result?reply(200,JSON.parse(old.result)):reply(409);
  let selected;
  try{selected=firstSelection(b)}catch{return reply(412)}
  if(general)fs.mkdirSync(project.rootPaths[0],{recursive:true});
  const prompt={...await pack(device,b,project.rootPaths[0]),...selected,plan:b.plan===true};
  if(!current()||guest&&access().level(device,b.project)!==2)return reply(403);
  const token=secret();
  delivery.begin(b.request,stamp,device.id,true,token);
  let result,choice;
  try{
   choice=firstTurns.prepare(b.request,prompt);
   result=await call({create:project.id,general,roots:project.rootPaths},null,{...prompt,lanReceiptKey:token},null,null,
    ()=>{if(!current()||guest&&access().level(device,b.project)!==2)throw Error('Access changed');
     delivery.dispatch(b.request,token)});
  }catch(error){delivery.abandon(b.request,token);throw error}
  if(!result.id||!result.turn)return reply(412);
  const data={id:result.id,turn:result.turn,...choice};
  handover.started(result.id,result.turn,device.id);
  senders.record(result.id,result.turn,device.id,prompt);
  record.prepare('UPDATE sent SET result=? WHERE id=?').run(JSON.stringify(data),b.request);
  firstTurns.delivered(b.request);
  return reply(200,data);
 }
 const allowArchived=archivedRead.includes(q.url)||['/find','/archive'].includes(q.url);
 const available=threads(q.url==='/list'&&b.archived===true,allowArchived&&typeof b.id==='string'?b.id:null).filter(visible);
 if(q.url==='/seen'){
  if(!Array.isArray(b.rows)||b.rows.length>1000)return reply(400);
  const matches=[],ids=new Set(available.map(t=>t.id));
  db('thread_history_1',d=>{for(const t of b.rows){if(!ids.has(t.id))continue;const s=latest(d,t.id);if(s.turn+'|'+s.status===t.value)matches.push({id:t.id,...s})}});
  await markRead(matches);return reply(200,{count:matches.length})
 }
 if(q.url==='/list'){
  const [page,pins]=await Promise.all([overview(db,listThreads(db,available,origin),test?[]:projects(db),answers.done),
   test?null:call(null,null,{threadPins:true,sidebar:true,account:identity?.account,user:identity?.user}).catch(()=>null)]);
  applySidebar(page,pins?.sidebar);
  page.admin=!guest;
  if(guest){
   page.sidebar=(page.sidebar||[]).filter(p=>level(p.projectKey));
   page.threads=page.threads.filter(t=>level(t.projectKey));
  }
  for(const entry of [...page.threads,...page.sidebar||[]]){
   entry.admin=!guest;
   if(scope.shared.has(entry.projectKey)){
    Object.assign(entry,{section:'共享协作',sectionOrder:-1,shared:true,viewOnly:level(entry.projectKey)===1});
    delete entry.pinOnly;delete entry.pinOrder;
   }
  }
  annotateCreators(record,devices,device.id,page.threads);
  const data=page;
  const order=new Map(pins?.ids?.map((id,i)=>[id,i]));
  sync.annotate(data);
  const paused=jobs.issues();
  for(const t of data.threads){
   if((!guest||level(t.projectKey)===2)&&paused.has(t.id)){t.queueIssue=paused.get(t.id);t.held=jobs.action(t.id,{}).held}
   if(!guest&&['running','approval','input','unknown'].includes(t.activity))t.takeover=handover.label(t);
   t.pin=!t.archived&&order.has(t.id);
   if(t.pin)t.threadPinOrder??=100000+order.get(t.id);
   else delete t.threadPinOrder;
  }
  await withReadState(data);
  if(b.taskPreview===true)taskPreviews(db,data.threads);
  const etag=hash(JSON.stringify(data));
  return reply(200,b.etag===etag?{same:true}:{...data,etag})
 }
 if(q.url==='/find')return reply(200,find(db,available,b,group||groups(db)));
 if(typeof b.id!=='string'||!available.some(t=>t.id===b.id))return reply(404);
 let target=available.find(t=>t.id===b.id);
 if(bound&&(group(target).projectKey!==bound.key||target.cwd!==bound.cwd))return reply(403);
 const ownerAtStart=identity;
 async function prepare(turn,status){
  if(test)return 200;
  return historyGate({call,id:b.id,previous:turn,status,
   owner:{account:ownerAtStart.account,user:ownerAtStart.user,cwd:target.cwd},
   current:()=>current()&&!r.destroyed&&identity?.account===ownerAtStart.account&&identity?.user===ownerAtStart.user,
   latest:()=>db('thread_history_1',d=>latest(d,b.id))});
 }
 async function ready(turn,status){
  const code=await prepare(turn,status);
  if(code!==200)reply(code);
  return code===200;
 }
 if(q.url==='/selection'){
  if(test||!identity?.compatible||target.archived)return reply(403);
  if(b.history===true)return reply(200,{events:modelLog.list(b.id)});
  const write=Object.hasOwn(b,'base');
  if(write){
   if(!b.model||typeof b.fast!=='boolean')return reply(400);
   try{settings(b)}catch{return reply(400)}
   if(claimed.has(b.id))return reply(409);
   claimed.add(b.id);
  }
  try{
   const change=write?{model:b.model,effort:b.effort,fast:b.fast,base:b.base}:null;
   const owner={account:identity.account,user:identity.user,cwd:target.cwd};
   const result=await modelLog.observe(b.id,device,change,async()=>{
    const result=await guardedSelection({call,id:b.id,owner,change,guard,
     latest:()=>db('thread_history_1',d=>latest(d,b.id).turn)});
    guard();
    return result;
   });
   if(result.error==='changed')return reply(409);
   if(!current())return reply(403);
   return result.model?reply(200,result):reply(412);
  }finally{if(write)claimed.delete(b.id)}
 }
 if(q.url==='/reading'&&!test){
  const result=sync.reading(b.id,b);
  return result?reply(200,result):reply(400);
 }
 if(q.url==='/handoff'&&!test){
  if(b.bundle){
   const {rev,value}=sync.bundle(b.id);
   if(b.bundle==='part'){
    if(rev!==b.rev||!Number.isInteger(b.index)||!value?.files[b.index])return reply(409);
    return reply(200,part(value.files[b.index],b.offset));
   }
   if(b.bundle==='read')return reply(200,{rev,draft:value?.draft,quote:value?.quote,
    files:value?.files.map(({path,...meta})=>meta)});
   if(b.rev!==rev)return reply(409);
   if(b.bundle==='clear')return reply(200,sync.bundle(b.id,rev,null));
   if(b.bundle!=='save'||typeof b.draft!=='string'||typeof b.quote!=='string'||b.draft.length>32000||b.quote.length>32000)return reply(400);
   const files=[];
   try{await assemble(root,device.id,'',b.files,files)}catch{return reply(422)}
   if(!current()||!maySend(device.id,target))return reply(403);
   const saved=sync.bundle(b.id,rev,{draft:b.draft,quote:b.quote,files});
   return saved?reply(200,saved):reply(409);
  }
  const result=sync.exchange(b.id,b);
  if(result&&!result.conflict&&Object.hasOwn(b,'draft')&&result.rev!==b.rev){
   watch.handoff(b.id,result.rev);
   mirror.changed(b.id,device.id,result);
   void mirror.tick().catch(()=>{});
  }
  return result?reply(200,result):reply(400)
 }
 if(q.url==='/pin'&&!test){
  const result=await call(null,null,{threadPins:true});
  if(!Array.isArray(result.ids))return reply(412);
  return reply(200,{pin:result.ids.includes(b.id)});
 }
 if(q.url==='/archive'){
  if(test)return reply(403);
  const status=await changeArchive(target,b,{claimed,jobs,desk,call,
   latest:()=>db('thread_history_1',d=>latest(d,b.id)),
   read:()=>threads(false,b.id).find(t=>t.id===b.id),authorized:current});
  return reply(status,{archived:!!b.archived});
 }
 if(!test&&['/review','/files','/history','/attachments','/text','/media','/preview'].includes(q.url)){
  const roots=guest?localProjects.filter(p=>p.id===group(target).projectKey):projects(db);
  const folder=projectRoot(target.cwd,roots);
  if(folder||!guest)target={...target,projectFiles:true,folder};
  else target={...target,cwd:''};
 }
 if(q.url==='/files')return reply(200,related(db,target,b,root,media));
 if(q.url==='/continuity')return reply(200,await continuity(db,b.id,b.preview===true));
 if(q.url==='/usage')return reply(200,usage(db,b.id));
 if(!test&&q.url==='/modes')return reply(200,await call(b.id,null,{modes:true}));
 if(!test&&q.url==='/workbench'){
  const roots=guest?localProjects.filter(p=>p.id===group(target).projectKey):projects(db);
  const base=projectRoot(target.cwd,roots);
  const allowed=()=>current()&&canReview()&&identity?.compatible&&identity.account===ownerAtStart.account&&
   identity.user===ownerAtStart.user&&!target.archived&&base&&maySend(device.id,target);
  if(!allowed())return reply(403);
  const check=()=>{if(!allowed()||r.destroyed)throw Error('expired')};
  try{
   const result=await workbench(root,base,b,check);
   check();return reply(200,result);
  }catch{return reply(422)}
 }
 if(!test&&q.url==='/native'){
  const {op}=b;
  if(!canReview()||target.archived||!['agents','plugins','pluginInstall','pluginToggle','timers','timerCreate','timerPause','timerResume','timerEdit'].includes(op))return reply(403);
  if(op.startsWith('plugin')&&guest)return reply(403);
  if(op==='agents')return reply(200,children(db,target,identity));
  const writing=!['plugins','timers'].includes(op);
  const slot=op.startsWith('plugin')?'native:plugins':b.id;
  if(writing){
   if(claimed.has(slot)||b.confirm!==true||!b.turn||db('thread_history_1',d=>latest(d,b.id)).turn!==b.turn)return reply(409);
   claimed.add(slot);
  }
  try{
   if(!await identify(true)||!identity?.compatible||!canReview()||!maySend(device.id,target))return reply(403);
   const {key,enabled,version,hours,name,text,updatedAt}=b;
   const owner={account:identity.account,user:identity.user};
   const nativeTools={op,key,enabled,version,hours,name,text,updatedAt,cwd:target.cwd.replace(/^\\\\\?\\/,'')};
   const result=await call(b.id,null,{owner,nativeTools},null,null,guard);
   if(result.error)return reply(result.error==='stale'?409:412);
   return reply(200,result);
  }finally{if(writing)claimed.delete(slot)}
 }
 if(!test&&q.url==='/goal'){
  const cur=db('thread_history_1',d=>latest(d,b.id));
  if(!cur.turn||b.turn!==cur.turn)return reply(409);
  if(!await ready(b.turn))return;
  const goal=await call(b.id,b.turn,{readGoal:true},null,null,guard);
  return goal.error?reply(412):reply(200,goal)
 }
 if(!test&&q.url==='/action'){
  if(!canReview()||!['fork','goal','manageGoal','compact','plan','default'].includes(b.action))return reply(403);
  if(!/^[-a-f0-9]{36}$/.test(b.request)||!b.turn||claimed.has(b.id))return reply(409);
  const cur=db('thread_history_1',d=>latest(d,b.id));
  if(cur.status!=='completed'||b.turn!==cur.turn||jobs.action(b.id,{}).items.length)return reply(409);
  const data={action:b.action};
  if(b.action==='fork'){
   if(!identity?.features?.includes('fork')||!Number.isSafeInteger(b.pos))return reply(412);
   const item=db('thread_history_1',d=>d.prepare("SELECT i.turn_id AS target FROM thread_items i JOIN thread_turns t ON i.thread_id=t.thread_id AND i.turn_id=t.turn_id WHERE i.thread_id=? AND i.rollout_ordinal=? AND i.item_type IN ('agentMessage','userMessage') AND t.status='completed'").get(b.id,b.pos));
   if(!item)return reply(409);
   data.target=item.target;data.cwd=target.cwd.replace(/^\\\\\?\\/,'');
  }
  if(b.action==='manageGoal'){
   if(!Number.isSafeInteger(b.updatedAt)||typeof b.before!=='string'||!['active','paused','complete','edit'].includes(b.change)||
      !['active','paused','blocked','usageLimited','budgetLimited'].includes(b.status))return reply(400);
   Object.assign(data,{change:b.change,updatedAt:b.updatedAt,status:b.status,before:b.before});
  }
  if(b.action==='goal'||b.action==='manageGoal'&&b.change==='edit'){
   if(typeof b.objective!=='string'||!b.objective.trim()||b.objective.length>3000)return reply(400);
   data.objective=b.objective.trim()
  }
  const key='action:'+b.request,stamp=hash(JSON.stringify([b.id,b.turn,data]));
  const old=record.prepare('SELECT * FROM sent WHERE id=?').get(key);
  if(old)return old.stamp===stamp&&old.result?reply(200,JSON.parse(old.result)):reply(409);
  claimed.add(b.id);
  try{
   if(!await identify(true)||!storage||!identity?.compatible||!canReview())return reply(412);
   if(!await ready(b.turn,'completed'))return;
   if(['plan','default'].includes(b.action)){
    const settings=await call(b.id,null,{selection:true,requireLive:true,followUpOwner:{account:identity.account,user:identity.user}});
    if(!settings.model)return reply(412);
    data.model=settings.model;data.effort=settings.effort;
   }
   const live=await liveState(threads().map(t=>t.id));
   if(!live||!canReview())return reply(412);
   const idle=db('thread_history_1',d=>{
    const cur={...latest(d,b.id),id:b.id};
    return cur.turn===b.turn&&cur.status==='completed'&&withQuestion(d,cur,activity(cur,live),answers.done)==='idle'
   });
   if(r.destroyed||!idle||jobs.action(b.id,{}).items.length)return reply(409);
   record.prepare('INSERT INTO sent VALUES (?,?,NULL)').run(key,stamp);
   const result=await call(b.id,b.turn,data,null,null,guard);
   if(['waiting','existing-goal','stale'].includes(result.error))return reply(409);
   if(!result.id&&!result.ok)return reply(412);
   if(data.action==='fork'&&result.id&&result.id!==b.id)record.prepare("INSERT OR IGNORE INTO branches VALUES (?,?,?)").run(result.id,b.id,data.target);
   record.prepare('UPDATE sent SET result=? WHERE id=?').run(JSON.stringify(result),key);
   return reply(200,result)
  }finally{claimed.delete(b.id)}
 }
 if(!test&&q.url==='/queue'){
  if(b.op==='add')b={...b,model:'',effort:'',fast:false};
  let attachments;
  if(b.op==='add'&&b.files?.length){
   try{attachments=await assemble(root,device.id,'',b.files)}catch{return reply(422)}
   if(!current()||!maySend(device.id,target))return reply(403);
  }
  if(!current())return reply(403);
  if(!b.op&&Object.hasOwn(b,'receipt'))return reply(200,{accepted:jobs.accepted(b.id,device.id,b.receipt)});
  if(guest&&b.op&&jobs.action(b.id,{}).held)return reply(403);
  const data=jobs.action(b.id,b,device.id,db('thread_history_1',d=>latest(d,b.id)),guest?group(target).projectKey:b.op==='take'?groups(db,true)(target).projectKey:undefined,attachments);
  if(data?.held&&!guest)for(const item of data.items)if(item.held)item.sender=item.sourceName||'已撤权设备';
  if(guest&&data?.held)return reply(200,{...jobs.mine(b.id,device.id),held:true});
  return reply(data?200:409,data||{})
 }
 if(!test&&(q.url==='/preview'||q.url==='/review'||q.url==='/media'&&b.projectPath!=null)){
  const folder=target.folder;
  if(!folder)return reply(403);
  if(q.url==='/preview'){
   try{return reply(200,await preview(root,folder,b,device.id,!guest||level(b.id.startsWith('project:')?b.id.slice(8):bound.key)===2))}
   catch{return reply(422)}
  }
  const request=q.url==='/media'?{op:'preview',path:b.projectPath,name:b.name,offset:b.offset,screen:b.screen}:b;
  try{return reply(200,await review(folder,request))}catch{return reply(422)}
 }
 if(q.url==='/turnfiles'){
  const rows=db('thread_history_1',d=>d.prepare("SELECT item_json FROM thread_items WHERE thread_id=? AND turn_id=? AND item_type='fileChange' ORDER BY rollout_ordinal DESC LIMIT 100").all(b.id,b.turn).flatMap(r=>JSON.parse(r.item_json).changes||[]).map(c=>({path:c.path,diff:c.diff||''})));
  return reply(200,{rows})
 }
 if(q.url==='/attachments'){
  const page=history(b.id,b.before,target);
  const rows=page.messages.reverse().flatMap(m=>m.files.map((f,index)=>({...f,id:b.id,pos:m.pos,index})));
  return reply(200,{rows,before:page.more?page.messages.at(-1)?.pos:undefined})
 }
 if(q.url==='/text'){
  if(!Number.isSafeInteger(b.pos)||!Number.isSafeInteger(b.offset)||b.offset<0)return reply(400);
  const m=history(b.id,b.pos+1,target,b.offset).messages.at(-1);
  return m?.pos===b.pos?reply(200,m):reply(404)
 }
 if(q.url==='/tasks'&&typeof b.failureFlow==='string'){
  return reply(200,db('thread_history_1',d=>failureSummary(d,target.id,b.failureFlow)));
 }
 if(q.url==='/tasks'&&b.group!==undefined){
  const result=db('thread_history_1',d=>commandGroup(d,target.id,b));
  return result?reply(200,{commandGroup:b.group,...result}):reply(409);
 }
 if(q.url==='/tasks')return reply(200,tasks(db,target,b));
 if(q.url==='/media'){
  if(Number.isSafeInteger(b.tool)&&Number.isSafeInteger(b.pos)){
   const row=db('thread_history_1',d=>d.prepare("SELECT item_json FROM thread_items WHERE thread_id=? AND rollout_ordinal=? AND item_type='mcpToolCall'").get(b.id,b.pos));
   const part=row&&toolParts(JSON.parse(row.item_json)).find(p=>p.index===b.tool&&p.name===b.name);
   if(!part)return reply(404);
   const bytes=Buffer.from(part.data,'base64'),size=bytes.length;
   if(b.offset==null)return size<=16777216?reply(200,{data:part.data}):reply(413);
   if(!Number.isSafeInteger(b.offset)||b.offset<0||b.offset>=size)return reply(416);
   const chunk=bytes.subarray(b.offset,b.offset+524288);
   return reply(200,{size,version:hash(bytes),data:chunk.toString('base64'),check:hash(chunk)});
  }
  const row=db('thread_history_1',d=>d.prepare("SELECT item_json FROM thread_items WHERE thread_id=? AND rollout_ordinal=? AND item_type IN ('userMessage','agentMessage')").get(b.id,b.pos));
  if(b.visualization!=null){
   const result=row&&await visualization(JSON.parse(row.item_json),target.id,b.visualization).catch(()=>null);
   return result?reply(200,result):reply(404);
  }
  const item=row&&media(JSON.parse(row.item_json),target,root)[b.index];
  if(!item?.path||item.name!==b.name)return reply(404);
  if(item.projectDoc&&!target.projectFiles)return reply(403);
  if(b.thumbnail===true||b.screen===true){
   const image=await thumbnail(item,b.screen===true);
   return image?reply(200,image):reply(404);
  }
  if(b.posterKey&&b.offset==null){
   const poster=await videoPoster(item,b.posterKey);
   return poster?reply(200,poster):reply(404);
  }
  if(b.offset!=null)return reply(200,part(item,b.offset));
  if(item.size>16777216)return reply(413);
  return reply(200,{data:fs.readFileSync(item.path).toString('base64')});
 }
 if(q.url==='/mark'){
  if(b.key==='folder')return reply(412);
  if(b.key==='pin'){
   if(test)return reply(412);
   if(typeof b.value!=='boolean')return reply(400);
   if(claimed.has(b.id))return reply(409);
   claimed.add(b.id);
   try{
    const result=await call(b.id,null,{threadPins:true,pin:b.value});
    if(!Array.isArray(result.ids)||result.ids.includes(b.id)!==b.value)return reply(412);
    return reply(200,{pin:b.value});
   }finally{claimed.delete(b.id)}
  }
  if(b.key==='unread'){
   if(test)return reply(412);
   if(claimed.has(b.id))return reply(409);
   claimed.add(b.id);
   try{
    const live=(await call([b.id])).states;
    if(!live||!current())return reply(412);
    const cur=db('thread_history_1',d=>{
     const t={...latest(d,b.id),id:b.id};
     return withQuestion(d,t,activity(t,live),answers.done)==='idle'?t:null;
    });
    if(!cur?.turn||cur.status!=='completed'||b.value!==cur.turn+'|completed')return reply(409);
    if(jobs.action(b.id,{}).items.length||jobs.issues().has(b.id))return reply(423);
    const result=await call([[b.id,cur.turn]],null,{readFlags:true,unread:true});
    if(result.flags?.[b.id]!==true&&result.missing!==b.id)return reply(412);
    const latestTurn=db('thread_history_1',d=>latest(d,b.id));
    if(latestTurn.turn!==cur.turn||latestTurn.status!=='completed')return reply(409);
    desk.mark(b.id,'seen','');
    return reply(200,{unread:true});
   }finally{claimed.delete(b.id)}
  }
  if(b.key==='seen'){
   const cur=db('thread_history_1',d=>latest(d,b.id));
   if(b.value!==cur.turn+'|'+cur.status)return reply(409);
   await markRead([{id:b.id,...cur}]);return reply(200)
  }
  return reply(desk.mark(b.id,b.key,b.value)?200:400);
 }
 if(!test&&q.url==='/control'){
  const cur=db('thread_history_1',d=>latest(d,b.id));
  if(!cur.turn||cur.turn!==b.turn||claimed.has(b.id))return reply(409);
  if(b.action==='stop'?cur.status!=='inProgress':b.action!=='rename'||typeof b.title!=='string'||!b.title.trim()||b.title.length>100)return reply(400);
  claimed.add(b.id);
  try{
   if(!await ready(b.turn,cur.status))return;
   const result=await call(b.id,b.turn,{control:b.action,title:b.title},null,null,guard);
   return reply(result.ok?200:412)
  }finally{claimed.delete(b.id)}
 }
 if(q.url==='/stream'){
  const cur=db('thread_history_1',d=>latest(d,b.id));
  if(!b.turn||cur.turn!==b.turn||cur.status!=='inProgress')return reply(409);
  if(!await ready(b.turn,'inProgress'))return;
  return streams.subscribe(device.id,b.id,b.turn,r,current,
   text=>db('thread_history_1',d=>questionStream(d,b.id,b.turn,text)));
 }
 if(q.url==='/predict'){
  const cur=db('thread_history_1',d=>latest(d,b.id));
  if(!b.turn||cur.turn!==b.turn||cur.status!=='completed')return reply(409);
  // Both probes share one budget below Android's 30 s read timeout.
  // Only 'inactive' is safe to repeat: no prediction has started yet.
  const prediction={predict:true,deadline:Date.now()+26000};
  let pred=await call(b.id,b.turn,prediction,null,null,guard);
  if(pred.reason==='inactive'){
   if(!await ready(b.turn,'completed'))return;
   pred=await call(b.id,b.turn,prediction,null,null,guard);
  }
  return reply(200,{text:typeof pred.text==='string'?pred.text.slice(0,12000):''});
 }
 if(q.url==='/answer'){
  return answerOnce(claimed,b.id,async()=>{
   if(!canReview())return reply(403);
   if(!await ready(b.turn))return;
   const {q:pending,request}=await currentQuestion(b.id);
   const status=validate(pending,b);
   if(status!==200)return reply(status);
   if(!current()||!canReview())return reply(403);
   if(answers.done(pending.key))return reply(409);
   const fresh=db('thread_history_1',d=>latest(d,b.id));
   if(fresh.turn!==pending.turn||(!request&&db('thread_history_1',d=>question(d,{...fresh,id:b.id}))?.key!==pending.key))return reply(409);
   const after=lastUser(b.id);
   const result=await call(b.id,pending.turn,{...(!test?{followUpOwner:{account:identity.account,user:identity.user}}:{}),question:pending.kind,source:pending.source,rows:pending.questions,answers:b.answers,request},null,null,guard);
   if(!result.resolved)return reply(result.error==='stale'?409:412);
   answers.save(pending.key,device.id);
   if(result.turn&&result.sentText)senders.record(b.id,result.turn,device.id,{text:result.sentText},after);
   return reply(200,{resolved:true});
  },()=>reply(423));
 }
 if(q.url==='/decision'){
  if(!canReview())return reply(403);
  if(claimed.has(b.id))return reply(409);
  claimed.add(b.id);
  try{
   // Turnless MCP requests use the request snapshot, not a synthetic turn.
   if(b.turn&&!await ready(b.turn))return;
   const status=await resolveReview((id,turn,prompt,review)=>call(id,turn,prompt,review,null,guard),b.id,b.turn,b.key,b.choice,canReview,b.values);
   return reply(status,{resolved:status===200});
  }finally{claimed.delete(b.id)}
 }
 if(q.url==='/history'){
  const viewer=!test&&(scope||access()).shared.has((group||groups(db,true))(target).projectKey)?device.id:null;
  let page=history(b.id,b.before,target,0,b.posterAnchor,viewer);
  const parent=origin(b.id);
  if(!page.more&&parent&&available.some(x=>x.id===parent.source)){
   const fork=db('thread_history_1',d=>d.prepare('SELECT rollout_end_ordinal AS end FROM thread_turns WHERE thread_id=? AND turn_id=? AND status=?').get(parent.source,parent.target,'completed'));
   if(fork?.end){
    const inherited=history(parent.source,Math.min(fork.end+1,b.before||Number.MAX_SAFE_INTEGER),target,0,undefined,viewer);
    if(!page.turn)Object.assign(page,{status:'completed',turn:parent.target,inherited:true});
    const earlier=inherited.messages.filter(m=>m.pos<(page.messages[0]?.pos??Infinity)).map(m=>({...m,files:[],total:m.text.length,inherited:true}));
    page.messages=[...earlier,...page.messages];page.more=inherited.more;
    page.parent=parent.source;
   }
  }
  if(canReview()&&b.reading&&!page.inherited&&!target.archived)page.reading=sync.reading(b.id);
  page.card=db('thread_history_1',d=>activityCard(d,b.id,page.turn));
  if(!test){
   const {projectKey,project}=(group||groups(db,true))(target);
   Object.assign(page,{projectKey,project});
  }
  page.tokens=target.tokens_used;page.archived=!!target.archived;page.viewOnly=guest&&level(group(target).projectKey)===1;page.readonly=page.viewOnly||page.archived||identity?.compatible===false;
  page.model=target.model||"";page.effort=target.reasoning_effort||"";
  const handoff=sync.exchange(b.id,{});
  page.syncWarning=mirror.warning(b.id);
  const qstate=canReview()?jobs.action(b.id,{}):jobs.mine(b.id,device.id);page.handoff=handoff.rev;page.queued=qstate.items.length;page.paused=qstate.paused;
  page.step=db('thread_history_1',d=>d.prepare("SELECT item_type AS type,created_at_ms AS time FROM thread_items WHERE thread_id=? AND turn_id=? AND item_type IN ('commandExecution','fileChange','plan','collabAgentToolCall','mcpToolCall','webSearch') ORDER BY rollout_ordinal DESC LIMIT 1").get(b.id,page.turn));
  const live=page.archived||identity?.compatible===false?null:await liveState(available.map(t=>t.id));
  page.activity=activity({...page,id:b.id},live);
  if(page.question&&page.activity!=="approval")page.activity="input";
  if(page.activity==='running'&&page.status==='inProgress'){
   page.activity=db('thread_history_1',d=>displayActivity(d,{...page,id:b.id},page.activity));
   page.replyReady=page.activity==='idle';
  }
  page.live=!!live;
  if(canReview()&&desktopFirst&&page.live&&!b.before&&!page.readonly&&!page.inherited&&!page.question&&!['approval','input'].includes(page.activity)){
   mirror.opened(b.id,device.id,handoff);
  }
  page.canReview=canReview()&&!!identity?.features.includes('review');
  const needsInput=['approval','input'].includes(page.activity);
  // A transient resume failure must not hide the rest of the history.
  const needsHistory=needsInput&&page.live&&page.status==='inProgress'&&page.turn&&!page.archived&&(page.canReview||!guest);
  const loaded=!needsHistory||await prepare(page.turn,page.status)===200;
  if(loaded&&page.canReview&&needsInput){
   const result=await call(b.id,null,null,{});
   page.reviews=(result.pending||[]).map(describe);
   if(page.reviews.length)page.activity='approval';
  }
  if(loaded&&canReview()&&page.activity==='input'&&page.live&&identity?.features.includes('answer')){
   const {q:pending}=await currentQuestion(b.id);
   if(pending&&pending.turn===page.turn&&!answers.done(pending.key)){
    page.form={key:pending.key,turn:pending.turn,questions:pending.questions};
   }
  }
  const receipt=answers.status(b.answerKey,device.id);
  if(receipt)page.answerReceipt={key:b.answerKey,status:receipt};
  const etag=hash(JSON.stringify(page));
  if(b.etag===etag)return reply(200,{same:true});
  return reply(200,{...historyDelta(page,b),etag});
 }
 if(q.url!=='/send'||!validMessage(b)||!/^[-a-f0-9]{36}$/.test(b.request))return reply(400);
 if(test&&b.id!==fixture)return reply(403);
 const stamp=receiptStamp(b,false);
 const old=record.prepare('SELECT * FROM sent WHERE id=?').get(b.request);
 if(old)return old.stamp===stamp&&old.result?reply(200,{turn:old.result}):reply(409);
 const cur=db('thread_history_1',d=>latest(d,b.id));
 if(!cur.turn){
  const parent=origin(b.id);
  if(parent&&available.some(x=>x.id===parent.source)&&parent.target===b.turn){cur.turn=parent.target;cur.status='completed'}
 }
 if(!cur.turn||cur.turn!==b.turn||cur.status!==b.status||claimed.has(b.id))return reply(409);
 claimed.add(b.id);
 try{
  const clear=canReview()?sentDraft(sync,b.id,b.text,b.draftRevision):null;
  const prompt={...(test?settings(b):{}),...await pack(device,b,target.cwd)};
  if(!current()||!maySend(device.id,target))return reply(403);
  const token=secret();
  delivery.begin(b.request,stamp,device.id,false,token);
  let sent;
  try{
   sent=await followUp(target,cur,{...prompt,lanReceiptKey:token},device.id,r,b.request,()=>delivery.dispatch(b.request,token));
  }catch(error){delivery.abandon(b.request,token);throw error}
  // bridge.mjs returns this only before it calls sendFollowUpMessage.
  if(sent.blocked||sent.error==='target mismatch'){
   probes.forget(b.request);
   delivery.notSent(b.request,device.id,sent.blocked||'changed');
   return reply(412);
  }
  if(!sent.turn)return reply(412);
  record.prepare('UPDATE sent SET result=? WHERE id=?').run(sent.turn,b.request);
  probes.forget(b.request);
  const cleared=clear?.();
  if(cleared){
   watch.handoff(b.id,cleared.rev);
   mirror.changed(b.id,device.id,cleared);
   void mirror.tick().catch(()=>{});
  }
  reply(200,{turn:sent.turn,clearedRev:cleared?.rev});
 }finally{claimed.delete(b.id)}
}
function listener(allowed,overlay=false){
const server=createServer({key,cert:key,minVersion:'TLSv1.2',requestTimeout:35000},async(q,r)=>{
 const reply=(status,data={})=>{const json=JSON.stringify(data);trafficSample(0,Buffer.byteLength(json));r.writeHead(status,{'Content-Type':'application/json','Cache-Control':'no-store','Content-Length':Buffer.byteLength(json)});r.end(json)};
 try{
  if(q.method!=='POST'||q.headers.origin||q.headers['content-type']!=='application/json'||(!test&&!allowed(q.socket.remoteAddress))||(overlay&&q.url==='/pair'))return reply(403);
  const limit=q.url==='/chunk'&&devices.find(q.headers.authorization||'')?750000:q.url==='/dictate'&&devices.find(q.headers.authorization||'')?5200000:['/create','/send','/workbench'].includes(q.url)&&devices.find(q.headers.authorization||'')?12*1024*1024:160000;
  let length=0,buf=[];
  for await(const part of q){length+=part.length;if(length>limit)return reply(413);buf.push(part)}
  trafficSample(length);await route(q,JSON.parse(Buffer.concat(buf)),reply,r);
 }catch{if(!r.headersSent)reply(503);else r.end()}
});
// Each device can have watch, generation stream, list, history and media connections.
server.maxConnections=48;
return server;
}
let iroh='',relayProfile='';
function startIroh(){
 try{
  const path=file('relay-profile.pem');
  if(fs.existsSync(path)){
   relayProfile=fs.readFileSync(path,'utf8');
   if(Buffer.byteLength(relayProfile)>8192)throw Error();
  }
 }catch{relayProfile='';console.error('Invalid private relay profile');return}
 const loop=listener(ip=>ip==='127.0.0.1',true);
 loop.on('error',()=>console.error('Iroh loopback unavailable'));
 loop.listen(0,'127.0.0.1',()=>{
  const child=spawn('../dist/codex-iroh.exe',[String(loop.address().port)],{windowsHide:true,env:{...process.env,CODEX_LAN_RELAY_PROFILE:relayProfile},stdio:['pipe','pipe','ignore']});
  child.on('error',()=>console.error('Iroh helper unavailable'));
  child.stdin.on('error',()=>{});
  child.once('close',()=>{iroh='';loop.close()});
  createInterface({input:child.stdout}).on('line',line=>{
   if(/^[a-f0-9]{64}$/.test(line))iroh=line;
  });
  // Derive a stable endpoint identity without writing another private key.
  child.stdin.write(createHash('sha256').update('codex-lan-iroh-v1').update(key).digest());
 });
}
const server=listener(local);
server.listen(port,addr,()=>{
 delivery.recover();
 if(!test){
  try{
   const config=overlayConfig(addr,networkInterfaces(),process.env);
   if(config){
    const extra=listener(config.allows,true);
    extra.on('error',()=>console.error('Overlay listener unavailable'));
    extra.listen(port,config.addr);
   }
  }catch{console.error('Overlay disabled: check interface and peers')}
 }
 if(!test&&(process.env.CODEX_LAN_IROH??(fs.existsSync('../.local/iroh.enabled')?'1':'0'))==='1')startIroh();
 if(!test)identify();
 fs.writeFileSync(file('pid'),String(process.pid));
 if(managed&&!test){
  const udp=createSocket('udp4');
  udp.on('error',()=>{try{udp.close()}catch{}});
  udp.on('message',(msg,peer)=>{
   if(local(peer.address)&&msg.toString()==='CodexLAN-discover-1')udp.send('CodexLAN '+pin,peer.port,peer.address);
  });
  udp.bind(port,'0.0.0.0');
 }
 if(managed){
  clearCode();
  const control=createInterface({input:process.stdin,terminal:false});
  control.on('line',async line=>{
   if(line==='stop')return control.close();
   const [action,id]=line.split(' ');
   if(action==='rename'){
    try{devices.rename(id,Buffer.from(line.split(' ')[2]||'','base64').toString('utf8'),true)}
    catch{console.error('Device rename failed')}
   }
   if(action==='impact'||action==='apply'){
    const [,,mode,rev,levels,ticket,token,option]=line.split(' ');
    if(!/^[a-f0-9]{32}$/.test(ticket)||!['grant','disable','remove'].includes(mode))return;
    const dest=file('access-'+ticket);
    const respond=value=>{
     fs.writeFileSync(dest+'.tmp',value);fs.renameSync(dest+'.tmp',dest);
     setTimeout(()=>{try{fs.rmSync(dest,{force:true})}catch{}},30000).unref();
    };
    try{
     const scope=access(),data=scope.summary(),d=devices.byId(id);
     const all=mode!=='grant';
     if(!d||!all&&(rev!==data.revision||d.role!=='guest'||levels.length!==data.projects.length))return respond('409');
     const edits=all?[{device:id}]:data.projects.map((p,i)=>({device:id,project:p.id,level:Number(levels[i])}));
     const plan=await inspectLoss(all?edits:reductions(scope,edits),all);
     if(data.revision!==access().summary().revision)return respond('409');
     const info=plan.impact;
     const key=hash(JSON.stringify([info.token,mode,data.revision,levels]));
     if(action==='impact')return respond([key,info.running,info.queued,info.approval,info.input,+info.uncertain].join(' '));
     if(token!==key)return respond('409');
     if(mode==='remove')devices.remove(id);
     else if(mode==='disable')devices.role(id,false);
     else if(scope.update({revision:rev,changes:edits})!==200)return respond('409');
     const turns=plan.commit(option==='stop');
     disconnect(id);
     if(all)try{prune(id)}catch{console.error('Upload cleanup failed')}
     const result=await interruptTurns(turns);
     respond(result.unconfirmed||info.uncertain?'202':'200');
    }catch{try{respond('409')}catch{console.error('Access acknowledgement failed')}}
    return;
   }
   if(action==='catalog'||action==='grant'){
    const [, ,rev,levels,ack]=line.split(' '),ticket=action==='catalog'?rev:ack;
    if(!/^[a-f0-9]{32}$/.test(ticket)||devices.byId(id)?.role!=='guest')return;
    try{
     const scope=access(),data=scope.summary(),d=devices.byId(id);
     const value=action==='catalog'?[data.revision,...data.projects.map(p=>p.name.replace(/[\t\r\n]/g,' ')+'\t'+scope.level(d,p.id))].join('\n'):
      String(scope.update({revision:rev,changes:data.projects.map((p,i)=>({device:id,project:p.id,level:Number(levels[i])}))}));
     if(action==='grant'&&value==='200'){
      const losses=data.projects.flatMap((p,i)=>scope.level(d,p.id)>Number(levels[i])?[{device:id,project:p.id}]:[]);
      handover.plan(losses,[]).commit();disconnect(id);
     }
     const dest=file('access-'+ticket);
     fs.writeFileSync(dest+'.tmp',value);fs.renameSync(dest+'.tmp',dest);
     setTimeout(()=>{try{fs.rmSync(dest,{force:true})}catch{}},15000).unref();
    }catch{console.error('Project access unavailable')}
   }
   if(['enable','disable','remove'].includes(action)){feeds.get(id)?.end();streams.closeDevice(id);disconnectPreview(id)}
   if(action==='remove'||action==='disable')revokeDevice(id,action==='remove');
   if(action==='enable')devices.role(id,true);
   if(action==='cancel')clearCode();
   if(line==='pair'||line==='review'){
    try{pair(line==='review')}catch{clearCode();console.log('QR failed')}
   }
  });
  // A closed private pipe means the owning tray has exited.
  control.on('close',()=>{server.close();clearCode();record.close();process.exit(0)});
 }else if(!devices.count||process.argv.includes('--pair'))pair();else clearCode();
 if(managed&&!test)import('./steward/observe.mjs').then(({watch})=>watch(call).unref()).catch(()=>console.warn('CLS monitor unavailable'));
 console.log('Codex LAN ready',build.version,addr,port);
});
