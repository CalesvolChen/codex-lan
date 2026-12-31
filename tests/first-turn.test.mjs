import {test} from 'node:test';
import assert from 'node:assert/strict';
import {DatabaseSync} from 'node:sqlite';
import {firstSelection,firstTurnChecks,mismatch} from '../desktop/first-turn.mjs';

test('partial selections cannot silently fall back',()=>{
 for(const bad of [{effort:'low'},{fast:true},{fast:'false'},{model:'bad'}])assert.throws(()=>firstSelection(bad));
});

test('first turn checks survive recovery and only annotate confirmed differences',()=>{
 const db=new DatabaseSync(':memory:');
 db.exec(`CREATE TABLE sent(id TEXT,result TEXT);CREATE TABLE delivery_owner(request TEXT,creating INTEGER);
 CREATE TABLE thread_items(thread_id TEXT,turn_id TEXT,rollout_ordinal INTEGER,item_type TEXT);
 INSERT INTO thread_items VALUES('c','t',1,'userMessage'),('c','t',2,'userMessage');
 INSERT INTO delivery_owner VALUES('r',1);
 INSERT INTO sent VALUES('r',NULL)`);
 const checks=firstTurnChecks(db);
 checks.prepare('r',{model:'a',reasoningEffort:'low',serviceTier:'priority'});
 db.prepare('UPDATE sent SET result=?').run(JSON.stringify({id:'c',turn:'t'}));
 checks.delivered('r');
 for(const check of [checks,firstTurnChecks(db)]){
  const read=(pos,turnId,actual)=>check.label(db,'c',{pos,turnId},actual,{sender:'device'}).sender;
  const actual={model:'b',effort:'medium',fast:false};
  assert.match(read(1,'t',actual),/低→中.*快速→标准.*a→b.*device/);
  assert.equal(read(2,'t',actual),'device');
  assert.equal(read(1,'next',actual),'device');
  assert.equal(read(1,'t',{model:'a',effort:'low',fast:null}),'device');
 }
 assert.equal(mismatch({effort:'low'},{effort:'medium',fast:true}),'⚠ 首轮不符 · 强度 低→中');
 assert.equal(mismatch({model:'a',fast:false},null),'');
 db.close();
});
