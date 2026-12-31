import test from 'node:test';
import assert from 'node:assert/strict';
import {mkdtempSync,writeFileSync,rmSync} from 'node:fs';
import {join} from 'node:path';
import {tmpdir} from 'node:os';
import {registry} from '../desktop/devices.mjs';
import {permissions,guestAllowed} from '../desktop/access.mjs';
import {groups} from '../desktop/overview.mjs';

const projects=['a','b'].map(id=>({id,name:'same',rootPaths:[id]}));
function setup(t){
 const root=mkdtempSync(join(tmpdir(),'codex-access-'));
 t.after(()=>rmSync(root,{recursive:true,force:true}));
 const file=name=>join(root,name);
 writeFileSync(file('device'),JSON.stringify([{id:'old',review:true}]));
 return file;
}
test('system name, alias and reset survive reconnect without replacing authorization',t=>{
 const file=setup(t),reg=registry(file),old=reg.byId('old');
 reg.rename('old','Tablet');
 reg.rename('old','书房\t平板',true);
 reg.rename('old','New tablet');
 assert.equal(reg.byId('old'),old);
 assert.equal(reg.guests()[0].name,'书房 平板');
 const restored=registry(file);
 restored.rename('old','',true);
 assert.equal(restored.byId('old').name,'New tablet');
 assert.equal(restored.byId('old').role,'guest');
 restored.add('sample','model',true,'My phone');
 assert.equal(restored.find('sample').name,'My phone');
});
test('mobile names belong to one pairing, with model and desktop override',t=>{
 const file=setup(t),reg=registry(file);
 reg.rename('old','Tablet');
 assert.equal(reg.profile('old','T1','Office').display,'Office · T1');
 reg.rename('old','Desktop',true);
 assert.equal(reg.guests()[0].name,'Desktop · T1');
 reg.rename('old','',true);
 assert.equal(registry(file).profile('old').display,'Office · T1');
 assert.equal(reg.profile('old','T1','').display,'Tablet · T1');
 assert.equal(reg.profile('old','Tablet').display,'Tablet');
});
test('marketing names replace internal models without duplicate labels',t=>{
 const reg=registry(setup(t));
 reg.rename('old','Xiaomi 15 Pro');
 assert.equal(reg.profile('old','2410DPN6CC').display,'Xiaomi 15 Pro');
 assert.equal(reg.profile('old','2410DPN6CC','主力机').display,'主力机 · Xiaomi 15 Pro');
 assert.equal(reg.profile('old','24091RPADC','书房').display,'书房 · Xiaomi Pad 7 Pro');
});
test('legacy approvals do not migrate to admin and no secret appears in the catalog',t=>{
 const reg=registry(setup(t));
 assert.equal(reg.byId('old').review,false);
 reg.add('sample','phone',true);
 assert.equal(reg.find('sample').role,'admin');
 assert.deepEqual(permissions(reg,projects).summary().devices.map(d=>d.id),['old']);
 assert.equal(JSON.stringify(permissions(reg,projects).summary()).includes('hash'),false);
});
test('independent device grants, revision conflicts, atomic rejection, persistence and revocation',t=>{
 const file=setup(t),reg=registry(file);
 reg.add('phone','phone',false);
 const id=reg.find('phone').id,read=()=>permissions(reg,projects);
 const initial=read().summary().revision;
 const change=(device,project,level)=>({device,project,level});
 const write=(...changes)=>read().update({revision:read().summary().revision,changes});
 assert.equal(write(change(id,'a',1),change('old','b',3)),400);
 assert.equal(read().level(reg.byId(id),'a'),0);
 assert.equal(write(change(id,'a',1),change(id,'b',2),change('old','b',1)),200);
 assert.equal(read().update({revision:initial,changes:[change(id,'a',0)]}),409);
 assert.equal(read().level(reg.byId('old'),'a'),0);
 assert.equal(read().level(reg.byId('old'),'b'),1);
 assert.equal(read().level(reg.byId(id),'b'),2);
 assert.equal(permissions(registry(file),projects).level(reg.byId(id),'a'),1);
 assert.equal(permissions(reg,[{id:'a',rootPaths:['other']}]).level(reg.byId(id),'a'),0);
 assert.equal(write(change(id,'a',0)),200);
 assert.deepEqual([...read().shared],['b']);
 reg.role(id,true);
 assert.equal(write(change(id,'a',2)),400);
 reg.role(id,false);
 assert.equal(read().level(reg.byId(id),'b'),0);
 reg.remove('old');
 assert.equal(read().shared.size,0);
});
test('restricted devices default deny and cannot acquire approval or arbitrary file access',()=>{
 for(const path of ['/access','/archive','/mark','/control','/decision','/answer','/chunk','/media','/review','/inventory','/handoff','/queue','/action','/future'])
  assert.equal(guestAllowed(path,2,{}),false,path);
 for(const path of ['/send','/create']){
  assert.equal(guestAllowed(path,1,{}),false);
  assert.equal(guestAllowed(path,2,{files:[]}),true);
  assert.equal(guestAllowed(path,2,{files:[{}]}),false);
 }
 for(const path of ['/history','/stream','/text']){
  assert.equal(guestAllowed(path,0,{}),false);
  assert.equal(guestAllowed(path,1,{}),true);
 }
 assert.throws(()=>groups(()=>{throw Error('offline')},true));
});
