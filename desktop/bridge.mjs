import {firstTurnOptions} from './first-turn.mjs';
import {selection} from './selection.mjs';
import {prepareHistory} from './follow-up.mjs';
import {reflectDraft} from './composer-sync.mjs';
import {assistantText} from './workspace.mjs';
import {desktopTools} from './native-tools.mjs';
import {desktopReviews} from './reviews.mjs';
import {readSidebar} from './sidebar.mjs';
export async function readFlags(manager,id,prompt){
 const flags={},desired=prompt.unread===true?true:prompt.mark===true?false:null;
 // Never load a conversation just to inspect its dot. Compare the latest turn again in the PC process.
 for(const [key,turn] of id){
  let meta,summary;
  try{
   meta=await manager.getCachedConversationMetadata(key);
   if(!turn||(meta?.latestTurnId&&meta.latestTurnId!==turn))continue;
   summary=await manager.getThreadListSummary(key);
   // Older threads can be absent from the desktop list. Use the LAN read receipt
   // only for that case, never for a failed write, active thread or stale turn.
   if(!summary&&desired===true)return {flags,missing:key};
   if(typeof summary?.hasUnreadTurn!=='boolean'||summary.threadRuntimeStatus?.type==='active')continue;
   if(desired!==null&&summary.hasUnreadTurn!==desired){
    const current=await manager.getCachedConversationMetadata(key);
    try{if(current?.latestTurnId&&current.latestTurnId!==turn)continue;}finally{current?.[Symbol.dispose]?.()}
    if(desired){
     await manager.markConversationAsUnread(key);
     const confirmed=await manager.getThreadListSummary(key);
     try{if(typeof confirmed?.hasUnreadTurn==='boolean')flags[key]=confirmed.hasUnreadTurn}
     finally{confirmed?.[Symbol.dispose]?.()}
    }else{
     await manager.markConversationAsRead(key);
     flags[key]=false;
    }
   }else flags[key]=summary.hasUnreadTurn;
  }catch{}finally{summary?.[Symbol.dispose]?.();meta?.[Symbol.dispose]?.()}
 }
 return {flags};
}
async function inside(id,previous,prompt,review,handle){
 // No message text or credentials. The renderer can finish after the LAN process exits.
 const ledger='codex-lan.completed.v1';
 if(id?.lanReceiptQuery){
  const entries=JSON.parse(localStorage.getItem(ledger)||'[]');
  return entries.find(x=>x.key===id.lanReceiptQuery)||{};
 }
 function completed(value){
  if(prompt?.lanReceiptKey&&value.turn)try{
   const entries=JSON.parse(localStorage.getItem(ledger)||'[]');
   entries.push({key:prompt.lanReceiptKey,id:value.id,turn:value.turn});
   localStorage.setItem(ledger,JSON.stringify(entries.slice(-128)));
  }catch{} // The normal response must still reach the LAN service.
  return value;
 }
 const scripts=Array.from(document.scripts).filter(s=>/^app:\/\/-\/assets\/[a-zA-Z0-9_-]+\.[a-z0-9]+\.js$/.test(s.src)&&s.type==='module'||/^app:\/\/-\/assets\/348410\.[a-z0-9]+\.js$/.test(s.src));
 scripts.sort((a,b)=>Number(b.src.includes('/348410.'))-Number(a.src.includes('/348410.')));
 let req;
 for(const entry of scripts.slice(0,12)){
  try{const candidate=(await import(entry.src)).__webpack_require__;if(typeof candidate==='function'&&typeof candidate('qVVw').l==='function'){req=candidate;break}}catch{}
 }
 if(!req)return {error:'version'};
 const ctx=req('qVVw').l();
 if(!ctx)return {error:'No window context'};
 if(id===null&&prompt?.clsProject){
  const app=ctx.getManagerForHost(ctx.scope,'local');
  const request=(method,args)=>Promise.race([app.sendRequest(method,args),new Promise((_,fail)=>setTimeout(()=>fail(Error(method+' timeout')),3200))]);
  const normalize=s=>String(s||'').replaceAll('\\','/').replace(/\/$/,'').toLowerCase();
  const ids=[];
  let cursor;
  do{
   const page=await request('thread/loaded/list',{cursor,limit:100});
   ids.push(...page.data);
   cursor=page.nextCursor;
  }while(cursor&&ids.length<1000);
  const target=[];
  await Promise.all(ids.map(async key=>{
   const meta=await Promise.resolve().then(()=>app.getCachedConversationMetadata(key)).catch(()=>null);
   try{if(normalize(meta?.cwd)===normalize(prompt.clsProject))target.push(key)}
   finally{meta?.[Symbol.dispose]?.()}
  }));
  if(prompt.clsSnapshot)return {sessions:target};
  const visibility=new Map();
  const connected=async key=>{
   try{
    const result=await request('mcpServer/tool/call',{threadId:key,server:'project_steward',tool:'board',arguments:{}});
    if(result.isError)return false;
    const rows=JSON.parse(result.content[0].text);
    if(!Array.isArray(rows))return false;
    const peers=(prompt.clsRows||[]).filter(r=>r.session!==key&&target.includes(r.session));
    const seen=peers.filter(r=>rows.some(x=>x.会话===r.label&&x.任务===r.task&&x.进度===r.progress&&JSON.stringify(x.已执行修改)===JSON.stringify(r.edited)));
    visibility.set(key,{expected:peers.length,seen:seen.length});
    return true;
   }catch(e){return /not found|unknown|not configured|not available/i.test(String(e))?false:null}
  };
  let states=await Promise.all(target.map(connected));
  const refresh=!prompt.clsProbe&&(prompt.clsChanged||states.some(x=>!x));
  if(refresh){
   await request('config/mcpServer/reload',{});
   await new Promise(resolve=>setTimeout(resolve,700));
   states=await Promise.all(target.map(connected));
  }
  const checks=Array.from(visibility.values());
  return {loaded:ids.length,refreshed:refresh,matched:target.length,unknown:states.filter(x=>x===null).length,connected:states.filter(Boolean).length,
   verifiedPeers:checks.filter(x=>x.expected>0&&x.seen===x.expected).length,
   peerReads:checks.reduce((n,x)=>n+x.seen,0)};
 }
 if(prompt?.mirrorDraft){
  const auth=req('tIwb');
  if(ctx.scope.get(auth.chatGptAuthenticatedAccountId$)!==prompt.account||ctx.scope.get(auth.o)!==prompt.user)return {status:'blocked'};
  return handle(id,prompt.mirrorDraft);
 }
 if(prompt?.threadPins){
  const scope=ctx.scope,service=req('J3me').appServices?.pinnedThreads;
  const read=async()=>{
   const state=await service.list({useAppServerPins:true});
   const local=state.threadIdsByHostId?.local;
   if(!Array.isArray(local)||!Array.isArray(state.threadIds))throw Error('Pins unavailable');
   const ordered=new Set(state.serverOrderedThreadIds??[]);
   return state.threadIds.filter(key=>!ordered.has(key)||local.includes(key));
  };
  let sidebar;
  if(prompt.sidebar){
   const auth=req('tIwb');
   if(scope.get(auth.chatGptAuthenticatedAccountId$)!==prompt.account||scope.get(auth.o)!==prompt.user)return {error:'account changed'};
   try{sidebar=handle(document)}catch{sidebar=[]}
  }
  let ids=await read().catch(e=>{if(sidebar)return [];throw e});
  if(id!==null&&typeof prompt.pin==='boolean'&&ids.includes(id)!==prompt.pin){
   const ok=await req('bEt4').L(scope,id,prompt.pin,undefined,{hostId:'local'});
   if(!ok)return {error:'pin rejected'};
   for(let i=0;i<8;i++){
    ids=await read();
    if(ids.includes(id)===prompt.pin)break;
    await new Promise(resolve=>setTimeout(resolve,150));
   }
   if(ids.includes(id)!==prompt.pin)return {error:'pin not confirmed'};
  }
  return {ids,sidebar};
 }
 if(id===null&&prompt?.identity){
  const auth=req('tIwb'),manager=ctx.getManagerForHost(ctx.scope,'local');
  const features=[];
  for(const [module,key,name] of [['OO8O','y','fork'],['yy1r','g','create'],['jzIZ','$','dictate']]){
   try{if(typeof req(module)[key]==='function')features.push(name)}catch{}
  }
  const checks={
   live:['getWorkInProgress','getThreadListSummary','getConversationHistoryMetadata'],
   send:['getCachedConversationMetadata','getConversationHistoryMetadata','sendFollowUpMessage'],
   stop:['interruptConversation'],answer:['replyWithUserInputResponse'],
   mcpReview:['replyWithMcpServerElicitationResponse'],
   review:['getTurn','replyWithCommandExecutionApprovalDecision','replyWithFileChangeApprovalDecision','replyWithPermissionsRequestApprovalResponse']
  };
  for(const [name,methods] of Object.entries(checks))if(methods.every(k=>typeof manager?.[k]==='function'))features.push(name);
  return {features,account:ctx.scope.get(auth.chatGptAuthenticatedAccountId$),user:ctx.scope.get(auth.o),
   compatible:features.includes('live')&&features.includes('send')};
 }
 if(id===null&&prompt?.wav){
  const transcribe=req('jzIZ').$;
  const bytes=Uint8Array.from(atob(prompt.wav),c=>c.charCodeAt(0));
  const auth=req('tIwb');
  const expectedIdentity={accountId:ctx.scope.get(auth.chatGptAuthenticatedAccountId$),userId:ctx.scope.get(auth.o)};
  if(!expectedIdentity.accountId||!expectedIdentity.userId)throw Error('sign in');
  const result=await transcribe(new Blob([bytes],{type:'audio/wav'}),{
   expectedIdentity,durationMs:(bytes.length-44)/32,signal:AbortSignal.timeout(60000)
  });
  return {text:result?.text?.trim()||''};
 }
 const manager=ctx.getManagerForHost(ctx.scope,'local');
 if(prompt?.nativeTools){
  const auth=req('tIwb'),owner=prompt.owner;
  const authorized=()=>ctx.scope.get(auth.chatGptAuthenticatedAccountId$)===owner.account&&ctx.scope.get(auth.o)===owner.user;
  return handle(manager,req('J3me').appServices,id,prompt.nativeTools,authorized);
 }
 if(prompt?.prepareHistory||prompt?.followUpOwner){
  const auth=req('tIwb'),owner=prompt.prepareHistory??prompt.followUpOwner;
  const authorized=()=>!!owner.account&&!!owner.user&&ctx.scope.get(auth.chatGptAuthenticatedAccountId$)===owner.account&&ctx.scope.get(auth.o)===owner.user;
  if(prompt.selection)return authorized()?handle(manager,id,prompt.change,authorized,prompt.requireLive===true):{error:'access'};
  if(prompt.prepareHistory)return handle(manager,id,previous,owner.cwd,authorized);
  if(!authorized())return {error:'target mismatch'};
 }
 if(id===null&&prompt?.quota){
  const auth=req('tIwb');
  const matches=()=>prompt.account&&prompt.user&&ctx.scope.get(auth.chatGptAuthenticatedAccountId$)===prompt.account&&ctx.scope.get(auth.o)===prompt.user;
  if(!matches())return {error:'identity'};
  const r=await manager.sendRequest('account/rateLimits/read',{});
  try{
   if(!matches())return {error:'identity'};
   const q=r.rateLimitsByLimitId?.codex??r.rateLimits;
   const windows=[q?.primary,q?.secondary].filter(w=>Number.isFinite(w?.usedPercent)&&w.usedPercent>=0)
    .map(w=>({remaining:Math.max(0,100-w.usedPercent),
      minutes:Number.isSafeInteger(w.windowDurationMins)?w.windowDurationMins:null,
      reset:Number.isSafeInteger(w.resetsAt)?w.resetsAt:null}));
   return {windows,credits:q?.credits?.hasCredits&&Number(q.credits.balance)>0?Number(q.credits.balance):null};
  }finally{r?.[Symbol.dispose]?.()}
 }
 if(id===null&&prompt?.catalog){
  const c=prompt.catalog?{cwds:[prompt.catalog]}:{},rows=[];
  let skills=false,plugins=false;
  try{
   const r=await manager.sendRequest("skills/list",c);
   try{for(const root of r.data||[])for(const s of root.skills||[]){
    if(s.enabled&&s.name&&s.path)rows.push({type:'skill',name:s.name,path:s.path,displayName:String(s.interface?.displayName||'').trim().slice(0,160),description:String(s.description||'').slice(0,200)});
   }skills=true}finally{r?.[Symbol.dispose]?.()}
  }catch{}
  try{
   const r=await manager.sendRequest('plugin/list',{...c,marketplaceKinds:['local']});
   try{for(const source of r.marketplaces||[])for(const p of source.plugins||[]){
    if(p.installed&&p.id)rows.push({type:'plugin',name:p.name||p.id,pluginId:p.id,enabled:!!p.enabled});
   }plugins=true}finally{r?.[Symbol.dispose]?.()}
  }catch{}
  return {skills,plugins,rows};
 }
 if(prompt?.stream){
  const t=await manager.getLatestTurnMessages(id);
  try{
   if(!t||t.turnId!==previous)return {end:true};
   return {end:t.status!=='inProgress',text:typeof t.response==='string'?t.response:''};
  }finally{t?.[Symbol.dispose]?.()}
 }
 if(review)return handle(manager,id,review.snapshot?review:null);
 if(Array.isArray(id)&&prompt?.readFlags)return handle(manager,id,prompt);
 if(Array.isArray(id)){
  const allowed=new Set(id),states={};
  const jobs=await manager.getWorkInProgress();
  try{
   for(const job of jobs){
    const key=job.conversationId;
    if(!allowed.has(key))continue;
    const item=states[key]??={flags:[],running:false,pending:false};
    if(['active-turn','active-runtime','pending-send','unconfirmed-submission'].includes(job.kind))item.running=true;
    if(job.kind==='pending-request')item.pending=true;
   }
   await Promise.all(Object.entries(states).map(async ([key,item])=>{
    const summary=await manager.getThreadListSummary(key);
    try{
     const runtime=summary?.threadRuntimeStatus;
     if(runtime?.type==='active'){
      item.flags=Array.from(runtime.activeFlags||[]);
      item.running=true;
     }
     if(item.pending&&!item.flags.includes('waitingOnApproval')){
      const meta=await manager.getConversationHistoryMetadata(key);
      try{
       if(meta?.requests?.some(r=>!r.completed&&(
        /requestApproval|applyPatchApproval|execCommandApproval/i.test(r.method)||
        r.method==='mcpServer/elicitation/request'&&r.params?.threadId===key
       )))item.flags=['waitingOnApproval'];
      }finally{meta?.[Symbol.dispose]?.()}
     }
    }finally{summary?.[Symbol.dispose]?.()}
   }));
   return {states};
  }finally{jobs?.[Symbol.dispose]?.()}
 }
 if(id?.projectRoot){
  const created=await req('f1Jb').y().createLocal({appearance:null,initializeDefaultWorkspaceGitRepository:false,name:id.name,setActive:false,sources:[id.projectRoot]});
  return {id:created?.projectId}
 }
 if(id?.create||id?.general){
  if(prompt.plan===true){
   const modes=await manager.sendRequest('collaborationMode/list',{});
   try{if(!modes.data.some(m=>m.mode==='plan'))return {error:'unavailable'}}
   finally{modes?.[Symbol.dispose]?.()}
  }
  const result=await req('yy1r').g(ctx.scope,'local',handle(id,prompt),{});
  return completed({id:result.conversationId,turn:result.firstTurn?.turnId,status:result.firstTurn?.status,error:result.firstTurn?.message?.slice(0,120)});
 }
 if(typeof prompt?.archived==='boolean'){
  const result=await manager.sendRequest(prompt.archived?'thread/archive':'thread/unarchive',{threadId:id});
  result?.[Symbol.dispose]?.();
  return {archived:prompt.archived};
 }
 async function liveSettings(){
  const auth=req('tIwb'),owner=prompt.followUpOwner;
  const live=await handle(manager,id,null,()=>ctx.scope.get(auth.chatGptAuthenticatedAccountId$)===owner.account&&ctx.scope.get(auth.o)===owner.user,true);
  if(live.error||!live.model||!live.effort)return null;
  return {model:live.model,reasoningEffort:live.effort,
   serviceTier:live.fast&&!prompt.clsRecovery?'priority':'default'};
 }
 const live=prompt?.followUpOwner&&prompt.question!=='tool'?await liveSettings():{serviceTier:null};
 if(!live)return {error:prompt?.question?'stale':'target mismatch'};
 const meta=await manager.getCachedConversationMetadata(id);
 if(prompt?.modes){
  const r=await manager.sendRequest('collaborationMode/list',{});
  try{return {modes:r.data.map(m=>m.mode).filter(m=>['plan','default'].includes(m))}}
  finally{r?.[Symbol.dispose]?.();meta?.[Symbol.dispose]?.()}
 }
 if(prompt?.readGoal){
  try{
   if(!meta?.historyAttached||meta.latestTurnId!==previous)return {error:'stale'};
   const result=await manager.sendRequest("thread/goal/get",{threadId:id});
   try{return {status:result.goal?.status||'',objective:result.goal?.objective||'',updatedAt:result.goal?.updatedAt}}
   finally{result?.[Symbol.dispose]?.()}
  }finally{meta?.[Symbol.dispose]?.()}
 }
 if(prompt?.action){
  try{
   if(!meta?.historyAttached||meta.latestTurnId!==previous)return {error:'stale'};
   const snapshot=await manager.getConversationHistoryMetadata(id);
   try{if(snapshot?.requests?.length)return {error:'waiting'}}finally{snapshot?.[Symbol.dispose]?.()}
   if(prompt.action==='fork'){
    const result=await req('OO8O').y(ctx.scope,'local',{sourceConversationId:id,targetTurnId:prompt.target,cwd:prompt.cwd,workspaceRoots:[prompt.cwd]});
    if(result.conversationId&&result.conversationId!==id)try{await manager.setThreadTitle(result.conversationId,('分支 · '+(meta.title||'独立会话')).slice(0,100),{source:'manual',requireAcknowledgement:true})}catch{}
    return {id:result.conversationId,synced:result.synchronization?.status!=='failed'};
   }
   if(['plan','default'].includes(prompt.action)){
    const modes=await manager.sendRequest('collaborationMode/list',{});
    try{
     if(!modes.data.some(m=>m.mode===prompt.action))return {error:'unavailable'};
     await manager.updateThreadSettingsForNextTurn(id,{collaborationMode:{mode:prompt.action,settings:{model:prompt.model,reasoning_effort:prompt.effort,developer_instructions:null}}});
    }finally{modes?.[Symbol.dispose]?.()}
   }
   else if(prompt.action==='manageGoal'){
    const current=await manager.sendRequest('thread/goal/get',{threadId:id});
    try{
     if(!current.goal||current.goal.updatedAt!==prompt.updatedAt||current.goal.status!==prompt.status||
        current.goal.objective!==prompt.before)return {error:'stale'};
    }finally{current?.[Symbol.dispose]?.()}
    const patch=prompt.change==='edit'?{objective:prompt.objective}:{status:prompt.change};
    const result=await manager.sendRequest('thread/goal/set',{threadId:id,...patch,origin:'user'});
    try{
     if(!result.goal||Object.keys(patch).some(k=>result.goal[k]!==patch[k]))return {error:'unconfirmed'};
    }finally{result?.[Symbol.dispose]?.()}
   }
   else if(prompt.action==='goal'){
    const current=await manager.sendRequest('thread/goal/get',{threadId:id});
    try{if(current?.goal&&!['complete','completed'].includes(current.goal.status))return {error:'existing-goal'}}
    finally{current?.[Symbol.dispose]?.()}
    await manager.setThreadGoal(id,{objective:prompt.objective,appendTranscriptItem:true});
   }
   else if(prompt.action==='compact')await manager.compactThread(id);
   else return {error:'unavailable'};
   return {ok:true}
  }finally{meta?.[Symbol.dispose]?.()}
 }
 if(prompt?.control){
  if(!meta?.historyAttached||meta.latestTurnId!==previous)return {ok:false};
  if(prompt.control==='rename')return {ok:await manager.setThreadTitle(id,prompt.title,{source:'manual',requireAcknowledgement:true})!==false};
  if(prompt.control==='stop')return {ok:await manager.interruptConversation(id,'user-stop',previous)!=null};
  return {ok:false}
 }
 if(prompt?.question){
  if(!meta?.historyAttached||meta.latestTurnId!==previous)return {error:'stale'};
  const h=await manager.getConversationHistoryMetadata(id);
  try{
   const r=h.requests?.find(r=>r.method==='item/tool/requestUserInput'&&r.params?.threadId===id&&r.params.turnId===previous);
   const request=r?JSON.parse(JSON.stringify({id:r.id,questions:r.params.questions})):null;
   if(prompt.question==='read')return {request};
   if(prompt.question==='tool'){
    if(!r||JSON.stringify(request)!==JSON.stringify(prompt.request)||request.questions.some(q=>q.isSecret))return {error:'stale'};
    const answers=Object.fromEntries(request.questions.map((q,i)=>[q.id,{answers:[prompt.answers[i]]}]));
    await manager.replyWithUserInputResponse(id,r.id,{answers});
    return {resolved:true};
   }
   if(h.requests?.length)return {error:'blocked'};
   const format=req('Grdb');
   const replies=prompt.rows.map((q,i)=>({questionItemId:format.A(prompt.source,i),question:q.title,answer:prompt.answers[i]}));
   const turn=await manager.sendFollowUpMessage(id,{prompt:format.F(replies),...live});
   return {resolved:!!turn,turn,sentText:format.F(replies)};
  }finally{h?.[Symbol.dispose]?.()}
 }
 if(prompt?.predict){
  const api=req('J3me').appServices.cumberbatch;
  if(!api||!ctx.scope.get(req('ppbW').S))return {reason:'off'};
  if(!meta?.historyAttached||meta.latestTurnId!==previous)return {reason:'inactive'};
  const target={hostId:'local',threadId:id,latestTurnId:previous};
  const auth=req('tIwb');
  try{
   let result=await api.readCachedUserMessagePrediction(target,{accountId:ctx.scope.get(auth.chatGptAuthenticatedAccountId$),userId:ctx.scope.get(auth.o)});
   if(result?.sourceTurnId!==previous)result=await api.requestUserMessagePrediction({...target,generationTrigger:'catch_up'});
   return {text:result?.sourceTurnId===previous?result.text:null};
  }catch{return {reason:'unavailable'}}
 }
 if(prompt?.queued){
  const h=await manager.getConversationHistoryMetadata(id);
  try{if(h?.requests?.length)return {error:'waiting'}}finally{h?.[Symbol.dispose]?.()}
 }
 if(prompt){
  if(!meta?.historyAttached||meta.latestTurnId!==previous)return {error:'target mismatch'};
  if(prompt.followUpOwner)prompt={...prompt,...live};
  const turn=await manager.sendFollowUpMessage(id,{prompt:prompt.text??prompt,inputItems:prompt.items,...(prompt.model?{model:prompt.model,reasoningEffort:prompt.reasoningEffort}:{}),serviceTier:prompt.serviceTier??null});
  return completed({turn});
 }
 return {found:!!meta,attached:meta?.historyAttached,last:meta?.latestTurnId,};
}
async function socket(){
 const pages=await (await fetch('http://127.0.0.1:9336/json/list',{redirect:'error',signal:AbortSignal.timeout(2500)})).json();
 const targets=pages.filter(t=>t.type==='page' && t.url.split(/[?#]/)[0]==='app://-/index.html');
 if(targets.length!==1||!/^ws:\/\/127\.0\.0\.1:9336\/devtools\/page\/[a-f0-9-]+$/i.test(targets[0].webSocketDebuggerUrl))throw Error('Unexpected page');
 const ws=new WebSocket(targets[0].webSocketDebuggerUrl);
 return ws;
}
export async function call(id,previous,prompt,review,connection,dispatch){
 const ws=connection??await socket();
 try{
  return await new Promise((ok,fail)=>{
   const timeout=prompt?.predict&&prompt.deadline?prompt.deadline-Date.now():
    prompt?.wav?65000:prompt?.followUpOwner||id?.create||id?.general?45000:Array.isArray(id)?2800:12000;
   if(timeout<=0)return fail(Error('Prediction deadline expired'));
   const timer=setTimeout(()=>fail(Error('Timeout, do not retry')),timeout);timer.unref();
   const send=()=>{try{
    const packet=JSON.stringify({id:1,method:'Runtime.evaluate',params:{expression:'('+inside.toString()+')('+[id,previous,prompt,review].map(v=>JSON.stringify(v??null)).join(',')+','+(id?.create||id?.general?firstTurnOptions.toString():prompt?.nativeTools?desktopTools.toString():prompt?.readFlags?readFlags.toString():prompt?.followUpOwner?selection.toString():prompt?.sidebar?readSidebar.toString():prompt?.prepareHistory?prepareHistory.toString():review?desktopReviews.toString():prompt?.mirrorDraft?reflectDraft.toString():'null')+')',returnByValue:true,awaitPromise:true,silent:true}});
    dispatch?.();
    ws.send(packet);
   }catch(error){fail(error)}};
   if(ws.readyState===1)send();else ws.onopen=send;
   ws.onerror=()=>fail(Error('Connection failed'));
   ws.onmessage=e=>{const m=JSON.parse(e.data);if(m.id!==1)return;
    const value=m.result?.result?.value;
    if(m.result?.exceptionDetails||!value)fail(Error(m.result?.exceptionDetails?.exception?.description?.split('\n')[0]?.slice(0,120)||'No result'));
    else ok(value);
   };
  });
 }finally{if(!connection)ws.close()}
}





export async function follow(id,turn,write,active,isQuestion){
 const ws=await socket();
 try{
  let prev='',heartbeat=0,previousRaw='',hidden=false;
  const until=Date.now()+22000;
  while(active()&&Date.now()<until){
   const {text:raw='',end}=await call(id,turn,{stream:true},null,ws);
   const candidate=assistantText(raw,!end);
   // The desktop response drops the question metadata. Never stream its fallback Markdown.
   if(candidate!==previousRaw||end||Date.now()>heartbeat){
    hidden=!!candidate&&isQuestion?.(candidate);
    previousRaw=candidate;
   }
   const text=hidden?'':candidate;
   if(!active())return;
   if(text!==prev||end||Date.now()>heartbeat){
    const append=text.startsWith(prev);
    if(!write({turn,end,append,text:append?text.slice(prev.length):text}))return;
    heartbeat=Date.now()+1800;
    prev=text;
   }
   if(end)return;
   await new Promise(resolve=>setTimeout(resolve,text?230:450));
  }
 }finally{ws.close()}
}
