import test from 'node:test';
import assert from 'node:assert/strict';
import {mkdtempSync,mkdirSync,writeFileSync,rmSync} from 'node:fs';
import {tmpdir} from 'node:os';
import {join} from 'node:path';
import {guestAllowed} from '../desktop/access.mjs';
import {projectRoot,review} from '../desktop/library.mjs';

test('a project reader can inspect artifacts while only developers can change state',()=>{
 for(const level of [0,1,2]){
  for(const path of ['history','files','attachments','media','turnfiles','review','text','tasks','stream','usage','goal','modes','selection'])
   assert.equal(guestAllowed('/'+path,level,{}),level>0,path);
  for(const path of ['send','create','answer','decision','chunk','dictate','action','inventory','control','queue','reading','handoff','archive','mark','predict'])
   assert.equal(guestAllowed('/'+path,level,{}),level===2,path);
  assert.equal(guestAllowed('/selection',level,{base:null}),level===2);
  for(const op of ['take','unknown'])assert.equal(guestAllowed('/queue',level,{op}),false);
  for(const path of ['access','project','quota','unknown'])assert.equal(guestAllowed('/'+path,level,{}),false);
 }
});
test('resolve nested working directories and expose build outputs within the registered root only',async t=>{
 const temp=mkdtempSync(join(tmpdir(),'rights-'));
 t.after(()=>rmSync(temp,{recursive:true,force:true}));
 const root=join(temp,'app'),sub=join(root,'dist'),other=join(temp,'app2');
 mkdirSync(sub,{recursive:true});mkdirSync(other);
 const projects=[{id:'p',rootPaths:[root]}];
 assert.equal(projectRoot(sub,projects),root);
 assert.equal(projectRoot(other,projects),undefined);
 assert.equal(projectRoot(sub,[]),undefined);
 for(const name of ['app.apk','model.bin','.env','key.pem','credentials.json'])writeFileSync(join(sub,name),'artifact');
 const page=await review(root,{op:'tree',path:'dist'});
 assert.deepEqual(page.rows.map(r=>r.path).sort(),['dist/app.apk','dist/model.bin']);
 for(const path of ['../app2/data','dist/.env','dist/key.pem','dist/credentials.json'])
  await assert.rejects(review(root,{op:'preview',path}));
 await assert.rejects(review(root,{op:'write',path:'dist/app.apk'}));
 assert.equal((await review(root,{op:'preview',path:'dist/app.apk'})).data,Buffer.from('artifact').toString('base64'));
});
