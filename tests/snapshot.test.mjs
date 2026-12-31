import {test} from 'node:test';
import assert from 'node:assert/strict';
import {spawnSync} from 'node:child_process';
import {copyFileSync,existsSync,mkdirSync,mkdtempSync,readFileSync,rmSync,unlinkSync,writeFileSync} from 'node:fs';
import {join} from 'node:path';
import {tmpdir} from 'node:os';

test('release snapshots isolate the baseline, detect drift and reject unrelated staging',t=>{
 const cwd=mkdtempSync(join(tmpdir(),'snapshot test '));
 t.after(()=>rmSync(cwd,{recursive:true,force:true}));
 const file=p=>join(cwd,p),write=(p,data)=>writeFileSync(file(p),data);
 const script='tools/agent/snapshot.py';
 mkdirSync(file('tools/agent'),{recursive:true});
 copyFileSync(new URL('../'+script,import.meta.url),file(script));
 const env={...process.env,GIT_CONFIG_GLOBAL:file('empty-gitconfig'),GIT_CONFIG_NOSYSTEM:'1'};
 for(const k of ['GIT_DIR','GIT_WORK_TREE','GIT_INDEX_FILE','GIT_COMMON_DIR'])delete env[k];
 const run=(cmd,...args)=>spawnSync(cmd,args,{cwd,encoding:'utf8',env});
 const ok=r=>assert.equal(r.status,0,r.stderr);
 const git=(...args)=>ok(run('git','-c','user.name=Test','-c','user.email=test@example.invalid','-c','core.hooksPath=disabled',...args));
 const snap=(...args)=>run('python',script,...args);
 git('init','-q');
 write('.gitignore','work/\n.local/\n');
 write('a','base');write('b','base');write('old','base');
 git('add','.');git('commit','-qm','base');
 mkdirSync(file('.local'));write('.local/iroh.enabled','');write('.local/ignored','private');
 write('a','own');write('b','other');write('new','own');unlinkSync(file('old'));
 for(const key of ['../outside','missing','.local/ignored','tools']){
  assert.notEqual(snap('create','bad',key).status,0);
 }
 ok(snap('create','first','a','new','old'));
 ok(snap('create','second','b'));
 assert.notEqual(snap('create','first','b').status,0);
 const src='work/first/src/';
 assert.equal(readFileSync(file(src+'b'),'utf8'),'base');
 assert.equal(readFileSync(file(src+'new'),'utf8'),'own');
 assert.ok(!existsSync(file(src+'old'))&&!existsSync(file(src+'.local/ignored')));
 assert.ok(existsSync(file(src+'.local/iroh.enabled')));
 assert.equal(run('git','diff','--cached','--name-only').stdout,'');
 git('add','a','old','new');
 ok(snap('verify','first','--staged'));
 git('add','b');
 assert.match(snap('verify','first','--staged').stderr,/Staged/);
 write('a','drift');assert.match(snap('verify','first').stderr,/Working file/);write('a','own');
 write('work/second/src/b','unexpected');
 assert.match(snap('verify','second').stderr,/Snapshot input/);
 git('commit','-qm','other');
 assert.match(snap('verify','first').stderr,/HEAD changed/);
});
