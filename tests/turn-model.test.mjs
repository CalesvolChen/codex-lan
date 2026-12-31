import {test} from 'node:test';
import assert from 'node:assert/strict';
import {turnLabel} from '../desktop/turn-model.mjs';
const event=(type,fields)=>({type:'event_msg',payload:{type,...fields}});
const start=event('task_started',{turn_id:'t'});
const config=(tier,model='gpt-x',effort='medium',thread='a')=>event('thread_settings_applied',{
 thread_id:thread,thread_settings:{model,reasoning_effort:effort,service_tier:tier}
});
const context={type:'turn_context',payload:{turn_id:'t',model:'gpt-x',effort:'medium'}};
const label=(lines,limit=lines.length-1)=>turnLabel(lines,1,'a','t',limit);
test('bind model and tier to turn start, including first-turn settings before user item',()=>{
 assert.deepEqual(label([config('priority'),start,context]),{model:'gpt-x',effort:'medium',fast:true});
 assert.equal(label([null,start,context,config('default')]).fast,false);
 assert.equal(label([config('default'),start,context,config('priority')],2).fast,false);
 assert.equal(label([config('priority'),start,context,event('user_message'),config('default')]).fast,true);
});
test('unknown or unrelated settings never mean standard speed',()=>{
 for(const item of [null,config('other'),config('priority','other'),config('default','gpt-x','high'),config('priority','gpt-x','medium','b')]){
  assert.equal(label([item,start,context]).fast,null);
 }
 assert.equal(label([null,start,context,{...context,payload:{...context.payload,service_tier:'priority'}}]).fast,true);
});
test('missing, malformed and different turn contexts never borrow the current choice',()=>{
 assert.equal(label([null,start,null]),null);
 assert.equal(label([null,start,{...context,payload:{...context.payload,turn_id:'x'}}]),null);
 assert.equal(label([null,start,start,context]),null);
 assert.equal(label([null,start,{...context,payload:{turn_id:'t',model:'bad\nname'}}]),null);
});

import {mkdtempSync,mkdirSync,writeFileSync,rmSync} from 'node:fs';
import {join} from 'node:path';
import {tmpdir} from 'node:os';
import {spawnSync} from 'node:child_process';
import {DatabaseSync} from 'node:sqlite';
test('page lookup reads byte offsets, skips oversized attachment, and keeps labels off assistant messages',t=>{
 const home=mkdtempSync(join(tmpdir(),'turn-label-'));
 t.after(()=>rmSync(home,{recursive:true,force:true}));
 const root=join(home,'.codex'),id='12345678-1111-2222-3333-0123456789ab';
 mkdirSync(join(root,'sessions'),{recursive:true});
 const file=join(root,'sessions',id+'.jsonl');
 const pre=JSON.stringify(config('priority','gpt-x','medium',id))+'\n';
 writeFileSync(file,pre+[start,context,{type:'response_item',image:'x'.repeat(650000)}].map(v=>JSON.stringify(v)+'\n').join(''));
 const state=new DatabaseSync(join(root,'state_5.sqlite'));
 state.exec('CREATE TABLE threads(id TEXT,rollout_path TEXT)');
 state.prepare('INSERT INTO threads VALUES(?,?)').run(id,file);state.close();
 const db=new DatabaseSync(join(root,'thread_history_1.sqlite'));
 db.exec('CREATE TABLE thread_turns(thread_id,turn_id,rollout_ordinal,rollout_byte_offset); CREATE TABLE thread_items(thread_id,turn_id,rollout_ordinal,item_type,created_at_ms)');
 db.prepare('INSERT INTO thread_turns VALUES(?,?,?,?)').run(id,'t',1,Buffer.byteLength(pre));
 for(const [pos,kind] of [[4,'userMessage'],[5,'agentMessage'],[6,'userMessage']])
  db.prepare('INSERT INTO thread_items VALUES(?,?,?,?,?)').run(id,'t',pos,kind,pos);
 db.close();
 const child=spawnSync(process.execPath,['--input-type=module','-e',`
  import {turnFlow} from '${new URL('../desktop/turn-flow.mjs',import.meta.url).href}';
  import {DatabaseSync} from 'node:sqlite';
  import {join} from 'node:path';
  import {homedir} from 'node:os';
  const db=new DatabaseSync(join(homedir(),'.codex/thread_history_1.sqlite'),{readOnly:true});
  const read=pos=>turnFlow(db,'${id}',[{pos,turnId:'t'}]).get(pos)?.turnModel;
  console.log(JSON.stringify([read(4),read(5),read(6)]));
 `],{env:{...process.env,HOME:home,USERPROFILE:home},encoding:'utf8'});
 assert.equal(child.status,0,child.stderr);
 const expected={model:'gpt-x',effort:'medium',fast:true};
 assert.deepEqual(JSON.parse(child.stdout),[expected,null,expected]);
});
