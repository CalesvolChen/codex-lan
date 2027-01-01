import {test} from 'node:test';
import assert from 'node:assert/strict';
import {spawnSync} from 'node:child_process';
import {mkdtempSync,rmSync,mkdirSync,copyFileSync,writeFileSync} from 'node:fs';
import {join,dirname} from 'node:path';
import {tmpdir} from 'node:os';

function repo(t){
 const cwd=mkdtempSync(join(tmpdir(),'cls batch '));
 t.after(()=>rmSync(cwd,{recursive:true,force:true}));
 const file=name=>join(cwd,name);
 const write=(name,data)=>{mkdirSync(dirname(file(name)),{recursive:true});writeFileSync(file(name),data)};
 const run=(cmd,args,id='a',fail=false)=>{
  const p=spawnSync(cmd,args,{cwd,encoding:'utf8',env:{...process.env,CODEX_THREAD_ID:id,PYTHONUTF8:'1'}});
  if(fail){assert.notEqual(p.status,0);return p.stderr}
  assert.equal(p.status,0,p.stderr);return p.stdout;
 };
 const git=(...args)=>run('git',['-c','user.name=Lab','-c','user.email=lab@example.invalid',...args]);
 const cli='tools/agent/release.py';
 for(const name of [cli,'tools/agent/timing.py','tools/agent/device_gate.py','tools/agent/snapshot.py','tools/agent/recovery.py','skills/cls/scripts/batch.py']){
  mkdirSync(dirname(file(name)),{recursive:true});
  copyFileSync(new URL('../'+name,import.meta.url),file(name));
 }
 const call=(owner,...args)=>JSON.parse(run('python',['-B',cli,...args],owner));
 const bad=(owner,...args)=>run('python',['-B',cli,...args],owner,true);
 const ready=(n,path=n, ...args)=>call(n,'ready',n,path,'--check','UI '+n,'--group','phone',...args);
 const wait=n=>call(n,'wait',n,'--seconds','0');
 write('.gitignore','work/\ndist/\n');
 write('android/AndroidManifest.xml','old');
 write('README.md','base');
 write('tools/agent/kit.py',[
  'import json,sys',
  'if sys.argv[1]=="acceptance":',
  ' from pathlib import Path',
  ' print(json.dumps(dict(ready=Path("work/passed").exists(),ordered=True,tests=[1,2],sha256=sys.argv[-1])))'
 ].join('\n'));
 git('init','-q','-b','main');git('add','.');git('commit','-qm','base');
 for(const n of 'abcde')write(n,n);
 return {write,git,call,bad,ready,wait,run};
}

test('FIFO leader, bounded group, drift, split, cancellation and fencing',t=>{
 const {write,call,bad,ready,wait}=repo(t);
 for(const n of 'abcde')ready(n);
 assert.equal(wait('b').state,'ready');
 const lead=wait('a'),id=lead.batch;
 assert.deepEqual(Object.keys(lead.jobs),['a','b','c']);
 assert.equal(wait('b').state,'member');
 assert.match(bad('b','reject',id,'a'),/Leader only/);
 assert.match(bad('a','recover',id,'--reviewed'),/Review CLS/);
 write('b','new');
 assert.match(bad('a','inspect',id),/Inputs changed/);
 call('a','reject',id,'b');
 assert.equal(wait('b').state,'rejected');
 call('e','cancel','e');
 assert.deepEqual(Object.keys(wait('a').jobs),['a','c','d']);
 assert.match(bad('a','inspect',id),/Stale batch/);
});

test('all idle requires original turn, grace, no commands and no active claims',t=>{
 const {run}=repo(t);
 run('python',['-B','-c',`
import sys
sys.path.insert(0,"tools/agent")
import recovery as r
active=dict(leader="a",names=["one"],turn="stamp")
jobs={"one":dict(owner="a",state="active"),"two":dict(owner="b",state="ready")}
rows={"a":["stamp",0,"本轮结束",0,[],1000],"b":["other",0,"中断或关闭",0,[],20000]}
assert not r.idle(active,jobs,rows,30)
assert r.idle(active,jobs,rows,31)
rows['a'][2]='中断或关闭'
assert not r.idle(active,jobs,rows,100)
rows['a'][2]='本轮结束'
for index,value in enumerate(["new",1,"unknown",1,["file"]]):
 old=rows['a'][index]
 rows['a'][index]=value
 assert not r.idle(active,jobs,rows,100)
 rows['a'][index]=old
rows['c']=['another',1,None,0,['@发布'],0]
assert not r.idle(active,jobs,rows,100)
rows['c']=['another',1,None,0,['@设备/transport-1'],0,'third',r.ROOT]
assert not r.idle(active,jobs,rows,100)
active['candidate']={'sha':'sealed'}
assert r.idle(active,jobs,rows,100)
for lock in ['@版本管理','@发布','dist','android/AndroidManifest.xml','README.md']:
 rows['c'][4]=[lock]
 assert not r.idle(active,jobs,rows,100)
del rows['b'],rows['c']
assert not r.idle(active,jobs,rows,100)
`]);
});

