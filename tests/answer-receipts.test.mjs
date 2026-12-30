import test from 'node:test';
import assert from 'node:assert/strict';
import {DatabaseSync} from 'node:sqlite';
import {answerOnce,answerReceipts} from '../desktop/answer-receipts.mjs';
import {batch} from '../desktop/answers.mjs';
import {withQuestion} from '../desktop/overview.mjs';

test('同一问题并发提交、回包丢失和重连，回执只认首次成功设备',async t=>{
 const db=new DatabaseSync(':memory:');
 t.after(()=>db.close());
 db.exec('CREATE TABLE sent(id TEXT PRIMARY KEY,stamp TEXT,result TEXT)');
 const ledger=answerReceipts(db),locks=new Set();
 const item={id:'q',type:'agentMessage',questions:[{title:'颜色'}]};
 const history={prepare:()=>({get:()=>({item_json:JSON.stringify(item)})})};
 const m={id:'thread',turn:'turn',status:'completed'};
 const key=batch(m.id,m.turn,'async',item.id,item.questions).key;
 assert.equal(withQuestion(history,m,'idle',ledger.done),'input');
 let release,calls=0;
 const wait=new Promise(resolve=>{release=resolve});
 const submit=device=>answerOnce(locks,m.id,async()=>{
  if(ledger.done(key))return 409;
  calls++;await wait;ledger.save(key,device);throw Error('offline');
 },()=>423);
 const first=submit('phone');
 assert.equal(await submit('tablet'),423);
 assert.equal(ledger.status(key,'tablet'),'');
 release();await assert.rejects(first,/offline/);
 assert.equal(await submit('tablet'),409);
 assert.equal(calls,1);
 const restored=answerReceipts(db);
 assert.equal(restored.status(key,'phone'),'mine');
 assert.equal(restored.status(key,'tablet'),'other');
 assert.equal(restored.status('invalid','phone'),'');
 assert.equal(withQuestion(history,m,'idle',restored.done),'idle');
 assert.equal(withQuestion(history,m,'approval',restored.done),'approval');
 assert.equal(withQuestion(history,m,'input',restored.done),'input');
 item.id='new';
 assert.equal(withQuestion(history,m,'idle',restored.done),'input');
});
test('失败释放锁，不影响其他会话或后续提交',async()=>{
 const locks=new Set(['other']);
 await assert.rejects(answerOnce(locks,'t',async()=>{throw Error('lost')},()=>423));
 assert.equal(await answerOnce(locks,'t',async()=>200,()=>423),200);
 assert.deepEqual([...locks],['other']);
});
