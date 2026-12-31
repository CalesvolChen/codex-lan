import {test} from 'node:test';
import assert from 'node:assert/strict';
import {DatabaseSync} from 'node:sqlite';
import {taskPreviews} from '../desktop/task-previews.mjs';
import {related} from '../desktop/mobile.mjs';

test('recent tasks preview final text only, and include older unread results',()=>{
 const db=new DatabaseSync(':memory:');
 try{
  db.exec('CREATE TABLE thread_turns(thread_id,turn_id,final_agent_item_id); CREATE TABLE thread_items(thread_id,turn_id,item_type,item_json,rollout_ordinal,created_at_ms)');
  const now=1800000000000;
  const rows=['recent','old','unread','archived'].map(id=>({id,status:'completed',turn:'t',finished:id==='recent'?now/1000:now-86400001,unread:id==='unread',archived:id==='archived'}));
  for(const t of rows){
   db.prepare('INSERT INTO thread_turns VALUES (?,?,?)').run(t.id,'t','answer');
   for(const [id,text] of [['answer','**Done** [file](local)'],['progress','working']]){
    db.prepare('INSERT INTO thread_items VALUES (?,?,?,?,?,?)').run(t.id,'t','agentMessage',JSON.stringify({id,text,type:'agentMessage'}),id==='answer'?1:2,now);
   }
  }
  taskPreviews((_,run)=>run(db),rows,now);
  assert.deepEqual(rows.map(t=>t.resultPreview),['Done file',undefined,'Done file',undefined]);
  const inbox='::inbox-item{title="巡检" summary="等待确认"}';
  const heartbeat='<heartbeat>\r\n <automation_id>job</automation_id>\n<decision>DONT_NOTIFY</decision>';
  for(const [text,expected] of [
   [heartbeat+'\n<message>暂无更新</message>\n</heartbeat>','暂无更新'],
   [heartbeat+'</heartbeat>','自动检查已完成'],
   [heartbeat.replace('DONT_NOTIFY','NOTIFY')+' '.repeat(650)+'<message>**发现** A &amp; B</message></heartbeat>','发现 A & B'],
   ['<heartbeat automation-id="job"><message><![CDATA[检查完成]]></message></heartbeat>','检查完成'],
   [heartbeat+'<message>未结束','自动检查已完成'],
   [inbox,'巡检 等待确认'],
   ['结果如下\n'+inbox,'结果如下'],
   ['示例 <heartbeat> 标签','示例 <heartbeat> 标签']
  ]){
   db.prepare("UPDATE thread_items SET item_json=? WHERE thread_id='recent' AND rollout_ordinal=1").run(JSON.stringify({id:'answer',text,type:'agentMessage'}));
   const task={...rows[0],resultPreview:undefined};
   taskPreviews((_,run)=>run(db),[task],now);
   assert.equal(task.resultPreview,expected);
  }
  db.prepare('INSERT INTO thread_items VALUES (?,?,?,?,?,?)').run('recent','t','userMessage','{"type":"userMessage"}',3,now+1);
  const items=related((_,run)=>run(db),rows[0],{},'',()=>[{name:'image.png',size:7}]);
  assert.deepEqual(items.rows.map(x=>x.uploaded),[true,false,false]);
 }finally{db.close();}
});
