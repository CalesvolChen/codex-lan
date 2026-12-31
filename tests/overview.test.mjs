import test from 'node:test';
import assert from 'node:assert/strict';
import {DatabaseSync} from 'node:sqlite';
import {listThreads} from '../desktop/overview.mjs';

test('only empty placeholders disappear, and the first item restores the row without a title',t=>{
 const d=new DatabaseSync(':memory:');
 t.after(()=>d.close());
 d.exec(`CREATE TABLE threads(id PRIMARY KEY,has_user_event DEFAULT 0,first_user_message,preview);
 CREATE TABLE thread_turns(thread_id);
 CREATE TABLE thread_items(thread_id);
 INSERT INTO threads(id) VALUES ('named'),('empty'),('turn'),('branch'),('event'),('message'),('preview'),('usage');
 INSERT INTO thread_turns VALUES ('turn');
 UPDATE threads SET has_user_event=1 WHERE id='event';
 UPDATE threads SET first_user_message='hello' WHERE id='message';
 UPDATE threads SET preview='reply' WHERE id='preview';`);
 const rows=d.prepare("SELECT id,CASE WHEN id='named' THEN '未命名对话' ELSE '' END AS title,id='usage' AS tokens_used FROM threads ORDER BY rowid").all();
 const visible=()=>listThreads((_,fn)=>fn(d),rows,id=>id==='branch').map(row=>row.id);
 assert.deepEqual(visible(),['named','turn','branch','event','message','preview','usage']);
 d.exec("INSERT INTO thread_items VALUES ('empty')");
 assert.deepEqual(visible(),rows.map(row=>row.id));
});

test('missing metadata in older databases does not suppress conversations',t=>{
 const d=new DatabaseSync(':memory:');
 t.after(()=>d.close());
 d.exec('CREATE TABLE threads(id)');
 const rows=[{id:'legacy',title:null,tokens_used:0}];
 assert.deepEqual(listThreads((_,fn)=>fn(d),rows,()=>false),rows);
});
