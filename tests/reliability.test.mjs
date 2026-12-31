import test from 'node:test';
import assert from 'node:assert/strict';
import {DatabaseSync} from 'node:sqlite';
import {randomUUID,createHash} from 'node:crypto';
import {readFileSync,mkdtempSync,writeFileSync,rmSync} from 'node:fs';
import {join} from 'node:path';
import {tmpdir} from 'node:os';
import {queue} from '../desktop/queue.mjs';
import {deliveries,missing,schema,verifiedApk,release} from '../desktop/health.mjs';

const idle={turn:'1',activity:'idle',status:'completed'};
function setup(state,deliver){
 const db=new DatabaseSync(':memory:');
 const sent=[];
 let time=0;
 const jobs=queue(db,{state,claimed:new Set(),authorized:()=>true,timeout:30,now:()=>time,
  deliver:async id=>{sent.push(id);return deliver?deliver(id):{turn:'2'}}});
 for(const id of ['a','b'])jobs.action(id,{op:'add',request:randomUUID(),text:'test',revision:0,turn:'1'},'device',idle);
 return {jobs,db,sent,advance:()=>time+=5000};
}
for(const mode of ['exception','empty','timeout'])test('isolate '+mode+' and back off',async()=>{
 let tries=0;
 const {jobs,sent,advance}=setup(async id=>{
  if(id==='b')return idle;
  tries++;
  if(mode==='exception')throw Error('offline');
  if(mode==='timeout')return new Promise(()=>{});
  return null;
 });
 await Promise.all([jobs.tick(),jobs.tick()]);
 await jobs.tick();
 assert.deepEqual(sent,['b']);assert.equal(tries,1);
 for(let i=0;i<3;i++){advance();await jobs.tick()}
 assert.equal(tries,3);assert.ok(jobs.issues().has('a'));assert.equal(jobs.action('a',{}).items.length,1);
});
test('late state cannot dispatch after pause',async()=>{
 let resolve;
 const {jobs,sent}=setup(id=>id==='a'?new Promise(r=>resolve=r):idle);
 const task=jobs.tick();
 jobs.action('a',{op:'pause',revision:1});resolve(idle);await task;
 assert.deepEqual(sent,['b']);
});
test('unknown delivery never replays',async()=>{
 const {jobs,sent}=setup(()=>idle,()=>{throw Error('lost')});
 await jobs.tick();await jobs.tick();
 assert.deepEqual(sent,['a','b']);assert.equal(jobs.issues().size,2);
});
test('malformed queue cannot starve others',async()=>{
 const {db,jobs,sent}=setup(()=>idle);
 db.exec("UPDATE queues SET doc='?' WHERE thread='a'");
 await jobs.tick();assert.deepEqual(sent,['b']);assert.ok(jobs.issues().has('a'));
});
test('reopen receipt store, isolate devices and prevent duplicate dispatch',()=>{
 const path=mkdtempSync(join(tmpdir(),'lan-receipts-'));
 let db=new DatabaseSync(join(path,'test.db'));
 try{
  db.exec('CREATE TABLE sent(id TEXT PRIMARY KEY,stamp TEXT,result TEXT)');
  const d=deliveries(db);
  d.begin('one','stamp','a',false);d.begin('two','stamp','a',true);d.begin('three','stamp','a',false);
  assert.throws(()=>d.begin('one','stamp','b',false));
  const save=db.prepare('UPDATE sent SET result=? WHERE id=?');
  save.run('turn','one');save.run(JSON.stringify({id:'new',turn:'2'}),'two');
  db.close();db=new DatabaseSync(join(path,'test.db'));
  const r=deliveries(db);
  r.notSent('one','a');
  r.notSent('three','b');
  r.begin('blocked','stamp','a',false);
  r.notSent('blocked','a');
  assert.equal(r.status('blocked','a').state,'notSent');
  assert.equal(r.status('blocked','a').pending,undefined);
  assert.equal(r.status('three','a').pending,true);
  assert.equal(r.status('blocked','b').state,'unknown');
  assert.throws(()=>r.begin('blocked','stamp','a',false));
  assert.equal(r.status('one','b').state,'unknown');
  assert.equal(r.status('one','a').turn,'turn');
  assert.equal(r.status('two','a').id,'new');
  assert.equal(r.status('three','a').state,'pending');
 }finally{db.close();rmSync(path,{recursive:true})}
});
test('missing schema and optional modules',()=>{
 const d=new DatabaseSync(':memory:');
 assert.equal(schema((name,fn)=>fn(d)),false);
 assert.deepEqual(missing(['live','send','stop','review','answer','fork','create']),['听写']);
 d.close();
});
test('APK must match manifest and digest',()=>{
 const b=release(readFileSync(new URL('../android/AndroidManifest.xml',import.meta.url),'utf8'));
 const dir=mkdtempSync(join(tmpdir(),'lan-release-'));
 try{
  const data=Buffer.from('fixture');
  writeFileSync(join(dir,'Codex-LAN.apk'),data);
  assert.equal(verifiedApk(b,dir,null),null);
  const digest=createHash('sha256').update(data).digest('hex').toUpperCase();
  writeFileSync(join(dir,'Codex-LAN.sha256'),[b.version,b.code,digest].join(' '));
  assert.deepEqual(verifiedApk(b,dir,null),data);
  assert.equal(verifiedApk({...b,code:b.code+1},dir,null),null);
  writeFileSync(join(dir,'Codex-LAN.apk'),'changed');
  assert.equal(verifiedApk(b,dir,null),null);
 }finally{rmSync(dir,{recursive:true})}
});
test('receipt survives dequeue, scoped to device and thread, no replay',async()=>{
 const {jobs,db}=setup(async()=>idle);
 const op={op:'add',request:randomUUID(),text:'test',revision:0,turn:'1'};
 jobs.action('c',op,'d',idle);
 await jobs.tick();
 assert.equal(jobs.mine('c','d').items.length,0);
 assert.equal(jobs.accepted('c','d',op.request),true);
 assert.equal(jobs.accepted('c','other',op.request),false);
 assert.equal(jobs.accepted('b','d',op.request),false);
 assert.equal(jobs.action('c',{...op,revision:jobs.mine('c','d').revision},'d',idle),null);
 assert.equal(queue(db,{claimed:new Set()}).accepted('c','d',op.request),true);
 db.close();
});
test('failed queue storage rolls back receipt and duplicate key',()=>{
 const {jobs,db}=setup(async()=>idle);
 const op={op:'add',request:randomUUID(),text:'test',revision:0,turn:'1'};
 db.exec("CREATE TRIGGER broken BEFORE INSERT ON queues BEGIN SELECT RAISE(ABORT,'broken'); END");
 assert.throws(()=>jobs.action('c',op,'d',idle),/broken/);
 assert.equal(jobs.accepted('c','d',op.request),false);
 db.exec("DROP TRIGGER broken");
 assert.ok(jobs.action('c',op,'d',idle));
 db.close();
});