for(const mode of ['push','reconcile','wake','lost','commit','drift','deliver']){
 test('unattended release guards '+mode,t=>{
  const {call,write,run,git,wait,ready}=repo(t);
  ready('a');
  const id=wait('a').batch;
  write('android/AndroidManifest.xml','new');
  call('a','freeze',id,'ship');
  call('a','regress',id);
  write('work/passed','ok');
  for(const root of ['','work/ship/src/']){
   write(root+'dist/Codex-LAN.apk','apk');
   write(root+'dist/Codex-LAN.sha256','test');
  }
  call('a','seal',id,'a');
  write('README.md','change');
  git('add','a','android/AndroidManifest.xml','README.md');
  call('a','preflight',id);
  if(['push','commit','drift','deliver'].includes(mode)){
   git('init','--bare','-q','-b','main','work/origin.git');
   git('remote','add','origin','work/origin.git');
   git('push','-q','origin','main');
  }
  if(['push','reconcile'].includes(mode))git('commit','-qm','demo');
  run('python',['-B','-c',`
import sys
sys.path.insert(0,"tools/agent")
import recovery as r
mode='${mode}'
s=r.status()
a=s['active']
base=a['candidate']['base']
commit=r.head()
remote=[commit if mode=='reconcile' else base]
r.lan.remote_main=lambda:r.git('ls-remote','origin','refs/heads/main').split()[0] if mode in ('push','commit','drift','deliver') else remote[0]
r.batch.board_turns=lambda details:{a['leader']:['stamp',1,None,0,['@版本管理','@发布']]}
r.idle=lambda *args:True
events=[]
publish=r.publish
def push(c,locked,background=True):
 assert c==r.head()
 publish(c,locked,background)
 events.append('push')
 remote[0]=c
def wake(*args):
 events.append('wake')
 if mode=='lost':raise TimeoutError()
r.publish=push
r.wake=wake
if mode in ('commit','drift','deliver'):
 report=r.review(r.argparse.Namespace(batch=a['id'],diff=False))
 approval=dict(tree=report['tree'],message='verified')
 if mode=='drift':
  r.Path("README.md").write_text("other")
  r.git("add","README.md")
  try:r.recover(s,a,None,False,approval)
  except ValueError:pass
  else:raise AssertionError()
  assert not events and r.head()==base and r.lan.remote_main()==base
  sys.exit()
 if mode=='deliver':
  args=r.argparse.Namespace(batch=a['id'],commit_tree=report['tree'],message='verified')
  try:r.deliver(args)
  except ValueError:pass
  else:raise AssertionError()
  r.update(a,lambda live:live['active'].update(wakeSent=1,wakeAttempt=1))
  r.deliver(args)
 else:
  assert r.recover(s,a,None,False,approval)=='commit'
 assert r.git('rev-parse','HEAD^{tree}')==report['tree']
 assert r.git('rev-parse','HEAD^')==base and r.lan.remote_main()==r.head()
 assert not r.git('diff','--cached','--name-only') and events==['push']
 assert r.status()['jobs']['a']['result']['background']==(mode=='commit')
 sys.exit()
if mode=='push':
 try:r.recover(s,a,base,False)
 except ValueError:pass
 else:raise AssertionError()
 assert not events
for attempt in range(2):
 try:r.recover(s,a,commit if mode=='push' else None,mode in ('wake','lost'))
 except (TimeoutError,ValueError):pass
assert events==dict(push=['push'],reconcile=[],wake=['wake'],lost=['wake'])[mode]
live=r.status()
if mode=='lost':assert live['active']['paused']=='check_wake'
elif mode=='wake':assert live['active']['wakeSent']
else:assert live['jobs']['a']['result']['local']==mode
`]);
 });
}

