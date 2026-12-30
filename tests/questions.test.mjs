import test from 'node:test';
import assert from 'node:assert/strict';
import {DatabaseSync} from 'node:sqlite';
import {question,validate} from '../desktop/answers.mjs';
import {withQuestion} from '../desktop/overview.mjs';

function history(t){
 const db=new DatabaseSync(':memory:');
 t.after(()=>db.close());
 db.exec(`CREATE TABLE thread_items(thread_id,turn_id,rollout_ordinal INTEGER PRIMARY KEY,item_type,item_json);
 CREATE TABLE thread_turns(thread_id,turn_id,final_agent_item_id);
 INSERT INTO thread_turns VALUES ('a','b','last');`);
 const meta={id:'a',turn:'b',status:'completed'};
 const add=(item,id='a',turn='b')=>{
  const m={type:'agentMessage',phase:'final_answer',text:'内容',...item};
  db.prepare('INSERT INTO thread_items VALUES(?,?,NULL,?,?)').run(id,turn,m.type,JSON.stringify(m));
 };
 return {meta,add,read:()=>question(db,meta),state:(s='idle')=>withQuestion(db,meta,s)};
}
const ask={id:'q',questions:[{title:'继续吗？',options:['是','否']}]};
test('提问自身是最终回复，进度和其他轮次不影响回答，交付后旧表单失效',t=>{
 const {add,read,state,meta}=history(t);
 assert.equal(state(),'idle');
 add({...ask,id:'last'});
 const body={turn:'b',key:read().key,answers:['是']};
 assert.equal(state(),'input');
 add({phase:'commentary'});
 add({type:'commandExecution'});
 add({text:' \n '});
 add({},'other');add({},'a','other');
 assert.equal(validate(read(),body),200);
 assert.equal(state('approval'),'approval');
 add({id:'delivery'});
 assert.equal(state(),'idle');
 assert.equal(validate(read(),body),409);
 meta.status='inProgress';
 assert.equal(read(),null);
 assert.equal(state('input'),'input');
 assert.equal(state('approval'),'approval');
});
test('无阶段的最终回复按轮次记录识别，新问题和用户答复依次生效',t=>{
 const {add,read,state}=history(t);
 add(ask);add({phase:null,id:'note'});
 assert.equal(state(),'input');
 add({phase:null,id:'last'});
 assert.equal(read(),null);
 add(ask);
 const old=read();
 add({...ask,id:'new'});
 assert.equal(read().source,'new');
 assert.equal(validate(read(),{turn:'b',key:old.key,answers:['否']}),409);
 add({type:'userMessage'});
 assert.equal(state(),'idle');
});
