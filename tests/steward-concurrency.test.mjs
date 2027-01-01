import {test} from 'node:test';
import assert from 'node:assert/strict';
import {mkdtempSync,mkdirSync,writeFileSync,readFileSync,rmSync} from 'node:fs';
import {tmpdir} from 'node:os';
import {join,dirname,basename} from 'node:path';
import {fileURLToPath} from 'node:url';
import {spawn,execFile,execFileSync} from 'node:child_process';
import {promisify} from 'node:util';
import {createInterface} from 'node:readline';
import {once} from 'node:events';
import {setTimeout as delay} from 'node:timers/promises';
import {board} from '../desktop/steward/board.mjs';

const run=promisify(execFile);
const getTicket=r=>r.hookSpecificOutput?.additionalContext?.match(/ticket=([\w-]+)/)?.[1];
function temporary(t,cleanup){
 const dir=mkdtempSync(join(tmpdir(),'cls-four-'));
 t.after(async()=>{await cleanup();rmSync(dir,{recursive:true,force:true,maxRetries:3})});
 return dir;
}
test('tool fallback binds only the active root turn and never discloses a ticket on the board',t=>{
 const cwd=temporary(t,()=>db.close()),db=board(cwd,cwd);
 const first={session_id:'one',turn_id:'t',cwd,hook_event_name:'PreToolUse',tool_name:'Bash',tool_input:{command:'git status'}};
 for(const event of [{agent_id:'child'},{turn_id:''},{hook_event_name:'PostToolUse'}])
  assert.equal(getTicket(db.hook({...first,...event})),undefined);
 assert.deepEqual(db.list(),[]);
 const key=getTicket(db.hook(first));
 assert.ok(key);
 assert.equal(getTicket(db.hook(first)),key);
 assert.equal(getTicket(db.hook({...first,agent_id:'child'})),undefined);
 db.update({ticket:key,task:'resume'});
 assert.equal(getTicket(db.hook(first)),undefined);
 assert.equal(getTicket(db.hook({...first,hook_event_name:'UserPromptSubmit'})),key);
 assert.ok(!JSON.stringify(db.list()).includes(key));
 assert.equal(db.hook({...first,turn_id:'other'}).hookSpecificOutput.permissionDecision,'deny');
 db.hook({...first,hook_event_name:'Stop'});
 assert.equal(getTicket(db.hook(first)),undefined);
 assert.throws(()=>db.update({ticket:key}),/过期/);
 const second=getTicket(db.hook({...first,turn_id:'new',tool_name:'mcp__project_steward__board'}));
 assert.ok(second&&second!==key);
});
test('hold ages ignore heartbeats, wait time survives retry, warnings do not confiscate locks',t=>{
 const cwd=temporary(t,()=>db.close()),db=board(cwd,cwd);
 const enter=session_id=>getTicket(db.hook({session_id,cwd,turn_id:'t',hook_event_name:'UserPromptSubmit'},1000));
 const a=enter('a'),b=enter('b'),files=['@版本管理'];
 db.update({ticket:a,files},1000);
 db.update({ticket:a,progress:'review'},91000);
 const held=db.update({ticket:a,files},122000).current;
 assert.equal(held.持有秒数[files[0]],121);
 assert.ok(held.提醒.length);
 for(let i=0;i<12;i++){
  const result=db.update({ticket:b,files},122000+i*8000,{id:'wait'});
  assert.ok(result.conflict);
  assert.equal(result.current.等待秒数,i*8);
  if(i>=10)assert.ok(result.current.提醒.length);
 }
 db.update({ticket:a,release:files},211000);
 assert.equal(db.update({ticket:b,files},212000,{id:'wait'}).current.持有秒数[files[0]],0);
});