test('overlap, stale owner, takeover, changed HEAD and path escapes fail closed',t=>{
 const {run,git,call,bad,ready,wait}=repo(t);
 assert.match(bad('a','ready','x','../x','--group','g','--check','smoke'),/Unsafe/);
 ready('a');ready('b','a');
 const lead=wait('a');
 assert.deepEqual(Object.keys(lead.jobs),['a']);
 run('python',['-c', "import sqlite3,json; c=sqlite3.connect('work/cls-batches/lan.db'); s=json.loads(c.execute('select body from queue').fetchone()[0]);s['active']['seen']=0;c.execute('update queue set body=?',(json.dumps(s),));c.commit()"]);
 assert.equal(wait('b').state,'review');
 const next=call('b','recover',lead.batch,'--reviewed');
 assert.notEqual(next.id,lead.batch);
 assert.match(bad('a','inspect',lead.batch),/Stale batch/);
 git('add','a');git('commit','-qm','overlap');
 assert.match(bad('b','inspect',next.id),/Overlapping/);
});

test('LAN snapshot requires regression, every feature, ordered receipt, artifact and exact pushed scope',t=>{
 const {write,git,call,bad,ready,wait}=repo(t);
 ready('a');ready('b');
 const id=wait('a').batch;
 write('android/AndroidManifest.xml','new');
 call('a','freeze',id,'candidate');
 assert.match(bad('a','seal',id,'a','b'),/regress/);
 const plan=['device-plan','--batch',id,'--publish','--transport','1','3'];
 assert.match(bad('a',...plan),/tested/);
 call('a','regress',id);
 assert.deepEqual(call('a',...plan).files,['@发布','@设备/transport-1','@设备/transport-3']);
 assert.deepEqual(call('a',...plan,'--ordered'),{files:['@发布','@设备/transport-1'],later:['@设备/transport-3'],checked:false});
 assert.match(bad('a',...plan,'--ordered','--check'),/one transport/);
 assert.match(bad('b',...plan),/Leader/);
 assert.match(bad('a',...plan,'--check'),/registration/);
 assert.match(bad('a','seal',id,'a'),/every feature/);
 const artifact='work/candidate/src/dist/Codex-LAN.apk';
 write(artifact,'apk');
 assert.match(bad('a','seal',id,'a','b'),/incomplete/);
 write('work/passed','ok');
 call('a','seal',id,'a','b');
 write(artifact,'bad');
 assert.match(bad('a','finish',id),/different APK/);
 write(artifact,'apk');write('dist/Codex-LAN.apk','apk');
 for(const root of ['','work/candidate/src/'])write(root+'dist/Codex-LAN.sha256','test');
 write('README.md','change');
 git('add','a','b','README.md','android/AndroidManifest.xml','c');
 assert.match(bad('a','preflight',id),/staged scope/);
 git('restore','--staged','c');
 call('a','preflight',id);
 git('commit','-qm','batch');
 git('update-ref','refs/remotes/origin/main','HEAD');
 call('a','finish',id);
 assert.equal(wait('b').state,'done');
});

test('pause wakes waiters, reviewed rebuild preserves unsealed record',t=>{
 const {call,bad,ready,wait}=repo(t);
 ready('a');ready('b');
 const id=wait('a').batch;
 call('a','freeze',id,'first');
 assert.match(bad('b','pause',id,'handoff'),/Leader only/);
 call('a','pause',id,'handoff');
 const notice=call('b','wait','b','--seconds','2');
 assert.equal(notice.state,'review');
 assert.equal(notice.reason,'handoff');
 assert.equal(notice.phase,'frozen');
 assert.match(bad('a','inspect',id),/Paused/);
 assert.match(bad('b','recover',id,'--reviewed'),/Candidate/);
 const next=call('b','recover',id,'--reviewed','--rebuild');
 assert.equal(next.superseded.folder,'first');
 assert.equal(next.candidate,undefined);
 assert.match(bad('a','reject',id,'a'),/Stale/);
});

test('only a confirmed, released turn allows early election and old commands are fenced',t=>{
 const {run,ready}=repo(t);
 ready('a');ready('b');ready('c');
 run('python',['-B','-c',`
import argparse,sys,os
sys.path.insert(0,"tools/agent")
import release as r
b=r.batch
owner=b.who()
def wait(n):
 os.environ['CODEX_THREAD_ID']=n
 return r.wait(argparse.Namespace(cmd="wait",name=n,seconds=0,window=0))
old=["turn",1,None,0,[]]
def turns():
 return {b.who():["other",1,None,0,[]],owner:old}
b.lifecycle=turns
first=wait('a')
assert wait('b')['state']=='member'
old[:]=['turn',0,'超时',0,[]]
assert wait('b')['state']=='member'
old[:]=['new',0,'本轮结束',0,[]]
assert wait('b')['state']=='member'
old[:]=['turn',0,'本轮结束',1,[]]
assert wait('b')['state']=='member'
old[:]=['turn',0,'中断或关闭',0,['@发布']]
assert wait('b')['state']=='member'
old[4]=[]
next=wait('b')
assert next['previous']==first['batch'] and next['batch']!=first['batch']
assert wait('c')['state']=='member'
assert wait('b')['batch']==next['batch']
try:b.run(argparse.Namespace(cmd='inspect',batch=first['batch']))
except ValueError as e:assert 'Stale' in str(e)
else:raise AssertionError()
`]);
});

