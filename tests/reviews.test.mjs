import test from 'node:test';
import assert from 'node:assert/strict';
import {desktopReviews,describe,resolveReview} from '../desktop/reviews.mjs';

// Match bridge.mjs: no imports or closed-over helpers in the renderer.
const render=Function('return ('+desktopReviews.toString()+')')();
const method='mcpServer/elicitation/request';
function fixture(overrides={}){
 const params={threadId:'thread',turnId:'turn',mode:'form',serverName:'codex_app',
  message:'Move conversation?',requestedSchema:{type:'object',properties:{}},
  _meta:{codex_approval_kind:'mcp_tool_call',connector_id:'codex_app',
   tool_name:'move_thread_to_project',tool_params:{project:'demo'},persist:true},...overrides};
 const requests=[{id:0,params,method}],sent=[];
 const manager={
  getConversationHistoryMetadata:()=>({requests}),
  replyWithMcpServerElicitationResponse(...args){sent.push(args);requests.shift()}
 };
 const call=(id,_turn,_prompt,decision)=>render(manager,id,decision.snapshot?decision:null);
 const read=async()=> (await render(manager,'thread')).pending.map(describe);
 const submit=(card,choice='accept',authorized=true)=>resolveReview(call,'thread',card.turn,card.key,choice,()=>authorized);
 return {requests,manager,sent,read,submit,params};
}

