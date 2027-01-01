import {test} from 'node:test';
import assert from 'node:assert/strict';
import {DatabaseSync} from 'node:sqlite';
import {mkdtempSync,realpathSync,rmSync} from 'node:fs';
import {tmpdir} from 'node:os';
import {join} from 'node:path';
import {binding,createDispatch} from '../desktop/steward/dispatch.mjs';
import {firstTurnOptions} from '../desktop/first-turn.mjs';

function fixture(t){
 const db=new DatabaseSync(':memory:');
 t.after(()=>db.close());
 return {db,root:'root',project:'project',origin:'developer',turn:'round'};
}

test('only a new CLS coordinator receives Luna low standard and a review owner',async t=>{
 const args=fixture(t);
 const manual={text:'manual',items:[],model:'gpt-6.3-astra',reasoningEffort:'high',serviceTier:'priority'};
 const original=firstTurnOptions({roots:['root'],create:'project'},manual);
 const result=await createDispatch({...args,create:async(id,previous,prompt)=>{
  assert.equal(previous,null);
  const opt=firstTurnOptions(id,prompt);
  assert.equal(opt.workspaceKind,'project');
  assert.deepEqual(opt.projectAssignment,{projectKind:'local',projectId:'project'});
  assert.equal(opt.cwd,'root');
  assert.equal(opt.model,'gpt-6-luna');
  assert.equal(opt.reasoningEffort,'low');
  assert.equal(opt.collaborationMode.settings.reasoning_effort,'low');
  assert.equal(opt.serviceTier,null);
  assert.equal(opt.requireServiceTier,true);
  assert.match(prompt.text,/REVIEW_REQUIRED.*原开发会话/);
  return {id:'child',status:'accepted'};
 }});
 assert.equal(result.reviewOwner,'developer');
 assert.equal(result.threadId,'child');
 assert.deepEqual(firstTurnOptions({roots:['root'],create:'project'},manual),original);
 assert.equal(original.serviceTier,'priority');
 assert.equal(original.model,'gpt-6.3-astra');
 assert.equal(original.reasoningEffort,'high');
 const again=await createDispatch({...args,create:assert.fail});
 assert.equal(again.threadId,'child');
 await assert.rejects(createDispatch({...args,origin:'child',create:assert.fail}),/禁止/);
});

test('concurrent calls and lost receipts never resend or fall back to another model',async t=>{
 const args=fixture(t);
 let calls=0;
 args.create=async()=>{calls++;throw Error('timeout')};
 const results=await Promise.allSettled([createDispatch(args),createDispatch(args)]);
 assert.equal(results[0].status,'rejected');
 assert.equal(results[1].value.status,'unconfirmed');
 assert.equal((await createDispatch(args)).status,'unconfirmed');
 await assert.rejects(createDispatch({...args,project:''}),/缺少/);
 assert.equal(calls,1);
});

test('a current account and explicit project assignment are required, cwd alone is insufficient',t=>{
 const root=realpathSync.native(mkdtempSync(join(tmpdir(),'cls-dispatch-')));
 const state=new DatabaseSync(join(root,'state_5.sqlite'));
 state.exec('CREATE TABLE threads(id,source,archived,creator_account_id,creator_user_id,cwd,project_id)');
 state.prepare("INSERT INTO threads VALUES('origin','vscode',0,'a','u',?,NULL)").run(root);
 state.close();
 const prefs=new DatabaseSync(join(root,'.codex-global-state.sqlite'));
 t.after(()=>{prefs.close();rmSync(root,{recursive:true,force:true})});
 prefs.exec('CREATE TABLE settings(key PRIMARY KEY,value)');
 const set=(key,value)=>prefs.prepare('INSERT OR REPLACE INTO settings VALUES(?,?)').run(key,JSON.stringify(value));
 const check=()=>binding(root,root,'origin',{account:'a',user:'u'});
 set('local-projects',{p:{id:'p',rootPaths:[root]}});
 assert.throws(check,/绑定/);
 set('thread-project-assignments',{origin:{projectKind:'local',projectId:'p'}});
 assert.equal(check(),'p');
 assert.throws(()=>binding(root,root,'origin',{account:'other',user:'u'}),/不匹配/);
 set('projectless-thread-ids',['origin']);
 assert.throws(check,/本地项目/);
});