test('four independent MCP sessions test and build concurrently, recover and publish FIFO to a local remote',{timeout:90000},async t=>{
 const clients=[];
 const home=temporary(t,()=>Promise.all(clients.map(async p=>{
  if(p.exitCode!==null)return;
  const closed=once(p,'close');p.stdin.end();await closed;
 })));
 const cwd=join(home,'project'),remote=join(home,'remote.git');
 mkdirSync(cwd);
 const env={...process.env,HOME:home,USERPROFILE:home,CODEX_HOME:join(home,'.codex'),GIT_CONFIG_GLOBAL:join(home,'empty'),GIT_CONFIG_NOSYSTEM:'1'};
 for(const k of Object.keys(env))if(/^GIT_(DIR|WORK_TREE|INDEX_FILE|COMMON_DIR|CONFIG_COUNT)$/i.test(k))delete env[k];
 const opts={cwd,env,windowsHide:true,encoding:'utf8'};
 const git=(...args)=>execFileSync('git',['-c','user.name=Test','-c','user.email=test@example.invalid','-c','core.hooksPath=disabled',...args],opts).trim();
 git('init','-q','-b','main');git('init','--bare','-q',remote);git('remote','add','origin',remote);
 const init=fileURLToPath(new URL('../desktop/steward/project.mjs',import.meta.url));
 const setupEnv=Object.fromEntries(Object.entries(env).filter(([k])=>k.toLowerCase()!=='path'));
 setupEnv.PATH=home;
 if(process.platform==='win32')writeFileSync(join(home,'codex.cmd'),'@exit /b 0\r\n');
 const setup=JSON.parse(execFileSync(process.execPath,[init,'init',cwd],{...opts,env:setupEnv}));
 assert.ok(setup.configured);
 const args=JSON.parse(readFileSync(join(env.CODEX_HOME,'config.toml'),'utf8').match(/^args = (.*)$/m)[1]);
 const runtime=dirname(args[1]);
 function client(session_id){
  const child=spawn(process.execPath,args,{...opts,stdio:['pipe','pipe','inherit']});
  clients.push(child);
  const pending=new Map();
  createInterface({input:child.stdout}).on('line',line=>{
   const {id,result}=JSON.parse(line);
   pending.get(id)(result);pending.delete(id);
  });
  let seq=0,turn_id='initial',ticket;
  async function rpc(name,params={}){
   const id=++seq;
   const reply=new Promise(resolve=>pending.set(id,resolve));
   child.stdin.write(JSON.stringify({id,method:'tools/call',params:{name,arguments:params}})+'\n');
   const r=await reply;
   if(r.isError)throw Error(r.content[0].text);
   return JSON.parse(r.content[0].text);
  }
  function hook(hook_event_name,command='git status'){
   const input=JSON.stringify({session_id,turn_id,cwd,hook_event_name,tool_name:'Bash',tool_input:{command},tool_response:{exit_code:0}});
   const r=JSON.parse(execFileSync(process.execPath,['--no-warnings',join(runtime,'host.mjs'),'global-hook'],{...opts,input}));
   assert.notEqual(r.hookSpecificOutput?.permissionDecision,'deny');
   return r;
  }
  function start(recover=false){
   if(recover)turn_id='restored';
   ticket=getTicket(hook(recover||session_id==='B'?'PreToolUse':'UserPromptSubmit'));
   assert.ok(ticket);
  }
  return {start,hook,board:()=>rpc('board'),claim:o=>rpc('coordinate',{ticket,...o})};
 }
 const group=['A','B','C','D'].map(client);
 const [a,b,c,d]=group;
 const files=['@发布'],version=['@版本管理'];
 await Promise.all(group.map(async (s,i)=>{
  s.start();
  const path='work/job'+i+'/src',source='feature'+i+'.cjs';
  const state=await s.claim({files:[source,path],task:'job'+i});
  assert.equal(state.current.钩子版本,basename(runtime));
  assert.equal(state.current.接入方式,i===1?'工具接续':'用户请求');
  mkdirSync(join(cwd,path),{recursive:true});
  writeFileSync(join(cwd,source),'require("node:assert/strict").equal('+i+'+1,'+(i+1)+')');
  writeFileSync(join(cwd,path,'build.ps1'),"Copy-Item -LiteralPath '"+source+"' -Destination '"+path+"/output.cjs'");
  await run(process.execPath,['--test',source],opts);
 }));
 const devices=['@设备/transport-1','@设备/transport-3'];
 await a.claim({files:devices});
 const blocked=await b.claim({files:devices,waitSeconds:0,compact:true});
 assert.equal(blocked.granted,false);
 assert.ok(blocked.conflict&&!blocked.conflict.includes('job0'));
 const waiting=b.claim({files:devices,waitSeconds:10,compact:true});
 for(let i=0;i<80;i++){
  const state=await a.claim({compact:true});
  if(state.deviceHandoff?.waiting===1)break;
  assert.ok(i<79);await delay(25);
 }
 const reclaim=a.claim({files:devices,deviceCheckpoint:true,compact:true});
 const granted=await waiting;
 assert.ok(granted.granted&&!granted.others);
 await b.claim({release:devices});
 assert.ok((await reclaim).granted);
 await a.claim({release:devices});
 const commands=group.map((s,i)=>'pwsh -NoProfile -File work/job'+i+'/src/build.ps1');
 group.forEach((s,i)=>s.hook('PreToolUse',commands[i]));
 const locks=(await a.board()).flatMap(j=>j.占用.filter(f=>f.startsWith('@')));
 assert.equal(new Set(locks).size,4);
 assert.ok(locks.every(k=>k.startsWith('@构建/')));
 await Promise.all(commands.map(async (cmd,i)=>{
  const path=cmd.split(' ').at(-1);
  await run('pwsh',['-NoProfile','-File',path],opts);
  await run(process.execPath,[dirname(path)+'/output.cjs'],opts);
  group[i].hook('PostToolUse',cmd);
 }));
 assert.ok((await a.board()).every(j=>!j.占用.some(f=>f.startsWith('@'))));
 d.hook('Stop');
 await assert.rejects(d.claim({files}),/过期/);
 d.start(true);
 assert.ok(!(await d.claim({task:'job3',files:['feature3.cjs']})).conflict);
 await a.claim({files});
 const timeout=await b.claim({files,waitSeconds:1});
 assert.equal(timeout.retryWithinSeconds,15);
 const pending=[];
 for(const [index,s] of [b,c,d].entries()){
  const wait=s.claim({files,waitSeconds:35});
  wait.catch(()=>{}); // A failed assertion may close clients before their turn.
  pending.push(wait);
  for(let n=0;n<80;n++){
   const j=(await a.board()).find(x=>x.任务==='job'+(index+1));
   if(j?.排队&&!j.保序剩余秒数){
    assert.equal(j.顺序,timeout.order+index);
    if(!index)assert.equal(j.等待超时次数,1);
    break;
   }
   assert.ok(n<79);await delay(25);
  }
 }
 for(const [i,s] of group.entries()){
  if(i)assert.ok((await pending[i-1]).resumed);
  assert.deepEqual((await s.board()).filter(j=>j.占用?.includes('@发布')).map(j=>j.任务),['job'+i]);
  assert.ok(!(await s.claim({files:version})).conflict);
  for(const args of [['add','--','feature'+i+'.cjs'],['commit','-qm','job'+i],['push','-q','origin','main']]){
   const cmd='git '+args.join(' ');
   s.hook('PreToolUse',cmd);git(...args);s.hook('PostToolUse',cmd);
  }
  await s.claim({release:[...files,...version]});s.hook('Stop');
 }
 assert.equal(git('--git-dir='+remote,'log','--reverse','--format=%s','main'),'job0\njob1\njob2\njob3');
 assert.equal(git('rev-parse','HEAD'),git('--git-dir='+remote,'rev-parse','main'));
 assert.ok((await a.board()).every(j=>!j.占用&&!j.排队));
});
