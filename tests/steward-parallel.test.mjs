import {test} from 'node:test';
import assert from 'node:assert/strict';
import {mkdtempSync,rmSync} from 'node:fs';
import {tmpdir} from 'node:os';
import {join} from 'node:path';
import {board} from '../desktop/steward/board.mjs';
import {coordinate} from '../desktop/steward/mcp.mjs';

function fixture(t){
 const cwd=mkdtempSync(join(tmpdir(),'cls parallel '));
 const db=board(cwd,cwd),other=board(cwd,cwd);
 t.after(()=>{db.close();other.close();rmSync(cwd,{recursive:true,force:true})});
 const hook=(session_id,hook_event_name,command,tool_response,tool_use_id)=>
  other.hook({session_id,cwd,turn_id:'t',hook_event_name,tool_name:'Bash',tool_input:{command},tool_response,tool_use_id}).hookSpecificOutput;
 const enter=s=>hook(s,'UserPromptSubmit').additionalContext.match(/ticket=([\w-]+)/)[1];
 const a=enter('a'),b=enter('b'),c=enter('c');
 const pre=(s,command,id)=>hook(s,'PreToolUse',command,undefined,id)?.permissionDecision!=='deny';
 const post=(s,command,result={exit_code:0},id)=>hook(s,'PostToolUse',command,result,id);
 const held=ticket=>db.update({ticket}).current.占用;
 return {db,other,a,b,c,pre,post,held};
}
const git='@版本管理',push='git push origin main',build='pwsh -File ./build.ps1';
test('reading commands as data does not claim their targets, actual writes are guarded',t=>{
 const {db,a,b,pre,held}=fixture(t);
 db.update({ticket:a,files:[git,'@构建安装','README.md']});
 for(const cmd of ['Get-Content -LiteralPath build.ps1','git status','git diff HEAD','python tools/agent/kit.py test --all',
  'Write-Output "git push"','rg "git add" .','Get-Content README.md # git push','git log --grep="git push"',
  'git stash list','adb -t 1 shell getprop ro.product.model']){
  assert.ok(pre('b',cmd),cmd);
 }
 assert.deepEqual(held(b),[]);
 for(const cmd of [push,build,'git status; git -C . commit -m x','& "C:\\A B\\git.exe" -c a=b add -- file',
  'pwsh -NoProfile -File "./build.ps1"','pwsh -Command "git push"','& $adb -t 3 install -r test.apk',
  'Set-Content -LiteralPath README.md text','git fetch origin','npm run build','./gradlew test']){
  assert.equal(pre('b',cmd),false,cmd);
 }
});
test('temporary leases pair by invocation, never release explicit locks or yielded jobs',t=>{
 const {db,a,pre,post,held}=fixture(t);
 assert.ok(pre('a',push,'1'));
 post('a',push,{exit_code:0},'stale');
 assert.equal(pre('b',push),false);
 post('a',push,{exit_code:1},'1');
 assert.deepEqual(held(a),[]);
 db.update({ticket:a,files:[git]});
 assert.ok(pre('a',push));post('a',push);
 assert.deepEqual(held(a),[git]);
 db.update({ticket:a,release:[git]});
 assert.ok(pre('a',build));post('a',build,{session_id:123});
 assert.equal(pre('b',build),false);
 db.update({ticket:a,release:['@构建']});
 assert.ok(pre('b',build));
});
test('only the owner can release after a missing completion, late events cannot steal a new lease',t=>{
 const {db,a,b,pre,post}=fixture(t);
 assert.ok(pre('a',push,'old'));
 db.update({ticket:b,release:[git]});
 assert.equal(pre('b',push),false);
 db.update({ticket:a,release:[git]});
 assert.ok(pre('a',push,'new'));
 post('a',push,{exit_code:0},'old');
 assert.equal(pre('b',push),false);
 post('a',push,{exit_code:0},'new');
 assert.ok(pre('b',push));
});
test('the index remains reserved across staging, failure and retry',t=>{
 const {pre,post,a,held}=fixture(t);
 for(const cmd of ['git add -- file','git commit -m x']){
  assert.ok(pre('a',cmd));post('a',cmd,{exit_code:cmd.includes('commit')?1:0});
  assert.deepEqual(held(a),[git]);
  assert.equal(pre('b','git commit -m other'),false);
 }
 assert.ok(pre('a','git commit -m x'));post('a','git commit -m x');
 assert.ok(pre('b',push));
});
test('independent outputs and device transports run in parallel, ambiguous targets serialize',t=>{
 const {pre,post,db}=fixture(t);
 const one='pwsh -File work/one/src/build.ps1',two='pwsh -File work/two/src/build.ps1';
 assert.ok(pre('a',one));assert.ok(pre('b',two));
 assert.equal(pre('c',one),false);assert.equal(pre('c',build),false);
 assert.ok(pre('a','adb -t 1 install -r x.apk'));
 assert.ok(pre('b','adb -t 2 install -r x.apk'));
 assert.equal(pre('c','adb -t 1 shell input tap 1 1'),false);
 assert.equal(pre('c','adb -s fake-device install x.apk'),false);
 assert.equal(pre('c','adb install x.apk'),false);
 post('a',one,{success:false});assert.ok(pre('c',one));
 assert.ok(!JSON.stringify(db.list()).includes('fake-device'));
});
test('overlapping batches are FIFO across connections, disjoint work proceeds, holder can finish',async t=>{
 const {db,other,a,b,c,pre,post}=fixture(t);
 db.update({ticket:a,files:[git]});
 const first=coordinate(db,{ticket:b,files:[git,'x']});
 const second=coordinate(other,{ticket:c,files:['x']});
 assert.deepEqual(db.list().filter(x=>x.排队).map(x=>x.顺序).sort(),[1,2]);
 assert.ok(pre('c','node --test'));
 assert.ok(pre('a',push));post('a',push);
 db.update({ticket:a,release:[git],files:['other']});
 assert.equal(pre('a',push),false);
 assert.ok((await first).resumed);
 db.update({ticket:b,release:['x',git]});
 assert.ok((await second).resumed);
});
test('cancellation and zero wait never leave a queue reservation',async t=>{
 const {db,a,b,c}=fixture(t);
 db.update({ticket:a,files:['x']});
 const control=new AbortController();
 const wait=coordinate(db,{ticket:b,files:['x']},control.signal);
 control.abort();await assert.rejects(wait);
 const r=await coordinate(db,{ticket:c,files:['x'],waitSeconds:0});
 assert.deepEqual(r.pending,['x']);
 assert.ok(!db.list().some(j=>j.排队));
 db.update({ticket:a,release:['x']});
 assert.ok(!db.update({ticket:c,files:['x']}).conflict);
});
test('bounded grace preserves priority across timeout and expires independently of activity',async t=>{
 const {db,a,b,c}=fixture(t);
 db.update({ticket:a,files:['x']});
 const r=await coordinate(db,{ticket:b,files:['x'],waitSeconds:1});
 assert.equal(r.retryWithinSeconds,15);
 db.update({ticket:a,release:['x']});
 assert.ok(db.update({ticket:c,files:['x']}).conflict);
 assert.ok(!(await coordinate(db,{ticket:b,files:['x']})).conflict);
 const later=await coordinate(db,{ticket:c,files:['x'],waitSeconds:1});
 assert.equal(later.retryWithinSeconds,15);
 db.update({ticket:b,release:['x']});
 assert.ok(!db.update({ticket:a,files:['x']},Date.now()+16000).conflict);
});
