import {test} from 'node:test';
import assert from 'node:assert/strict';
import {DatabaseSync} from 'node:sqlite';
import {related} from '../desktop/mobile.mjs';

test('file browser stays inside the selected thread even for legacy project and date filters',()=>{
 const db=new DatabaseSync(':memory:');
 try{
  db.exec("CREATE TABLE thread_items(thread_id,rollout_ordinal,created_at_ms,item_json,item_type)");
  const insert=db.prepare("INSERT INTO thread_items VALUES (?,?,?,'{}','userMessage')");
  insert.run('other',1,5);
  for(let n=1;n<=121;n++)insert.run('one',n,n);
  const page=offset=>related((name,run)=>run(db),{id:'one',title:'example'},
   {scope:'project',since:999,offset},'',()=>[{name:'doc.txt',size:1}]);
  const first=page(0),last=page(first.next);
  assert.equal(first.rows.length,120);
  assert.ok(first.rows.every(row=>row.id==='one'));
  assert.equal(first.rows[0].pos,121);
  assert.deepEqual(last.rows.map(row=>row.pos),[1]);
  assert.equal(last.next,null);
 }finally{db.close();}
});
