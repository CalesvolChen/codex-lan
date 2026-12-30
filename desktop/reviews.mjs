import {createHash} from 'node:crypto';

// Runs in the desktop page. Only the local manager's typed approval methods are used.
export async function desktopReviews(manager,id,decision){
 const types=['item/commandExecution/requestApproval','item/fileChange/requestApproval','item/permissions/requestApproval'];
 const read=async()=>{
  const meta=await manager.getConversationHistoryMetadata(id);
  try{
   const out=[];
   for(const r of meta?.requests||[]){
    if(!types.includes(r.method)||r.id==null)continue;
    const p=r.params;
    if(!p||p.threadId!==id||!p.turnId)continue;
    let changes=p.changes||null;
    if(r.method===types[1]&&!changes&&p.itemId){
     try{
      const turn=await manager.getTurn(id,p.turnId);
      try{changes=JSON.parse(JSON.stringify(turn?.items?.find(i=>i.id===p.itemId)?.changes??null))}
      finally{turn?.[Symbol.dispose]?.()}
     }catch{}
    }
    out.push(JSON.parse(JSON.stringify({id:r.id,method:r.method,params:p,changes})));
   }
   return out;
  }finally{meta?.[Symbol.dispose]?.()}
 };
 const pending=await read();
 if(!decision)return {pending};
 const selected=pending.find(r=>JSON.stringify(r)===decision.snapshot);
 if(!selected||!['accept','decline'].includes(decision.choice))return {error:'stale'};
 const {method,params,id:rid}=selected;
 if(method===types[0])await manager.replyWithCommandExecutionApprovalDecision(id,rid,decision.choice);
 else if(method===types[1])await manager.replyWithFileChangeApprovalDecision(id,rid,decision.choice);
 else if(method===types[2])await manager.replyWithPermissionsRequestApprovalResponse(id,rid,{
    permissions:decision.choice==='accept'?params.permissions:{},scope:'turn'
 });
 else return {error:'unsupported'};
 for(let i=0;i<6;i++){
  if(!(await read()).some(r=>r.id===rid&&r.method===method))return {resolved:true};
  await new Promise(resolve=>setTimeout(resolve,150));
 }
 return {error:'unconfirmed'};
}

export function describe(r){
 const p=r.params;
 const kind=r.method.split('/')[1];
 const actions=p.availableDecisions;
 const allowed=d=>actions==null||(Array.isArray(actions)&&actions.includes(d));
 const parts=[];
 const add=(name,value)=>{if(value!=null&&value!=='')parts.push({name,value:typeof value==='string'?value:JSON.stringify(value,null,2)})};
 add('请求原因',p.reason);
 add('工作目录',p.cwd);
 add('命令',p.command);
 add('网络目标',p.networkApprovalContext);
 add('额外权限',p.additionalPermissions);
 add('请求权限',p.permissions);
 add('写入范围',p.grantRoot);
 add('文件变更',r.changes);
 if(!p.command)add('操作',p.commandActions);
 const text=JSON.stringify(parts);
 const complete=kind==='commandExecution'?!!(p.command||p.networkApprovalContext):
  kind==='permissions'?!!Object.keys(p.permissions||{}).length:
  kind==='fileChange'&&!!Object.keys(r.changes||{}).length&&!p.grantRoot;
 const safe=text.length<=64000&&!/[\u202a-\u202e\u2066-\u2069\u200b\u200e\u200f]/u.test(text);
 const key=createHash('sha256').update(JSON.stringify(r)).digest('hex');
 return {key,kind,turn:p.turnId,parts:safe?parts:[],allow:!!complete&&safe&&allowed('accept'),deny:allowed('decline'),
  scope:kind==='permissions'?'仅本轮授予上述权限':'仅允许本次操作'};
}

export async function resolveReview(call,id,turn,key,choice,stillAuthorized){
 if(!['accept','decline'].includes(choice)||typeof key!=='string')return 400;
 const {pending}=await call(id,null,null,{});
 const req=pending?.find(r=>r.params.turnId===turn&&describe(r).key===key);
 if(!req)return 409;
 const details=describe(req);
 if(!stillAuthorized()||!(choice==='accept'?details.allow:details.deny))return 403;
 const response=await call(id,null,null,{snapshot:JSON.stringify(req),choice});
 return response.resolved?200:response.error==='stale'?409:502;
}
