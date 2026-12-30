import test from 'node:test';
import assert from 'node:assert/strict';
import {collect,forecast,draft,continuity} from '../desktop/continuity.mjs';
import {DatabaseSync} from 'node:sqlite';

test('recent comparable work discounts cached input and includes cold start',()=>{
 const s={model:'gpt-6.3-astra',used:120000,base:19000,batch:Array(10).fill({input:120000,cached:119000,output:110})};
 assert.deepEqual(forecast(s),{fresh:20000,requests:10,saving:41});
 assert.equal(forecast({...s,model:'other'}).saving,undefined);
 assert.equal(forecast({...s,batch:s.batch.slice(0,3)}).saving,undefined);
 assert.ok(forecast({...s,used:30000}).saving<0);
 assert.equal(forecast({...s,batch:Array(5).fill({input:2000})}).saving,undefined);
});
test('count compactions and reset samples without double counting synthetic usage',()=>{
 const s={round:0,compactions:0,batch:[]};
 const sample=input_tokens=>collect(s,{type:'event_msg',payload:{type:'token_count',info:{last_token_usage:{input_tokens,total_tokens:input_tokens+100}}}});
 for(let i=0;i<8;i++){collect(s,{type:'event_msg',payload:{type:'task_started'}});sample(21000+i)}
 assert.equal(s.batch.length,5);
 collect(s,{type:'compacted'});sample(0);sample(45000);
 assert.deepEqual([s.base,s.used,s.batch.length,s.compactions],[21000,45100,1,1]);
});
test('local handoff omits sensitive snippets and keeps recent user and final answer paired',async()=>{
 const d=new DatabaseSync(':memory:');
 try{
  d.exec('CREATE TABLE thread_turns(thread_id,turn_id,final_agent_item_id); CREATE TABLE thread_items(thread_id,turn_id,item_id,item_type,item_json,rollout_ordinal);');
  d.exec("INSERT INTO thread_turns VALUES ('a',1,'final'),('b',1,'final')");
  const put=d.prepare('INSERT INTO thread_items VALUES (?,1,?,?,?,?)');
  for(const id of ['a','b']){
   put.run(id,'q','userMessage',JSON.stringify({content:[{type:'text',text:'question-'+id}]}),1);
   put.run(id,'final','agentMessage',JSON.stringify({text:'answer-'+id}),2);
  }
  const db=(name,fn)=>fn(d);
  assert.deepEqual(await continuity(db,'a',false),{turns:1});
  const data=await continuity(db,'a',true);
  assert.match(data.draft,/question-a[\s\S]*answer-a/);
  assert.doesNotMatch(data.draft,/question-b|answer-b/);
  assert.doesNotMatch(draft([{question:JSON.stringify({content:[{type:'text',text:'配对码 123456'}]})}]),/123456/);
 }finally{d.close()}
});
test('large batches capped, model switches reset, out of range rates suppressed',()=>{
 const s={round:1,compactions:0,batch:[]};
 const context=model=>collect(s,{type:'turn_context',payload:{model}});
 context('gpt-6.3-astra');
 for(let i=0;i<80;i++)collect(s,{type:'event_msg',payload:{type:'token_count',info:{
  last_token_usage:{input_tokens:20000+i*2000,cached_input_tokens:18000+i*2000,output_tokens:100,total_tokens:20100+i*2000}}}});
 assert.equal(forecast(s).requests,64);
 s.batch[0].input=272001;
 assert.equal(forecast(s).saving,undefined);
 context('other');
 assert.deepEqual(s.batch,[]);
 assert.equal(forecast(s).saving,undefined);
});
test('draft bounds recent pairs, skips internal messages and excludes memory metadata',()=>{
 const make=text=>({question:JSON.stringify({content:[{type:'text',text}]}),answer:JSON.stringify({text:'result<oai-mem-citation>internal'})});
 const value=draft([make('<send_user_message_question_reply>'),make('latest'),make('previous'),make('oldest')]);
 assert.ok(value.indexOf('previous')>=0&&value.indexOf('previous')<value.indexOf('latest'));
 assert.doesNotMatch(value,/oldest|internal|send_user_message/);
 assert.ok(draft([make('X'.repeat(50000))]).length<300);
});
