import test from 'node:test';
import assert from 'node:assert/strict';
import {EventEmitter} from 'node:events';
import {DatabaseSync} from 'node:sqlite';
import {liveStreams} from '../desktop/live-streams.mjs';
import {queue} from '../desktop/queue.mjs';
import {coordination} from '../desktop/coordination.mjs';

test('three panes, late join, socket replacement, slow reader and device revocation',async()=>{
 const readers=[],pending=[];
 const hub=liveStreams((id,turn,write,active)=>new Promise(resolve=>readers.push({id,write,active,resolve})));
 function open(device,id){
  const r=Object.assign(new EventEmitter(),{frames:[],writeHead(){},flushHeaders(){},
   write(line){this.frames.push(JSON.parse(line))},end(){this.writableEnded=true}});
  pending.push(hub.subscribe(device,id,'turn',r,()=>true));
  return r;
 }
 const a=open('pad','a'),b=open('pad','b'),c=open('pad','c');
 const push=(i,text,append=true)=>readers[i].write({append,text,end:false});
 push(0,'一🚀');push(1,'二');push(2,'三');
 const phone=open('phone','a'),again=open('pad','a');
 assert.equal(readers.length,3);assert.ok(a.writableEnded);
 assert.equal(again.frames[0].append,false);assert.equal(again.frames[0].text,'一🚀');
 push(0,'续');assert.equal(phone.frames[1].offset,3);
 assert.deepEqual(b.frames.map(x=>x.text),['二']);
 assert.equal(c.frames[0].id,'c');
 again.writableNeedDrain=true;push(0,'末');assert.ok(again.writableEnded);
 assert.equal(phone.frames[2].text,'末');
 b.emit('close');assert.equal(readers[1].active(),false);
 const restored=open('pad','b');readers[1].resolve();await Promise.resolve();
 push(3,'二完整');assert.equal(restored.frames[0].text,'二完整');
 hub.closeDevice('pad');assert.ok(c.writableEnded&&restored.writableEnded);
 assert.ok(readers[0].active());hub.closeDevice('phone');
 for(const reader of readers)reader.resolve();
 await Promise.all(pending);
});

test('queue ignores client paths, hides packed items, and snapshot writes reject stale revisions',()=>{
 const db=new DatabaseSync(':memory:');
 try{
  const jobs=queue(db,{claimed:new Set()});
  const body={op:'add',turn:'t',text:'',revision:0,request:'a'.repeat(36),files:[{}],attachments:{text:'fake'}};
  assert.equal(jobs.action('i',body,'owner',{turn:'t'}),null);
  const packed={text:'private',items:[]};
  const page=jobs.action('i',body,'owner',{turn:'t'},'p',packed);
  assert.equal(page.items[0].fileCount,1);
  assert.ok(!JSON.stringify(page).includes('private'));
  assert.ok(!JSON.stringify(jobs.mine('i','owner')).includes('private'));
  assert.deepEqual(JSON.parse(db.prepare('SELECT doc FROM queues').get().doc).items[0].attachments,packed);
  const sync=coordination(db),value={draft:'text',quote:'ref',files:[]};
  assert.equal(sync.bundle('i',0,value).rev,1);
  assert.equal(sync.bundle('i',0,null),null);
  assert.deepEqual(sync.bundle('i').value,value);
  assert.equal(sync.bundle('j').value,null);
  assert.equal(sync.bundle('i',1,null).rev,2);
 }finally{db.close()}
});