for(const choice of ['accept','decline'])test('MCP '+choice+' only once, without persistence',async()=>{
 const f=fixture(),[card]=await f.read();
 assert.ok(card.allow&&card.deny);
 assert.match(card.parts[0].value,/codex_app.*move_thread_to_project/);
 assert.match(JSON.stringify(card.parts),/demo/);
 assert.equal(await f.submit(card,choice),200);
 assert.deepEqual(f.sent,[['thread',0,{action:choice,content:choice==='accept'?{}:null,_meta:null}]]);
 assert.equal(await f.submit(card),409);
});
test('Standalone boolean confirmation binds request with no turn',async()=>{
 const f=fixture({turnId:null,_meta:null,requestedSchema:{type:'object',properties:{approved:{type:'boolean'}},required:['approved']}}),[card]=await f.read();
 assert.equal(card.turn,'');
 assert.equal(await f.submit(card),200);
 assert.deepEqual(f.sent[0][2].content,{approved:true});
});
test('Changed request, revoked device, wrong turn and unsolicited decisions fail closed',async()=>{
 const f=fixture(),[card]=await f.read();
 assert.equal(await f.submit(card,'accept',false),403);
 assert.equal(await f.submit(card,'acceptForSession'),403);
 assert.equal(await f.submit({...card,turn:'other'}),409);
 f.params._meta.tool_params.project='changed';
 assert.equal(await f.submit(card),409);
 const {pending}=await render(f.manager,'thread');
 f.params.message='changed';
 assert.equal((await render(f.manager,'thread',{snapshot:JSON.stringify(pending[0]),choice:'accept'})).error,'stale');
 assert.deepEqual(f.sent,[]);
});
test('Dedicated credentials, forms and malformed input never get a blind approval',async()=>{
 for(const patch of [
  {mode:'url',url:'PRIVATE'},{mode:'openai/userVerification',challenge:'PRIVATE'},
  {mode:'openai/form'},{_meta:{codex_approval_kind:'browser_auth',account_username:'PRIVATE'}},
  {_meta:{codex_approval_kind:'browser_email_otp'}},{_meta:{codex_approval_kind:'tool_suggestion'}},
  {_meta:{codex_approval_kind:'mcp_tool_call'}},{_meta:{tool_params:{access_token:'PRIVATE'}}},
  {requestedSchema:{type:'object',properties:{value:{type:'string'}}}},
  {message:'x'.repeat(65000)},{message:'\u202ePRIVATE'},{requestedSchema:null}
 ]){
  const f=fixture(patch),[card]=await f.read();
  assert.ok(!card.allow&&card.parts[0].value);
  assert.doesNotMatch(JSON.stringify(card),/PRIVATE/);
  assert.equal(await f.submit(card),403);
  assert.deepEqual(f.sent,[]);
 }
});
test('Missing interface, completed requests, unrelated questions and foreign threads',async()=>{
 const f=fixture();
 delete f.manager.replyWithMcpServerElicitationResponse;
 const [card]=await f.read();
 assert.ok(!card.allow&&!card.deny);
 f.requests[0].completed=true;
 f.requests.push({id:1,method,params:{...f.params,threadId:'other'}},
  {id:2,method:'item/tool/requestUserInput',params:f.params});
 assert.deepEqual(await f.read(),[]);
});
test('Existing command, file and permission approvals retain typed responses',async()=>{
 for(const [kind,fn,params] of [
  ['commandExecution','replyWithCommandExecutionApprovalDecision',{command:'echo test'}],
  ['fileChange','replyWithFileChangeApprovalDecision',{changes:[{path:'demo'}]}],
  ['permissions','replyWithPermissionsRequestApprovalResponse',{permissions:{network:{enabled:true}}}]
 ]){
  const f=fixture(params);
  f.requests[0].method='item/'+kind+'/requestApproval';
  f.manager[fn]=f.manager.replyWithMcpServerElicitationResponse;
  const [card]=await f.read();
  assert.equal(await f.submit(card),200);
  assert.deepEqual(f.sent[0][2],kind==='permissions'?{permissions:params.permissions,scope:'turn'}:'accept');
 }
});
test('MCP pending work overrides input flag only for outstanding requests',async()=>{
 const {call}=await import('../desktop/bridge.mjs');
 const f=fixture();
 const app={...f.manager,getWorkInProgress:()=>[{conversationId:'thread',kind:'pending-request'}],
  getThreadListSummary:()=>({threadRuntimeStatus:{type:'active',activeFlags:['waitingOnUserInput']}})};
 const socket={readyState:1,send(packet){
  const {params}=JSON.parse(packet);
  const evaluate=Function('document','load','return '+params.expression.replace('import(entry.src)','load()'));
  const load=()=>({__webpack_require__:()=>({l:()=>({getManagerForHost:()=>app})})});
  evaluate({scripts:[{src:'app://-/assets/348410.abc.js'}]},load).then(value=>
   this.onmessage({data:JSON.stringify({id:1,result:{result:{value}}})}));
 }};
 const flags=async()=> (await call(['thread'],null,null,null,socket)).states.thread.flags;
 assert.deepEqual(await flags(),['waitingOnApproval']);
 f.requests[0].completed=true;
 assert.deepEqual(await flags(),['waitingOnUserInput']);
});
test('Session directory grants and unavailable decisions cannot become one-time approval',async()=>{
 const f=fixture({grantRoot:'demo',changes:[{path:'demo/file'}]});
 f.requests[0].method='item/fileChange/requestApproval';
 assert.equal((await f.read())[0].allow,false);
 f.requests[0].method='item/commandExecution/requestApproval';
 f.params.command='echo ok';
 f.params.availableDecisions=['decline','acceptForSession'];
 assert.equal((await f.read())[0].allow,false);
});

test('explicit session choice is revalidated and forwarded without widening one-time approvals',async()=>{
 const f=fixture({command:'echo hello',availableDecisions:['accept','decline']});
 f.requests[0].method='item/commandExecution/requestApproval';
 f.manager.replyWithCommandExecutionApprovalDecision=(...args)=>{f.sent.push(args);f.requests.shift()};
 const [old]=await f.read();
 assert.equal(await f.submit(old,'acceptForSession'),403);
 f.params.availableDecisions.push('acceptForSession');
 const [card]=await f.read();
 assert.equal(card.session,true);
 assert.equal(await f.submit(old,'acceptForSession'),409);
 assert.equal(await f.submit(card,'acceptForSession',false),403);
 assert.equal(await f.submit(card,'acceptForSession'),200);
 assert.deepEqual(f.sent,[['thread',0,'acceptForSession']]);
});
