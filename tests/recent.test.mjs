import test from 'node:test';
import assert from 'node:assert/strict';
import {DatabaseSync} from 'node:sqlite';
import {recentMessageTime} from '../desktop/overview.mjs';

test('recent order follows user messages including steering within a turn',()=>{
 const d=new DatabaseSync(':memory:');
 d.exec('CREATE TABLE thread_items(thread_id,turn_id,rollout_ordinal,item_type,created_at_ms)');
 const add=d.prepare('INSERT INTO thread_items VALUES(?,1,?,?,?)');
 const time=recentMessageTime(d);
 assert.equal(time('a'),0);
 add.run('a',1,'userMessage',100);
 add.run('b',1,'userMessage',200);
 add.run('a',2,'commandExecution',300);
 add.run('a',3,'agentMessage',400);
 assert.deepEqual(['a','b'].map(time),[100,200]);
 add.run('a',4,'userMessage',500);
 assert.deepEqual(['a','b'].map(time),[500,200]);
 d.close();
});
