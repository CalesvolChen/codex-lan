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
