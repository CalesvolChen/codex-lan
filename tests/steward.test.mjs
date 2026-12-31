import {test} from 'node:test';
import assert from 'node:assert/strict';
import {mkdirSync,mkdtempSync,readFileSync,rmSync,writeFileSync} from 'node:fs';
import {tmpdir} from 'node:os';
import {join} from 'node:path';
import {fileURLToPath} from 'node:url';
import {spawn,spawnSync} from 'node:child_process';
import {board} from '../desktop/steward/board.mjs';

const host=fileURLToPath(new URL('../desktop/steward/host.mjs',import.meta.url));
function fixture(t){
 const base=mkdtempSync(join(tmpdir(),'codex steward ')),storage=join(base,'state');
 const cwd=join(base,'项目 A');
 mkdirSync(cwd);
 const db=board(cwd,storage);
 t.after(()=>{db.close();rmSync(base,{recursive:true,force:true})});
 const event=(session_id,hook_event_name,extra={})=>({session_id,turn_id:'t',cwd,hook_event_name,...extra});
 const start=(id,time)=>db.hook(event(id,'UserPromptSubmit',{prompt:'private user input'}),time).hookSpecificOutput.additionalContext;
 const ticket=(id,time)=>start(id,time).match(/ticket=([\w-]+)/)[1];
 const patch=(id,file,hook='PreToolUse')=>event(id,hook,{tool_name:'apply_patch',tool_input:{command:'*** Begin Patch\n*** Update File: '+file+'\n*** End Patch'}});
 return {base,storage,cwd,db,event,start,ticket,patch};
}
const denied=r=>r.hookSpecificOutput?.permissionDecision==='deny';
test('concurrent PC and mobile-origin turns compete atomically across independent hook processes',async t=>{
 const {db,cwd,storage,patch,event,ticket}=fixture(t);
 ticket('pc');ticket('mobile');
 const run=input=>new Promise((ok,fail)=>{
  const p=spawn(process.execPath,['--no-warnings',host,'hook',cwd,storage]);
  let s='';p.stdout.on('data',d=>s+=d);p.on('error',fail);
  p.on('close',code=>code?fail(Error('hook '+code)):ok(JSON.parse(s)));
  p.stdin.end(JSON.stringify(input));
 });
 const results=await Promise.all(['pc','mobile'].map(id=>run(patch(id,'安卓/Main.java'))));
 assert.equal(results.filter(denied).length,1);
 const [winner,other]=denied(results[0])?['mobile','pc']:['pc','mobile'];
 assert.ok(denied(db.hook(patch(other,'Other.java\n*** Move to: 安卓/./Main.java'))));
 assert.equal(db.list().flatMap(x=>x.占用).length,1);
 db.hook(patch(winner,'安卓/Main.java','PostToolUse'));
 db.hook(event(winner,'Stop',{agent_id:'child'}));
 assert.ok(denied(db.hook(patch(other,'安卓/Main.java'))));
 db.hook(event(winner,'Stop'));
 assert.match(db.hook(patch(other,'安卓/Main.java')).hookSpecificOutput.additionalContext,/复核/);
});
test('handoff shares only engineering metadata and isolates roots',t=>{
 const {base,storage,db,start,ticket,event}=fixture(t);
 const key=ticket('a');
 db.update({ticket:key,task:'改搜索',files:['src/a'],progress:'索引已完成'});
 const text=start('b');
 assert.match(text,/改搜索.*索引已完成/);
 assert.ok(!text.includes(key)&&!text.includes('private user input'));
 assert.throws(()=>db.update({ticket:key,files:['../escape']}));
 const other=board(base,storage);
 assert.deepEqual(other.list(),[]);other.close();
 db.hook(event('a','Stop'));
 assert.throws(()=>db.update({ticket:key,task:'late'}));
 assert.match(start('c'),/本轮结束/);
});
test('expiry, missed shutdown, stale stop and shell resource contention',t=>{
 const {event,ticket,db,patch}=fixture(t);
 ticket('a',1000);
 db.hook(patch('a','one'),1001);
 ticket('b',2000000);
 assert.ok(!denied(db.hook(patch('b','one'),2000001)));
 db.hook(event('b','Stop',{turn_id:'old'}),2000002);
 const shell=(id,command)=>db.hook(event(id,'PreToolUse',{tool_name:'Bash',tool_input:{command}}),2000010);
 assert.ok(denied(shell('a','Set-Content -LiteralPath one 1')));
 for(const command of ['git push origin main','pwsh -File ./build.ps1']){
  assert.ok(!denied(shell('b',command)));
  assert.ok(denied(shell('a',command)));
 }
});
test('stdio MCP handshake, task update and board visible to a second process',t=>{
 const {cwd,storage,ticket}=fixture(t);
 const key=ticket('a');
 const call=messages=>{
  const r=spawnSync(process.execPath,['--no-warnings',host,'mcp',cwd,storage],{encoding:'utf8',input:messages.map(([method,params],id)=>JSON.stringify({id,method,params,jsonrpc:'2.0'})).join('\n')+'\n'});
  assert.equal(r.status,0,r.stderr);
  return r.stdout.trim().split('\n').map(s=>JSON.parse(s).result);
 };
 const [info,tools,update]=call([['initialize',{protocolVersion:'2025-06-18'}],['tools/list'],['tools/call',{name:'coordinate',arguments:{ticket:key,task:'搜索',files:['x']}}]]);
 assert.equal(info.serverInfo.name,'project_steward');
 assert.equal(tools.tools.length,2);
 assert.equal(update.isError,false);
 assert.match(call([['tools/call',{name:'board'}]])[0].content[0].text,/搜索/);
});
test('enable and disable keep unrelated project settings intact',t=>{
 const {cwd}=fixture(t);
 const dir=join(cwd,'.codex'),file=join(dir,'config.toml');
 mkdirSync(dir);
 const original='[features]\nhooks = true\n';
 writeFileSync(file,original);
 const manage=action=>{
  const r=spawnSync(process.execPath,[join(host,'..','manage.mjs'),action,cwd],{encoding:'utf8'});
  assert.equal(r.status,0,r.stderr);
  return readFileSync(file,'utf8');
 };
 const installed=manage('enable');
 assert.match(installed,/hooks.PreToolUse/);
 assert.equal(manage('enable'),installed);
 assert.equal(manage('disable'),original);
});
test('only the owner can release a file early, conflict never grants a partial batch',t=>{
 const {db,ticket}=fixture(t);
 const a=ticket('a'),b=ticket('b');
 db.update({ticket:a,files:['one']});
 const result=db.update({ticket:b,release:['one'],files:['two','one']});
 assert.ok(result.conflict);
 assert.deepEqual(result.current.占用,[]);
 db.update({ticket:a,release:['one'],progress:'已交接'});
 assert.equal(db.update({ticket:b,files:['one']}).conflict,undefined);
});
