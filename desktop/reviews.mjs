import {createHash} from 'node:crypto';

// Runs in the desktop page. Only the local manager's typed approval methods are used.
export async function desktopReviews(manager,id,decision){
 const mcp='mcpServer/elicitation/request';
 const types=['item/commandExecution/requestApproval','item/fileChange/requestApproval','item/permissions/requestApproval',mcp];
 const read=async()=>{
  const meta=await manager.getConversationHistoryMetadata(id);
  try{
   const out=[];
   for(const r of meta?.requests||[]){
    if(!types.includes(r.method)||r.id==null||r.completed)continue;
    const p=r.params;
    if(!p||p.threadId!==id||(!p.turnId&&r.method!==mcp))continue;
    if(r.method===mcp){
     // Keep the original request intact for the second snapshot comparison.
     out.push(JSON.parse(JSON.stringify({id:r.id,method:mcp,params:p,
      canReply:typeof manager.replyWithMcpServerElicitationResponse==='function'})));
     continue;
    }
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
 if(!selected||!['accept','decline','acceptForSession'].includes(decision.choice))return {error:'stale'};
 const {method,params,id:rid}=selected;
 if(decision.choice==='acceptForSession'&&(![types[0],types[1]].includes(method)||
    !Array.isArray(params.availableDecisions)||!params.availableDecisions.includes(decision.choice)))return {error:'unsupported'};
 if(method===types[0])await manager.replyWithCommandExecutionApprovalDecision(id,rid,decision.choice);
 else if(method===types[1])await manager.replyWithFileChangeApprovalDecision(id,rid,decision.choice);
 else if(method===types[2])await manager.replyWithPermissionsRequestApprovalResponse(id,rid,{
    permissions:decision.choice==='accept'?params.permissions:{},scope:'turn'
 });
 else if(method===mcp&&selected.canReply){
  const action=decision.choice;
  const content=action==='decline'?null:
   decision.content??(params.requestedSchema?.properties?.approved?.type==='boolean'?{approved:true}:{});
  await manager.replyWithMcpServerElicitationResponse(id,rid,{action,content,_meta:null});
 }else return {error:'unsupported'};
 for(let i=0;i<6;i++){
  if(!(await read()).some(r=>r.id===rid&&r.method===method))return {resolved:true};
  await new Promise(resolve=>setTimeout(resolve,150));
 }
 return {error:'unconfirmed'};
}

// Only render ordinary typed input. Never infer consent from defaults.
export function formFields(schema){
 if(schema?.type!=='object'||!schema.properties||typeof schema.properties!=='object'||Array.isArray(schema.properties))return;
 const pairs=Object.entries(schema.properties),required=schema.required??[];
 if(!pairs.length||pairs.length>32||!Array.isArray(required)||required.some(k=>typeof k!=='string'||!Object.hasOwn(schema.properties,k)))return;
 if(Object.keys(schema).some(k=>!['type','properties','required','title','description','additionalProperties','$schema'].includes(k)))return;
 const result=[];
 for(const [key,f] of pairs){
  if(!/^[\p{L}][\p{L}\d_.-]{0,79}$/u.test(key)||['constructor','prototype','approved'].includes(key)||
     !['string','boolean','integer','number'].includes(f?.type)||
     Object.keys(f).some(k=>!['type','title','description','minLength','maxLength','minimum','maximum','enum'].includes(k)))return;
  if(f.enum!==undefined&&(f.type!=='string'||!Array.isArray(f.enum)||!f.enum.length||f.enum.length>100||f.enum.some(v=>typeof v!=='string'||!v.trim())))return;
  if(['title','description'].some(k=>k in f&&typeof f[k]!=='string')||
     ['minimum','maximum'].some(k=>k in f&&!Number.isFinite(f[k]))||
     ['minLength','maxLength'].some(k=>k in f&&(!Number.isSafeInteger(f[k])||f[k]<0)))return;
  result.push({key,...f,required:required.includes(key)});
 }
 return result;
}
export function formAnswer(fields,values){
 if(!fields||!values||typeof values!=='object'||Array.isArray(values)||Object.keys(values).some(k=>!fields.some(f=>f.key===k)))return;
 const result={};
 for(const f of fields){
  if(!Object.hasOwn(values,f.key)){if(f.required)return;continue}
  const v=values[f.key];
  if(f.type==='string'){
   if(typeof v!=='string'||!v.trim()||v.length>12000||[...v].length<f.minLength||[...v].length>f.maxLength||f.enum&&!f.enum.includes(v))return;
  }else if(f.type==='boolean'){if(typeof v!=='boolean')return}
  else if(!Number.isFinite(v)||f.type==='integer'&&!Number.isSafeInteger(v)||v<f.minimum||v>f.maximum)return;
  result[f.key]=v;
 }
 return result;
}
function mcpDetails(r,add){
 const p=r.params,m=p._meta??{},kind=m.codex_approval_kind;
 const server=p.serverName,tool=m.tool_name||m.tool_title;
 const text=v=>typeof v==='string'&&v.trim().length>0;
 const record=v=>v!=null&&typeof v==='object'&&!Array.isArray(v);
 const fallback=reason=>{
  add('请求原因',reason+'，请在电脑处理。');
  return {allow:false,deny:false};
 };
 if(!r.canReply)return fallback('当前电脑版本缺少 MCP 回复接口');
 if(p.mode==='openai/userVerification')return fallback('需要在电脑验证身份');
 if(p.mode==='url')return fallback('需要打开授权网页或连接账号');
 if(kind==='browser_auth'||kind==='browser_email_otp'||server==='password_manager')
  return fallback('需要浏览器凭据或验证码');
 if(kind==='tool_suggestion')return fallback('需要安装或启用工具');
 if(p.mode!=='form'||m['openai/elicitation']||m['openai/confirmation'])
  return fallback('需要填写或确认专用表单');
 if(kind!=null&&kind!=='mcp_tool_call')return fallback('暂不支持此类 MCP 请求');
 const schema=p.requestedSchema,fields=schema?.properties,required=schema?.required??[];
 const keys=record(fields)?Object.keys(fields):null;
 const checkbox=keys?.length===1&&keys[0]==='approved'&&fields.approved?.type==='boolean';
 const simple=schema?.type==='object'&&Array.isArray(required)&&
  (keys?.length===0&&!required.length||checkbox&&required.every(k=>k==='approved'));
 const form=!simple&&kind==null?formFields(schema):null;
 if(!simple&&!form)return fallback('MCP 表单需要额外输入');
 if(form&&/password|passphrase|pin\b|credential|secret|token|cookie|authoriz|api.?key|private.?key|otp|verification|验证码|口令|密码|凭据|密钥|令牌|授权码/i.test(JSON.stringify([p.message,schema])))return fallback('需要在电脑填写敏感信息');
 if(!text(server)||!text(p.message)||!record(m)||
    kind==='mcp_tool_call'&&(!text(tool)||!record(m.tool_params)||
     m.codex_request_type!=null&&m.codex_request_type!=='approval_request'))
  return fallback('MCP 操作信息不完整');
 const details=[server,p.message,m,fields];
 if(/"(?:password|authorization|access[_-]?token|refresh[_-]?token|api[_-]?key|cookie|secret|private[_-]?key|token)"\s*:|Bearer\s+\S+/i.test(JSON.stringify(details)))
  return fallback('MCP 请求包含敏感字段');
 add('请求原因','MCP · '+server+(text(tool)?' / '+tool:'')+'\n'+p.message);
 add('连接器',m.connector_name||m.connector_id);
 if(m.tool_title&&m.tool_name)add('工具名称',m.tool_title);
 add('环境',p.environmentId);
 add('来源',m.origin);
 add('风险级别',m.riskLevel);
 add('操作摘要',m.confirmation_summary);
 add('工具参数',m.tool_params);
 add('参数说明',m.tool_params_display);
 if(checkbox)add('确认项',fields.approved);
 if(form)add('表单说明',schema.description);
 return {allow:true,deny:true,form};
}

function reviewTurn(r){
 // MCP requests can exist independently of a turn. The key still binds the
 // thread, request id, original null turn and every parameter.
 return r.params.turnId??'';
}

export function describe(r){
 const p=r.params;
 const kind=r.method==='mcpServer/elicitation/request'?'mcp':r.method.split('/')[1];
 const actions=p.availableDecisions;
 const allowed=d=>actions==null||(Array.isArray(actions)&&actions.includes(d));
 const parts=[];
 const add=(name,value)=>{if(value!=null&&value!=='')parts.push({name,value:typeof value==='string'?value:JSON.stringify(value,null,2)})};
 const mcp=kind==='mcp'?mcpDetails(r,add):null;
 if(!mcp){
  add('请求原因',p.grantRoot?'请求在本会话持续开放目录写入权限，请核对写入范围。':p.reason);
  if(p.grantRoot)add('申请说明',p.reason);
  add('工作目录',p.cwd);
  add('命令',p.command);
  add('网络目标',p.networkApprovalContext);
  add('额外权限',p.additionalPermissions);
  add('请求权限',p.permissions);
  add('写入范围',p.grantRoot);
  add('文件变更',r.changes);
  if(!p.command)add('操作',p.commandActions);
 }
 const text=JSON.stringify([parts,mcp?.form]);
 const complete=mcp?mcp.allow:kind==='commandExecution'?!!(p.command||p.networkApprovalContext):
  kind==='permissions'?!!Object.keys(p.permissions||{}).length:
  kind==='fileChange'&&!!Object.keys(r.changes||{}).length&&!p.grantRoot;
 const safe=text.length<=64000&&!/[\u202a-\u202e\u2066-\u2069\u200b\u200e\u200f]/u.test(text);
 const key=createHash('sha256').update(JSON.stringify(r)).digest('hex');
 return {key,kind,turn:reviewTurn(r),parts:safe?parts:[{name:'请求原因',value:'请求过长或包含隐藏字符，请在电脑核对。'}],
  session:safe&&Array.isArray(actions)&&allowed('acceptForSession')&&
   (kind==='commandExecution'&&complete||kind==='fileChange'&&(!!p.grantRoot||complete)),
  ...(safe&&mcp?.form&&allowed('accept')?{form:mcp.form}:{}),
  allow:!!complete&&safe&&!mcp?.form&&allowed('accept'),deny:(mcp?.deny??true)&&allowed('decline'),
  scope:kind==='permissions'?'仅本轮授予上述权限':'仅允许本次操作'};
}

export async function resolveReview(call,id,turn,key,choice,stillAuthorized,values){
 if(!['accept','decline','acceptForSession','submit'].includes(choice)||typeof key!=='string')return 400;
 const {pending}=await call(id,null,null,{});
 const req=pending?.find(r=>reviewTurn(r)===turn&&describe(r).key===key);
 if(!req)return 409;
 const details=describe(req);
 if(choice==='submit'){
  if(!stillAuthorized()||!details.form)return 403;
  const content=formAnswer(details.form,values);
  if(!content)return 400;
  const result=await call(id,null,null,{snapshot:JSON.stringify(req),choice:'accept',content});
  return result.resolved?200:result.error==='stale'?409:502;
 }
 if(!stillAuthorized()||!(choice==='acceptForSession'?details.session:choice==='accept'?details.allow:details.deny))return 403;
 const response=await call(id,null,null,{snapshot:JSON.stringify(req),choice});
 return response.resolved?200:response.error==='stale'?409:502;
}