test('auto handoff verifies pending commit and reconciles a later lost finish once',t=>{
 const {run,call,git,write,ready,wait}=repo(t);
 ready('a');ready('b');ready('c');
 const id=wait('a').batch;
 write('android/AndroidManifest.xml','new');
 call('a','freeze',id,'ship');
 call('a','regress',id);
 write('work/passed','ok');
 for(const root of ['','work/ship/src/']){
  write(root+'dist/Codex-LAN.apk','apk');
  write(root+'dist/Codex-LAN.sha256','test');
 }
 call('a','seal',id,'a','b','c');
 write('README.md','change');
 git('add','a','b','c','README.md','android/AndroidManifest.xml');
 call('a','preflight',id);
 git('commit','-qm','demo');
 const claim=(name,remote)=>JSON.parse(run('python',['-B','-c',`
import sys,argparse
sys.path.insert(0,"tools/agent")
import release as r
r.batch.departed=lambda a:True
r.remote_main=lambda:r.git("rev-parse","${remote}")
print(r.json.dumps(r.wait(argparse.Namespace(cmd="wait",name="${name}",seconds=0,window=0))))
`],name));
 write('dist/Codex-LAN.apk','bad');
 assert.equal(claim('b','HEAD^').state,'review');
 write('dist/Codex-LAN.apk','apk');
 const next=claim('b','HEAD^');
 assert.equal(next.previous,id);
 assert.equal(next.phase,'pending_push');
 git('update-ref','refs/remotes/origin/main','HEAD');
 const result=claim('c','HEAD');
 assert.equal(result.state,'reconciled');
 assert.equal(result.result.commit,git('rev-parse','HEAD').trim());
 assert.equal(wait('a').state,'done');
});

