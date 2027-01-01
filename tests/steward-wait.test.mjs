import {test} from 'node:test';
import assert from 'node:assert/strict';
import {mkdtempSync,rmSync} from 'node:fs';
import {tmpdir} from 'node:os';
import {join} from 'node:path';
import {board} from '../desktop/steward/board.mjs';
import {coordinate} from '../desktop/steward/mcp.mjs';

function contest(t){
 const cwd=mkdtempSync(join(tmpdir(),'cls-wait-'));
 const db=board(cwd,cwd);
 t.after(()=>{db.close();rmSync(cwd,{recursive:true,force:true})});
 const enter=session_id=>db.hook({session_id,cwd,turn_id:'t',hook_event_name:'UserPromptSubmit'}).hookSpecificOutput.additionalContext.match(/ticket=([\w-]+)/)[1];
 const a=enter('a'),b=enter('b'),files=['shared.js'];
 db.update({ticket:a,files});
 return {db,a,b,files,cwd};
}
test('wait resumes only after release and grants the full set atomically',async t=>{
 const {db,a,b,files}=contest(t);
 const wait=coordinate(db,{ticket:b,task:'second',files:[...files,'next.js']});
 assert.ok(db.list().find(j=>j.任务==='second').占用.length===0);
 db.update({ticket:a,release:files});
 const r=await wait;
 assert.equal(r.resumed,true);
 assert.deepEqual(r.current.占用,['shared.js','next.js']);
 assert.ok(db.update({ticket:a,files}).conflict);
});
test('timeout preserves a pending task and a retry can recover it',async t=>{
 const {db,a,b,files}=contest(t);
 const r=await coordinate(db,{ticket:b,task:'later',files,waitSeconds:0});
 assert.deepEqual(r.pending,files);
 assert.match(db.list().find(j=>j.任务==='later').进度,/等待接续/);
 db.update({ticket:a,release:files});
 assert.equal((await coordinate(db,{ticket:b,files})).current.任务,'later');
});
test('measurement keeps both devices until checkpoint, then publisher goes first',async t=>{
 const {db,a,b}=contest(t);
 const pair=['@设备/transport-1','@设备/transport-3'];
 db.update({ticket:a,files:pair});
 const publish=['@发布',...pair];
 const first=coordinate(db,{ticket:b,files:publish});
 assert.deepEqual(db.update({ticket:b}).current.占用,[]);
 assert.ok(db.update({ticket:a}).current.占用.includes(pair[0]));
 const next=coordinate(db,{ticket:a,deviceCheckpoint:true,files:pair});
 const got=await first;
 assert.deepEqual(got.current.占用,publish);
 assert.deepEqual(db.update({ticket:a}).current.占用,['shared.js']);
 db.update({ticket:b,release:publish});
 assert.deepEqual((await next).current.占用,['shared.js',...pair]);
});
test('checkpoint rejects unknown owners and cannot double as an arbitrary release',async t=>{
 const {db,a,b}=contest(t);
 const files=['@设备/transport-1'];
 db.update({ticket:a,files});
 await assert.rejects(coordinate(db,{ticket:b,files,deviceCheckpoint:true}),/持有/);
 await assert.rejects(coordinate(db,{ticket:a,files,deviceCheckpoint:true,release:['shared.js']}),/设备组/);
 assert.deepEqual((await coordinate(db,{ticket:a,files,deviceCheckpoint:true})).current.占用,['shared.js',...files]);
});
test('cancelled or expired turns never acquire locks later',async t=>{
 const {db,a,b,files,cwd}=contest(t);
 const cancel=new AbortController();
 const wait=coordinate(db,{ticket:b,files},cancel.signal);
 cancel.abort();
 await assert.rejects(wait,/abort/i);
 const another=coordinate(db,{ticket:b,files});
 db.hook({session_id:'b',cwd,turn_id:'t',hook_event_name:'Stop'});
 db.update({ticket:a,release:files});
 await assert.rejects(another,/过期/);
 assert.equal(db.update({ticket:a,files}).conflict,undefined);
});
test('independent device work fills an idle slot without taking a queued or second device',async t=>{
 const {db,a,b,cwd}=contest(t);
 const [phone,pad]=['@设备/transport-1','@设备/transport-3'];
 const files=[phone,pad],anyDevice=true;
 db.update({ticket:a,files:[phone]});
 const result=await coordinate(db,{ticket:b,files,anyDevice});
 assert.equal(result.selected,pad);
 assert.deepEqual(result.current.占用,[pad]);
 await assert.rejects(coordinate(db,{ticket:b,files,anyDevice}),/释放/);
 db.update({ticket:b,release:[pad]});
 const c=db.hook({session_id:'c',cwd,turn_id:'t',hook_event_name:'UserPromptSubmit'}).hookSpecificOutput.additionalContext.match(/ticket=([\w-]+)/)[1];
 const pair=coordinate(db,{ticket:c,files});
 assert.deepEqual((await coordinate(db,{ticket:b,files,anyDevice,waitSeconds:0})).pending,[phone]);
 db.update({ticket:a,release:[phone]});
 assert.deepEqual((await pair).current.占用,files);
 await assert.rejects(coordinate(db,{ticket:b,files:[phone,'@发布'],anyDevice}),/候选/);
});
test('bounded backfill lets phone work run, then restores FIFO and records waits',async t=>{
 const {db,a,b,cwd}=contest(t);
 const c=db.hook({session_id:'c',cwd,turn_id:'t',hook_event_name:'UserPromptSubmit'}).hookSpecificOutput.additionalContext.match(/ticket=([\w-]+)/)[1];
 const files=['@设备/transport-1','@设备/transport-3'];
 db.update({ticket:a,files:[files[1]]});
 await assert.rejects(coordinate(db,{ticket:b,files,backfillSeconds:1,anyDevice:true}),/并用/);
 const waiting=coordinate(db,{ticket:b,files,waitSeconds:5,backfillSeconds:1});
 assert.deepEqual(db.update({ticket:b}).current.占用,[]);
 assert.equal(db.update({ticket:c,files:[files[0]]}).conflict,undefined);
 db.update({ticket:c,release:[files[0]]});
 for(let i=0;i<35&&!db.update({ticket:b}).current.排队;i++)await new Promise(r=>setTimeout(r,75));
 assert.ok(db.update({ticket:c,files:[files[0]]}).conflict);
 db.update({ticket:a,release:[files[1]]});
 const got=await waiting;
 assert.deepEqual(got.current.占用,files);
 assert.ok(got.deferredMs>=950);
 const {recordWait}=await import('../desktop/steward/mcp.mjs');
 const {DatabaseSync}=await import('node:sqlite');
 const {readdirSync}=await import('node:fs');
 const path=join(cwd,readdirSync(cwd).find(f=>f.endsWith('.sqlite')));
 recordWait(path,{ticket:b,files},{waitedMs:40000,conflict:'busy'});
 recordWait(path,{ticket:b,files},got);
 const read=new DatabaseSync(path);
 try{
  const rows=read.prepare('SELECT * FROM wait_spans ORDER BY rowid').all();
  assert.deepEqual(rows.map(r=>r.outcome),['pending','granted']);
  assert.ok(rows.every(r=>r.stage==='device-wait'&&r.owner.length===20));
  assert.ok(!JSON.stringify(rows).includes(b)&&!JSON.stringify(rows).includes(files[0]));
 }finally{read.close()}
});
test('long measurement lets a waiting tester switch atomically from phone to tablet',async t=>{
 const {db,a,b}=contest(t);
 const pair=['@设备/transport-1','@设备/transport-3'];
 db.update({ticket:a,files:pair});
 const first=coordinate(db,{ticket:b,files:pair.slice(0,1)});
 const again=coordinate(db,{ticket:a,files:pair,deviceCheckpoint:true,waitSeconds:4});
 assert.deepEqual((await first).current.占用,[pair[0]]);
 const switched=await coordinate(db,{ticket:b,release:[pair[0]],files:[pair[1]],waitSeconds:0});
 assert.deepEqual(switched.current.占用,[pair[1]]);
 db.update({ticket:b,release:[pair[1]]});
 assert.deepEqual((await again).current.占用,['shared.js',...pair]);
});
