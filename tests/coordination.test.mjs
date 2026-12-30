import test from 'node:test';
import assert from 'node:assert/strict';
import {DatabaseSync} from 'node:sqlite';
import {randomUUID} from 'node:crypto';
import {queue} from '../desktop/queue.mjs';
import {coordination,machine,historyDelta} from '../desktop/coordination.mjs';
import {watcher} from '../desktop/watch.mjs';
function fixture(){
 const db=new DatabaseSync(':memory:');
 const jobs=queue(db,{claimed:new Set()});
 return {jobs,...coordination(db)};
}
test('two editors: conflict never replaces a newer draft',()=>{
 const {exchange}=fixture();
 const a=exchange('t',{}),b=exchange('t',{});
 const v=exchange('t',{rev:a.rev,draft:'first'});
 assert.equal(exchange('t',{rev:b.rev,draft:'late'}).conflict,true);
 assert.equal(exchange('t',{}).draft,'first');
 assert.equal(exchange('other',{}).draft,'');
 const pos=exchange('t',{rev:v.rev,pos:17});
 assert.equal(pos.draft,'first');
 assert.equal(exchange('t',{rev:pos.rev,draft:''}).pos,17);
});
test('draft bounds and stale retries',()=>{
 const {exchange}=fixture();
 for(const bad of [{draft:'x'.repeat(32001)},{draft:1},{pos:-1},{pos:5.1}])assert.equal(exchange('t',{rev:0,...bad}),null);
 const r=exchange('t',{rev:0,draft:'可离线接续'});
 assert.equal(exchange('t',r).rev,r.rev);
 assert.equal(exchange('t',{rev:0,draft:'old'}).draft,r.draft);
});
test('events signal queue, drafts, read, approval and progress without content',async()=>{
 const {jobs,exchange,annotate}=fixture();
 let state={id:'a',turn:'1',activity:'running',unread:true};
 const snapshot=()=>watcher(async()=>annotate({live:true,threads:[{...state}]}))('',()=>true);
 const tags=new Set();
 const read=async()=>{const p=await snapshot();tags.add(p.tag);assert.ok(!JSON.stringify(p).includes('private'));return p.rows[0]};
 await read();
 jobs.action('a',{op:'add',revision:0,turn:'1',request:randomUUID(),text:'private queue'},'owner',state);
 assert.equal((await read()).queued,1);
 jobs.action('a',{op:'pause',revision:1});await read();
 exchange('a',{rev:0,draft:'private draft'});assert.equal((await read()).handoff,1);
 state.unread=false;await read();state.activity='approval';await read();state.progressAt=123;await read();
 assert.equal(tags.size,7);
});
test('connection loss does not publish an empty state',async()=>{
 await assert.rejects(watcher(async()=>({threads:[],live:false}))('',()=>true),/offline/);
});
test('shared snapshot for three devices',async()=>{
 let reads=0;
 const watch=watcher(async()=>{reads++;return {threads:[{id:'one'}],live:true}});
 const rows=await Promise.all([1,2,3].map(()=>watch('',()=>true)));
 assert.equal(reads,1);assert.equal(rows[2].tag,rows[0].tag);
});
test('machine returns capacity without identity or file paths',()=>{
 const m=machine();
 assert.ok(m.total>0&&m.available>0&&m.total>=m.available);
 assert.ok(m.free===null||m.free>=0);
 assert.ok(!('hostname' in m));
});

test('long conversation keeps text for navigation and skips redundant payloads',()=>{
 const messages=Array.from({length:200},(_,i)=>({pos:i,text:'sample'.repeat(200)}));
 const page={messages,turn:'a',status:'inProgress',more:true};
 const first=historyDelta(page,{});
 const req={messageTag:first.messageTag};
 const update=historyDelta({...page,queued:3},req);
 assert.equal(update.metadataOnly,true);assert.equal(update.queued,3);
 assert.ok(JSON.stringify(update).length<JSON.stringify(first).length/100);
 assert.equal(historyDelta(page,{...req,before:35}).messages.length,200);
 assert.equal(historyDelta({...page,turn:'b'},req).messages.length,200);
 messages[100].text+=' changed';
 assert.equal(historyDelta(page,req).messages[100].pos,100);
});

test('draft revision wakes all listeners without another desktop scan or text exposure',async()=>{
 let reads=0;
 const watch=watcher(async()=>{reads++;return {threads:[{id:'one',handoff:1,draft:'private'}],live:true}});
 const initial=await watch('',()=>true);
 const pending=[1,2,3].map(()=>watch(initial.tag,()=>true));
 await new Promise(resolve=>setImmediate(resolve));
 watch.handoff('one',2);
 watch.handoff('one',1);
 for(const page of await Promise.all(pending)){
  assert.equal(page.rows[0].handoff,2);
  assert.notEqual(page.tag,initial.tag);
  assert.ok(!JSON.stringify(page).includes('private'));
 }
 assert.equal(initial.rows[0].handoff,1);
 assert.equal(reads,1);
});
test('draft change during initial snapshot is retained',async()=>{
 const watch=watcher(async()=>({threads:[{id:'one',handoff:0}],live:true}));
 const pending=watch('',()=>true);
 watch.handoff('one',4);
 assert.equal((await pending).rows[0].handoff,4);
});