test('sealed handoff before commit, pending push and reviewed reconciliation',t=>{
 const {call,bad,ready,wait,git,write,run}=repo(t);
 const base=git('rev-parse','HEAD').trim();
 const remote=(id,ref,fail,...args)=>run('python',['-B','-c',
  "import sys;sys.path.insert(0,'tools/agent');import release;release.remote_main=lambda:'"+ref+"';release.main()",
  ...args],id,fail);
 ready('a');ready('b');
 const id=wait('a').batch;
 write('android/AndroidManifest.xml','new');
 call('a','freeze',id,'ship');
 call('a','regress',id);
 write('work/passed','ok');
 for(const root of ['','work/ship/src/']){
  write(root+'dist/Codex-LAN.apk','apk');
  write(root+'dist/Codex-LAN.sha256','test');
 }
 const seal=call('a','seal',id,'a','b');
 assert.match(bad('a','freeze',id,'replace'),/Sealed/);
 assert.match(bad('b','resume',id,'--reviewed'),/still active/);
 write('README.md','change');
 git('add','a','b','README.md','android/AndroidManifest.xml');
 call('a','preflight',id);
 call('a','pause',id,'approval');
 assert.equal(wait('b').phase,'pending_commit');
 assert.match(bad('b','recover',id,'--reviewed','--rebuild'),/Candidate/);
 git('add','c');
 assert.match(bad('b','resume',id,'--reviewed'),/staged scope/);
 git('restore','--staged','c');
 const next=JSON.parse(remote('b',base,false,'resume',id,'--reviewed'));
 assert.deepEqual(next.candidate,seal);
 assert.match(bad('a','finish',id),/Stale/);
 git('commit','-qm','release');
 const commit=git('rev-parse','HEAD').trim();
 call('b','pause',next.id,'push');
 assert.match(remote('a',commit,true,'resume',next.id,'--reviewed'),/Remote main moved/);
 const pending=JSON.parse(remote('a',base,false,'resume',next.id,'--reviewed'));
 assert.equal(pending.phase,'pending_push');
 git('update-ref','refs/remotes/origin/main','HEAD');
 const cmd=['reconcile',pending.id,'--commit',commit,'--reviewed'];
 assert.match(remote('c',base,true,...cmd),/Remote main differs/);
 assert.match(bad('c',...cmd),/origin/);
 write('dist/Codex-LAN.apk','drift');
 assert.match(remote('c',commit,true,...cmd),/different APK/);
 write('dist/Codex-LAN.apk','apk');
 const done=JSON.parse(remote('c',commit,false,...cmd));
 assert.equal(done.result.commit,commit);
 assert.deepEqual(done.result.candidate,seal);
 assert.equal(wait('b').state,'done');
 assert.match(remote('c',commit,true,...cmd),/Review current batch/);
});
test('short compatible intent waits only until ready, withdrawn or capped',t=>{
 const {call,ready,wait,bad,run}=repo(t);
 const hint=(file,group='phone')=>call('b','intent',file,'--group',group,'--eta','45');
 assert.match(bad('b','intent','b','--group','phone','--eta','46'),/ETA/);
 hint('b');
 ready('a');
 assert.ok(wait('a').remaining>0);
 run('python',['-B','-c',`
import sys,argparse
sys.path.insert(0,'tools/agent')
import release as r
s=r.batch.run(argparse.Namespace(cmd='status'))
at=s['jobs']['a']['at']
for i in s['intents'].values(): i['until']=at+80
assert r.batch.tick(s,argparse.Namespace(name='a',window=0),at+45)['state']=='leader'
`]);
 ready('b');
 assert.deepEqual(Object.keys(wait('a').jobs),['a','b']);
 assert.deepEqual(call('b','status').intents,{});
});
test('withdrawn, overlapping and unrelated forecasts cannot stall the leader',t=>{
 const {call,ready,wait}=repo(t);
 call('b','intent','b','--group','phone','--eta','45');
 call('b','withdraw');
 call('c','intent','c','--group','other','--eta','45');
 call('d','intent','a','--group','phone','--eta','45');
 ready('a');
 assert.equal(wait('a').state,'leader');
});
test('isolated preparation cannot certify a candidate, join a batch or use peer files',t=>{
 const {call,ready,wait,bad,write}=repo(t);
 ready('a');
 const {batch}=wait('a');
 assert.match(bad('b','prepare','bad','a'),/Overlapping/);
 assert.deepEqual(call('b','prepare','early','b').official,false);
 assert.equal(call('a','status').active.candidate,undefined);
 assert.match(bad('a','prepare','own','b'),/before joining/);
 write('tools/agent/kit.py','from pathlib import Path\nPath("b").write_text("changed")');
 assert.match(bad('b','prepare','drift','b','tools/agent/kit.py'),/Working file changed/);
 assert.equal(call('a','status').active.id,batch);
});
test('release timeline separates queue, nested checks, missing markers and failures',t=>{
 const {call,ready,wait,bad,run}=repo(t);
 ready('a'); const id=wait('a').batch;
 const mark=(...args)=>run('python',['-B','tools/agent/timing.py',...args]);
 mark('begin','build');
 assert.match(bad('a','regress',id),/Freeze/);
 mark('end','build');
 mark('begin','approval');
 call('a','reject',id,'a');
 const result=call('a','timeline','a');
 assert.ok(result.events.some(e=>e.stage==='regress'&&e.outcome==='failed'));
 assert.ok(result.events.some(e=>e.stage==='build'&&e.outcome==='marked'));
 assert.deepEqual(result.openStages,['approval']);
 assert.ok(result.queueSeconds>=0 && result.unclassified>=0);
 assert.deepEqual(call('a','timeline','a'),result);
 run('python',['-B','-c',`
import sys
sys.path.insert(0,"tools/agent")
import timing
with timing.database() as db:
 import time
 n=time.time()
 db.executemany('INSERT INTO spans VALUES(?,?,?,?,?)',[('x','first',n-100,n-20,'ok'),('x','nested',n-70,n-40,'ok')])
r=timing.report('x',n-110,n)
assert r['unclassified']==30 and len(r['longStages'])==1
`]);
});
test('timed build requires tested snapshot, verifies fresh artifact and reports phase',t=>{
 const {write,git,call,bad,ready,wait}=repo(t);
 write('build.ps1','param($Sdk)\nNew-Item -ItemType Directory -Force "$PSScriptRoot/dist" | Out-Null\nSet-Content "$PSScriptRoot/dist/Codex-LAN.apk" test');
 git('add','build.ps1');git('commit','-qm','test build');
 ready('a');
 const id=wait('a').batch;
 call('a','freeze',id,'verify');
 assert.match(bad('a','build',id,'--sdk','.'),/tested/);
 call('a','regress',id);
 assert.match(call('a','build',id,'--sdk','.').built,/^[0-9a-f]{64}$/);
 assert.ok(call('a','timeline','a').events.some(e=>e.stage==='build'&&e.outcome==='ok'));
});
