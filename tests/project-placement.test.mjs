import test from 'node:test';
import assert from 'node:assert/strict';
import vm from 'node:vm';
import {call} from '../desktop/bridge.mjs';
import {groups} from '../desktop/overview.mjs';

for(const general of [false,true])test('first turn uses selected model, effort and speed with default permissions for '+(general?'ordinary':'project')+' conversations',async()=>{
 for(const fast of [true,false])for(const model of ['gpt-6.3-astra','other'])
 for(const reasoningEffort of ['minimal','low','medium','high','xhigh','max','ultra','persistent'])
  await checkCreate(general,{model,reasoningEffort,...(fast?{serviceTier:'priority'}:{})});
});

async function checkCreate(general,selection){
 const roots=general?['C:/sample/LAN/request']:['C:/sample/project','D:/extra'];
 const sent=[];
 const connection={readyState:1,send(packet){
  const {expression}=JSON.parse(packet).params;
  // Run the actual serialized bridge with a synthetic renderer and no desktop socket.
  const context={
   document:{scripts:[{type:'module',src:'app://-/assets/test.abc.js'}]},
   modules:{__webpack_require__:name=>{
    if(name==='qVVw')return {l:()=>({scope:{},getManagerForHost:()=>({})})};
    if(name==='yy1r')return {g:(scope,host,options)=>{
     sent.push({host,...options});
     return {conversationId:'created',firstTurn:{turnId:'first',status:'inProgress'}};
    }};
    throw Error(name);
   }}
  };
  vm.runInNewContext(expression.replace('import(entry.src)','modules'),context).then(value=>{
   this.onmessage({data:JSON.stringify({id:1,result:{result:{value}}})});
  },()=>this.onerror());
 }};
 const result=await call({general,create:general?null:'p',roots},null,{text:'fixture',items:[],...selection},null,connection);
 assert.equal(result.id,'created');
 assert.equal(sent.length,1);
 const [options]=sent;
 assert.equal(options.collaborationMode.mode,'default');
 assert.equal(options.collaborationMode.settings.model,selection.model);
 assert.equal(options.collaborationMode.settings.reasoning_effort,selection.reasoningEffort);
 assert.equal(options.serviceTier,selection.serviceTier??null);
 assert.equal(options.requireServiceTier,true);
 assert.equal(options.host,'local');
 assert.equal(options.cwd,roots[0]);
 assert.deepEqual([...options.workspaceRoots],roots);
 assert.equal(options.workspaceKind,general?'projectless':'project');
 assert.equal(options.projectAssignment?.projectId,general?undefined:'p');
 assert.equal(options.useAppServerPermissionDefault,true);
 for(const key of ['sandbox','sandboxPolicy','approvalPolicy','permissions'])assert.equal(key in options,false);
}

test('desktop assignment takes precedence over cwd and legacy project',()=>{
 const settings={'local-projects':{p:{id:'p',name:'Project'}},'thread-project-assignments':{t:{projectKind:'local',projectId:'p'}},'projectless-thread-ids':['g']};
 const group=groups((name,fn)=>fn({prepare:()=>({all:()=>[],get:key=>({value:JSON.stringify(settings[key])})})}),true);
 assert.equal(group({id:'t',cwd:'C:/sample/LAN/request'}).projectKey,'p');
 assert.equal(group({id:'g',project_id:'p',cwd:'C:/sample/project'}).projectKey,'none');
});
