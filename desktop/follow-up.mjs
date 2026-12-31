// Serialized into the desktop renderer. This phase is never allowed to send.
// A late resume after a transport timeout can only finish hydrating history.
export async function prepareHistory(manager,id,previous,cwd,authorized){
 if(!id||!previous||!authorized())return {blocked:'access'};
 let meta=await manager.getCachedConversationMetadata(id);
 if(!meta?.historyAttached){
  if(!authorized())return {blocked:'access'};
  const result=await manager.resumeConversation({
   conversationId:id,intent:'view',workspaceRoots:[cwd],
   model:null,reasoningEffort:null,collaborationMode:null,preserveServerConfiguration:true
  });
  if(result?.status!=='ready')return {blocked:'unavailable'};
  meta=await manager.getCachedConversationMetadata(id);
 }
 if(!authorized())return {blocked:'access'};
 if(!meta?.historyAttached)return {blocked:'unavailable'};
 if(meta.latestTurnId!==previous)return {blocked:'changed'};
 return {ready:true};
}

// A lost response after dispatch must remain pending, never retry it.
export async function guardedFollowUp({call,id,previous,owner,valid,prompt,beforeSend}){
 let prepared;
 try{
  prepared=await call(id,previous,{prepareHistory:owner});
 }catch{return {blocked:'connection'}}
 if(prepared?.ready!==true)return {blocked:prepared?.blocked||'unavailable'};
 if(!valid())return {blocked:'changed'};
 try{beforeSend?.()}catch{return {blocked:'unavailable'}}
 const sent=await call(id,previous,{...prompt,followUpOwner:owner});
 if(sent?.error==='target mismatch')return {blocked:'changed'};
 return sent;
}

// Only prepare history here. A timeout or a change of device, account or
// turn must never let a late resume perform the requested operation.
export async function historyGate({call,id,previous,owner,current,latest,status}){
 if(!current())return 403;
 if(!previous||!matches())return 409;
 function matches(){
  const row=latest();
  return row.turn===previous&&(!status||row.status===status);
 }
 let result;
 try{result=await call(id,previous,{prepareHistory:owner})}
 catch{return 412}
 if(!current()||result?.blocked==='access')return 403;
 if(!matches()||result?.blocked==='changed')return 409;
 return result?.ready===true?200:412;
}
