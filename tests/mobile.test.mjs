import test from 'node:test';
import assert from 'node:assert/strict';
import {DatabaseSync} from 'node:sqlite';
import {alerts,coordination} from '../desktop/coordination.mjs';
import {assistantText,find} from '../desktop/workspace.mjs';
import {changeArchive} from '../desktop/archive.mjs';

const db=()=>new DatabaseSync(':memory:');
test('reading stays separate from drafts, stale devices cannot rewind it',()=>{
 const d=db();d.exec('CREATE TABLE queues(thread TEXT,doc TEXT)');
 const {reading,exchange}=coordination(d);
 exchange('t',{draft:'keep',rev:0,pos:11});
 assert.equal(reading('t',{rev:0,pos:25,fraction:400}).rev,1);
 assert.equal(reading('t',{rev:0,pos:7,fraction:0}).conflict,true);
 assert.equal(reading('t').fraction,400);
 assert.equal(reading('u').rev,0);
 assert.equal(reading('t',{rev:1,pos:0,fraction:1001}),null);
 assert.equal(reading('t',{rev:1,pos:-1,fraction:0}).rev,2);
 assert.equal(exchange('t',{}).rev,1);
 assert.equal(exchange('t',{}).pos,11);
});
test('primary wins concurrent claims, one fallback, separate reminders',async()=>{
 const d=db(),n=alerts(d,()=>Promise.resolve());
 n.preference('main',true);
 const event={id:'a',state:'turn|input'};
 const claim=(device,b=event)=>n.claim(device,b,()=>true);
 const results=await Promise.all(['pad','main','phone'].map(x=>claim(x)));
 assert.deepEqual(results.map(x=>x.show),[false,true,false]);
 assert.equal((await claim('pad',{...event,reminder:true})).show,true);
 assert.equal((await claim('phone',{...event,reminder:true})).show,false);
 assert.equal((await claim('pad',{...event,progressAt:123})).show,true);
 assert.equal((await n.claim('pad',{...event,id:'b'},()=>false)).show,true);
 assert.equal(alerts(d).preference('main').primary,true);
 assert.equal(n.preference('pad',false).configured,true);
 assert.equal(n.preference('main',false).configured,false);
});
function search(){
 const d=db();d.exec('CREATE TABLE thread_items(thread_id TEXT,rollout_ordinal INTEGER,created_at_ms INTEGER,item_type TEXT,item_json TEXT)');
 const insert=d.prepare('INSERT INTO thread_items VALUES(?,?,?,?,?)');
 function add(id,pos,m){insert.run(id,pos,pos*1000,m.type,JSON.stringify(m));}
 for(let i=1;i<=35;i++)add('t',i,{type:'userMessage',content:[{type:'text',text:'Question '+i}]});
 add('t',36,{type:'agentMessage',text:'~~~Question~~~'});
 add('t',37,{type:'userMessage',content:[{type:'image'}]});
 add('u',1,{type:'agentMessage',text:'Question'});
 return b=>find((_,f)=>f(d),[{id:'t',projectKey:'one'},{id:'u',projectKey:'two'}],b);
}
test('project, time, type and author filters combine',()=>{
 const query=search();
 const run=b=>query({query:'question',...b}).matches.map(x=>x.pos);
 assert.deepEqual(run({role:'assistant',project:'one',kind:'code',since:34000}),[36]);
 assert.deepEqual(run({role:'user',since:34000,kind:'text'}),[35,34]);
 assert.deepEqual(run({kind:'image',query:'图片'}),[37]);
 assert.deepEqual(run({project:'two'}),[1]);
});
test('directory only returns user entries, including image-only, without duplicate page boundary',()=>{
 const query=search(),b={id:'t',directory:true},page=query(b);
 const all=[...page.matches,...query({...b,...page.next}).matches];
 assert.equal(all.length,36);assert.equal(new Set(all.map(x=>x.pos)).size,36);
 assert.ok(all.every(x=>x.user&&x.id==='t'));
 assert.equal(all[0].pos,37);assert.equal(all.at(-1).pos,1);
});
test('batch archive keeps existing per-thread locks and queue checks',async()=>{
 for(const busy of ['running','queued','claimed']){
  const status=await changeArchive({id:'t'},{archived:true},{
   claimed:new Set(busy==='claimed'?['t']:[]),jobs:{action:()=>({items:busy==='queued'?[1]:[]})},
   latest:()=>({status:'inProgress'}),call:()=>assert.fail('must not change state')
  });
  assert.equal(status,busy==='claimed'?409:423);
 }
});

test('creation cards collapse in history, streaming and search without changing examples',()=>{
 const card='::created-thread{threadId="12345678-abcd-7000-8000-0123456789ab"}';
 const body='**正文**';
 const group=Array.from({length:5},(_,i)=>card.replace('12345678','1234567'+i)).join('\r\n\r\n');
 const raw=body+'\r\n\r\n'+group;
 const expected=body+'\n\n已创建 5 个会话。';
 assert.equal(assistantText(raw),expected);
 assert.equal(assistantText(raw+'\n::inbox-item{title="状态" summary="完成"}'),expected);
 assert.equal(assistantText(card),'已创建 1 个会话。');
 for(let i=2;i<card.length;i++)assert.equal(assistantText(raw+'\n'+card.slice(0,i),true),expected);
 for(const sample of ['示例 '+card,'    '+card,'~~~js\n'+card,'```\n'+card+'\n```',card+'\n其他内容',card.replace('12345678','invalid')]){
  assert.equal(assistantText(sample,true),sample);
  assert.equal(assistantText(sample),sample);
 }
 const d=db();d.exec('CREATE TABLE thread_items(thread_id TEXT,rollout_ordinal INTEGER,created_at_ms INTEGER,item_type TEXT,item_json TEXT)');
 const insert=d.prepare('INSERT INTO thread_items VALUES(?,?,?,?,?)');
 insert.run('t',1,5,'agentMessage',JSON.stringify({type:'agentMessage',text:raw}));
 insert.run('t',2,6,'userMessage',JSON.stringify({type:'userMessage',content:[{type:'text',text:card}]}));
 const run=query=>find((_,f)=>f(d),[{id:'t'}],{query}).matches;
 assert.deepEqual(run('created-thread').map(m=>m.text),[card]);
 assert.equal(run('正文')[0].text,expected);
 d.close();
});

test('inbox metadata stays out of the reply, partial stream and search',()=>{
 const line='::inbox-item{title="状态" summary="等待确认"}';
 const body='结论。\n\n[记录](notes.md)';
 assert.equal(assistantText(body+'\n\n'+line),body);
 assert.equal(assistantText(body+'\n::inbox-item{title="',true),body);
 assert.equal(assistantText(line),'状态\n\n等待确认');
 assert.equal(assistantText('~~~\n'+line+'\n~~~'),'~~~\n'+line+'\n~~~');
 assert.equal(assistantText('示例 '+line),'示例 '+line);
 const d=db();d.exec('CREATE TABLE thread_items(thread_id TEXT,rollout_ordinal INTEGER,created_at_ms INTEGER,item_type TEXT,item_json TEXT)');
 d.prepare('INSERT INTO thread_items VALUES(?,?,?,?,?)').run('t',1,5,'agentMessage',JSON.stringify({type:'agentMessage',text:body+'\n'+line}));
 const run=query=>find((_,f)=>f(d),[{id:'t'}],{query}).matches;
 assert.equal(run('inbox-item').length,0);
 assert.equal(run('记录')[0].text,body);
});
