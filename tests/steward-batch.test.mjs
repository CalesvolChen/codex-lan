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
 for(const name of [cli,'tools/agent/snapshot.py','skills/cls/scripts/batch.py']){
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
 call('a','regress',id);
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
