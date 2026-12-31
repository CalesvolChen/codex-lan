import {test} from 'node:test';
import assert from 'node:assert/strict';
import {DatabaseSync} from 'node:sqlite';
import {spawnSync} from 'node:child_process';
import {mkdtempSync,rmSync} from 'node:fs';
import {tmpdir} from 'node:os';
import {join} from 'node:path';
import {deliveries} from '../desktop/health.mjs';

for(const create of [false,true])test('crash boundary and late receipt: '+(create?'create':'send'),async t=>{
 const dir=mkdtempSync(join(tmpdir(),'lan-dispatch-'));
 const path=join(dir,'test.sqlite');
 t.after(()=>rmSync(dir,{recursive:true,force:true}));
 const child=spawnSync(process.execPath,['--input-type=module','-e',`
  import {DatabaseSync} from 'node:sqlite';
  import {deliveries} from '${new URL('../desktop/health.mjs',import.meta.url).href}';
  const db=new DatabaseSync(process.argv[1]);
  db.exec('CREATE TABLE sent(id TEXT PRIMARY KEY,stamp TEXT,result TEXT)');
  const d=deliveries(db);
  d.begin('before','stamp','owner',${create},'a');
  d.begin('during','stamp','owner',${create},'b');
  d.dispatch('during','b');
  d.begin('legacy','stamp','owner',${create});
  process.exit(19);
 `,path]);
 assert.equal(child.status,19,child.stderr.toString());
 const db=new DatabaseSync(path);
 try{
  const d=deliveries(db);
  d.recover();d.recover();
  assert.equal(d.status('before','owner').state,'unknown');
  d.begin('before','stamp','owner',create,'retry');
  assert.throws(()=>d.dispatch('before','a'));
  d.dispatch('before','retry');
  assert.throws(()=>d.dispatch('before','retry'));
  assert.equal(d.status('legacy','owner').state,'pending');
  d.abandon('during','b');
  assert.equal(d.status('during','owner').state,'pending');
  assert.throws(()=>d.begin('during','stamp','owner',create,'dup'));
  await d.reconcile('during','other',()=>assert.fail());
  await d.reconcile('during','owner',()=>({}));
  assert.equal(d.status('during','owner').state,'pending');
  await d.reconcile('during','owner',key=>{
   assert.equal(key,'b');return {id:'thread',turn:'turn1'};
  });
  assert.deepEqual(d.status('during','owner'),{state:'delivered',turn:'turn1',...(create?{id:'thread'}:{})});
  await d.reconcile('during','owner',()=>assert.fail());
  d.recover();
  assert.equal(d.status('during','owner').turn,'turn1');
 }finally{db.close()}
});
