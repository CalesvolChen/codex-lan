import test from 'node:test';
import assert from 'node:assert/strict';
import {describe,resolveReview,desktopReviews} from '../desktop/reviews.mjs';
import {firstTurnOptions} from '../desktop/first-turn.mjs';
import {desktopTools,children} from '../desktop/native-tools.mjs';
import {DatabaseSync} from 'node:sqlite';
import {guestAllowed} from '../desktop/access.mjs';

const schema={type:'object',properties:{title:{type:'string',minLength:2},quantity:{type:'integer',minimum:1},style:{type:'string',enum:['a','b']},notify:{type:'boolean'}},required:['title','quantity','notify']};
const req={id:1,method:'mcpServer/elicitation/request',params:{mode:'form',serverName:'demo',message:'Choose settings',requestedSchema:schema,threadId:'t',turnId:'one'}};
test('typed MCP form requires an explicit validated submission against the live request',async()=>{
 const pending=[req],sent=[];
 const manager={getConversationHistoryMetadata:async()=>({requests:pending}),replyWithMcpServerElicitationResponse:async(t,id,r)=>{sent.push(r);pending.pop()}};
 const call=(id,turn,prompt,decision)=>desktopReviews(manager,id,decision.snapshot?decision:null);
 const card=describe((await call('t',null,null,{})).pending[0]);
 assert.equal(card.form.length,4);assert.equal(card.allow,false);
 const send=(choice,values,ok=true)=>resolveReview(call,'t','one',card.key,choice,()=>ok,values);
 const good={title:'test',quantity:1,style:'b',notify:false};
 assert.equal(await send('accept',good),403);
 assert.equal(await send('submit',good,false),403);
 for(const values of [{},null,{...good,quantity:1.2},{...good,title:'x'},{...good,notify:'yes'},{...good,extra:1},{...good,style:'c'}])
  assert.equal(await send('submit',values),400);
 assert.equal(sent.length,0);
 assert.equal(await send('submit',good),200);
 assert.deepEqual(sent[0],{action:'accept',content:good,_meta:null});
 assert.equal(await send('submit',good),409);
});
test('secret, special and unsupported forms stay desktop-only',()=>{
 for(const patch of [{message:'Enter password'},{mode:'url'},{serverName:'password_manager'},{_meta:{'openai/confirmation':true}},
  {requestedSchema:{type:'object',properties:{otp:{type:'string'}}}},{requestedSchema:{...schema,oneOf:[]}}]){
  const r=describe({...req,canReply:true,params:{...req.params,...patch}});
  assert.equal(r.allow,false);assert.equal(r.form,undefined);
 }
});
test('plan is per creation, without changes to model or native permissions',()=>{
 const target={roots:['project'],create:'id'},opts={model:'example',reasoningEffort:'low'};
 const a=firstTurnOptions(target,opts),b=firstTurnOptions(target,{...opts,plan:true});
 assert.equal(a.collaborationMode.mode,'default');assert.equal(b.collaborationMode.mode,'plan');
 assert.deepEqual(a.collaborationMode.settings,b.collaborationMode.settings);
 assert.equal(b.useAppServerPermissionDefault,true);
 assert.equal(guestAllowed('/native',1,{}),false);
});
test('only current local thread timers, explicit resume and no stale edits',async()=>{
 const render=Function('return ('+desktopTools.toString()+')')();
 const items=[{id:'other',kind:'heartbeat',targetThreadId:'other',status:'ACTIVE'}];
 const api={list:async()=>({items}),create:async x=>{const item={...x,id:'a',updatedAt:2};items.push(item);return {item}},
  update:async item=>({item})};
 const run=(op,p={},ok=true)=>render(null,{localAutomations:api},'t',{op,...p},()=>ok);
 assert.deepEqual((await run('timers')).rows,[]);
 assert.ok((await run('timerCreate',{name:'test',text:'demo',hours:6})).ok);
 assert.equal(items[1].status,'PAUSED');assert.equal(items[1].targetThreadId,'t');
 assert.equal((await run('timerResume',{key:'a',updatedAt:1})).error,'stale');
 assert.equal((await run('timerResume',{key:'a',updatedAt:2},false)).error,'unavailable');
 assert.ok((await run('timerResume',{key:'a',updatedAt:2})).ok);
});
test('plugin toggles bind to a unique native entry, omit private paths and verify the result',async()=>{
 const v={name:'example',id:'example@market',version:'1',installed:true,enabled:false,installPolicy:'AVAILABLE',availability:'AVAILABLE'};
 const manager={async sendRequest(method,args){
  if(method==='plugin/list')return {marketplaces:[{path:'private',plugins:[v]}]};
  assert.equal(method,'config/batchWrite');assert.equal(args.edits[0].keyPath,'plugins.example@market.enabled');
  v.enabled=args.edits[0].value;
 }};
 const run=(op,key)=>desktopTools(manager,{},'t',{op,key,version:'1',enabled:true},()=>true);
 assert.equal((await run('plugins')).rows[0].path,undefined);
 assert.ok((await run('pluginToggle','other')).error);
 assert.ok((await run('pluginToggle',v.id)).ok);
});
test('installation respects desktop policy, interstitials and a fresh account check',async()=>{
 const v={id:'demo@local',name:'demo',source:{type:'local'},availability:'AVAILABLE',installPolicy:'AVAILABLE',authPolicy:'ON_USE'};
 let writes=0;
 const manager={async sendRequest(method,args){
  if(method==='plugin/list')return {marketplaces:[{name:'local',path:'store',plugins:[v]}]};
  assert.equal(method,'plugin/install');
  assert.deepEqual(args,{marketplacePath:'store',pluginName:'demo'});
  writes++;v.installed=true;
 }};
 const run=(auth=()=>true)=>desktopTools(manager,{},'t',{op:'pluginInstall',key:v.id,version:''},auth);
 for(const [field,value] of Object.entries({mustShowInstallationInterstitial:true,disabledReason:'policy',authPolicy:'ON_INSTALL',installPolicy:'NOT_AVAILABLE'})){
  const before=v[field];v[field]=value;assert.ok((await run()).error);v[field]=before;
 }
 let authorized=true;
 assert.ok((await run(()=>{const ok=authorized;authorized=false;return ok})).error);
 assert.equal(writes,0);assert.ok((await run()).ok);assert.equal(writes,1);
});
test('children expose only direct, same-project, same-account agent output',()=>{
 const d=new DatabaseSync(':memory:');
 try{
  d.exec(`CREATE TABLE threads(id,cwd,project_id,creator_account_id,creator_user_id,agent_nickname,agent_role,updated_at);
   CREATE TABLE thread_spawn_edges(parent_thread_id,child_thread_id,status);
   CREATE TABLE thread_turns(thread_id,turn_id,status,rollout_ordinal);
   CREATE TABLE thread_items(thread_id,turn_id,item_type,item_json,rollout_ordinal);
   INSERT INTO threads VALUES ('p','dir',1,'a','u',null,null,0),('x','dir',1,'a','u','test','worker',1),
    ('y','dir',2,'a','u','other','worker',2),('z','dir',1,'b','u','other','worker',3);
   INSERT INTO thread_spawn_edges VALUES ('p','x','active'),('p','y','active'),('p','z','active');
   INSERT INTO thread_turns VALUES ('x','t','completed',1);
   INSERT INTO thread_items VALUES ('x','t','agentMessage','{"text":"ok"}',1),('x','t','reasoning','{"text":"hidden"}',2);`);
  assert.deepEqual(children((_,fn)=>fn(d),{id:'p'},{account:'a',user:'u'}).rows,
   [{name:'test',role:'worker',status:'completed',text:'ok'}]);
 }finally{d.close()}
});
