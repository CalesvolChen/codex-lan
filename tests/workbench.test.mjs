import test from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import path from 'node:path';
import os from 'node:os';
import {execFileSync} from 'node:child_process';
import {workbench} from '../desktop/workbench.mjs';
import {guestAllowed} from '../desktop/access.mjs';

function fixture(t){
 const base=fs.realpathSync.native(fs.mkdtempSync(path.join(os.tmpdir(),'desk-')));
 t.after(()=>fs.rmSync(base,{recursive:true,force:true}));
 const call=(op,b={},check=()=>{})=>workbench(base,base,{op,...b},check);
 const git=(...args)=>execFileSync('git',args,{cwd:base,windowsHide:true,encoding:'utf8'});
 return {base,call,git};
}

test('editor checks revision, preserves UTF-8 bytes and never overwrites a destination',async t=>{
 const {call}=fixture(t);
 const f={path:'a.txt',data:'\ufeff测试\r\n'};
 const old=await call('create',f);
 assert.equal((await call('open',f)).data,f.data);
 await assert.rejects(call('create',f));
 const next=await call('save',{...f,stamp:old.stamp,data:'changed'});
 for(const op of ['save','move','delete'])assert.ok((await call(op,{...f,stamp:old.stamp,to:'b.txt'})).conflict);
 await call('create',{path:'b.txt',data:'safe'});
 await assert.rejects(call('move',{...f,...next,to:'b.txt'}));
 await call('move',{...f,...next,to:'c.txt'});
 await call('delete',{path:'c.txt',stamp:next.stamp});
 assert.equal((await call('open',{path:'b.txt'})).data,'safe');
});
test('pairing grants, protected names, hard links and revoked capabilities',async t=>{
 const {call,base}=fixture(t);
 assert.equal(guestAllowed('/workbench',1,{}),false);
 assert.equal(guestAllowed('/workbench',2,{}),true);
 for(const name of ['../test','.env','.git/config','keys.json','id_rsa','private/file','a.txt:stream','file.pem','CON','file.']){
  for(const op of ['create','open','patch'])await assert.rejects(call(op,{path:name,data:'',staged:false}));
 }
 fs.writeFileSync(path.join(base,'.env'),'private');
 fs.linkSync(path.join(base,'.env'),path.join(base,'alias.txt'));
 await assert.rejects(call('open',{path:'alias.txt'}));
 await assert.rejects(call('create',{path:'ok.txt',data:''},()=>{throw Error('revoked')}));
 assert.equal(fs.existsSync(path.join(base,'ok.txt')),false);
 assert.ok((await call('screen')).offline);
});
test('Git operations use exact paths, check stale changes and protect the entire staged set',async t=>{
 const {call,git,base}=fixture(t);
 git('init','-q','-b','main');
 git('config','user.name','Local Test');git('config','user.email','test@example.invalid');
 git('config','commit.gpgsign','false');
 const item={path:'a[1].txt',staged:false};
 const write=(name,text)=>fs.writeFileSync(path.join(base,name),text);
 write(item.path,'first');write('a1.txt','other');
 const first=await call('patch',item);
 write(item.path,'second');
 assert.ok((await call('stage',{...item,stamp:first.stamp})).conflict);
 const stage=async()=>call('stage',{...item,stamp:(await call('patch',item)).stamp});
 await stage();assert.equal(git('diff','--cached','--name-only').trim(),item.path);
 const staged={...item,staged:true};
 await call('unstage',{...staged,stamp:(await call('patch',staged)).stamp});
 assert.equal(git('diff','--cached','--name-only'),'');
 await stage();
 const commit={message:'sample',stamp:(await call('summary')).stamp};
 write('.env','protected');git('add','--','.env');
 await assert.rejects(call('commit',commit));
 git('rm','--cached','.env');
 await call('commit',commit);
 await call('branch',{name:'feature/sample'});
 assert.match((await call('refs')).data,/feature\/sample/);
 assert.match((await call('trees')).data,/main/);
 assert.match((await call('log',{offset:0})).data,/sample/);
});
test('only the selected server diff hunk is staged or reversed',async t=>{
 const {call,git,base}=fixture(t);
 git('init','-q','-b','main');
 const f={path:'notes.txt',staged:false};
 const lines=Array.from({length:24},(_,i)=>'line '+i);
 const write=()=>fs.writeFileSync(path.join(base,f.path),lines.join('\n')+'\n');
 write();git('add','notes.txt');
 git('-c','user.name=Test','-c','user.email=test@example.invalid','-c','commit.gpgsign=false','commit','-qm','base');
 lines[0]='first';lines[22]='last';write();
 const patch=await call('patch',f);
 assert.equal(patch.hunks.length,2);
 await call('stage',{...f,stamp:patch.stamp,hunk:1});
 assert.match(git('diff','--cached'),/\+last/);
 assert.doesNotMatch(git('diff','--cached'),/\+first/);
 await call('stage',{...f,stamp:(await call('patch',f)).stamp});
 f.staged=true;
 await call('unstage',{...f,stamp:(await call('patch',f)).stamp,hunk:1});
 assert.match(git('diff','--cached'),/\+first/);
 assert.doesNotMatch(git('diff','--cached'),/\+last/);
});
