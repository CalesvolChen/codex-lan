import test from 'node:test';
import assert from 'node:assert/strict';
import {DatabaseSync} from 'node:sqlite';
import {recentColumns} from '../desktop/overview.mjs';

test('desktop recency wins over execution updates and falls back by precision',()=>{
 const d=new DatabaseSync(':memory:');
 d.exec(`CREATE TABLE threads(recency_at_ms,recency_at,updated_at_ms,updated_at,created_at_ms,created_at);
 INSERT INTO threads VALUES(1010,1,9000,9,110,0),(NULL,2,9000,9,NULL,1),
 (NULL,NULL,3001,3,NULL,2),(NULL,NULL,NULL,4,NULL,NULL)`);
 const read=d.prepare('SELECT '+recentColumns(d)+' FROM threads ORDER BY recencyAt DESC');
 const rows=()=>read.all().map(r=>[r.recencyAt,r.createdAt]);
 assert.deepEqual(rows(),[[4000,0],[3001,2000],[2000,1000],[1010,110]]);
 d.exec('UPDATE threads SET updated_at_ms=20000 WHERE recency_at=1');
 assert.equal(rows().at(-1)[0],1010);
 d.close();
});

test('legacy schema uses updated seconds without querying absent columns',()=>{
 const d=new DatabaseSync(':memory:');
 d.exec('CREATE TABLE threads(updated_at); INSERT INTO threads VALUES(7)');
 const row=d.prepare('SELECT '+recentColumns(d)+' FROM threads').get();
 assert.deepEqual([row.recencyAt,row.createdAt],[7000,0]);
 d.close();
});
