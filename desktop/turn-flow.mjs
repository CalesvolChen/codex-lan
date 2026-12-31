import {labelTurns} from './turn-model.mjs';
import {stepFailed} from './mobile.mjs';
// Keep the same message positions, including across page boundaries. Never include
// command text or output in history. Details are loaded through /tasks on demand.
export function turnFlow(db,id,page,groupPos){
 const turns=[...new Set(page.map(r=>r.turnId).filter(Boolean))];
 const result=new Map();
 if(!turns.length)return result;
 const events=db.prepare(`SELECT turn_id AS turn,rollout_ordinal AS pos,created_at_ms AS time,item_type AS type
  FROM thread_items WHERE thread_id=? AND turn_id IN (${turns.map(()=>'?').join(',')})
  AND item_type IN ('commandExecution','userMessage','agentMessage','fileChange','plan',
   'collabAgentToolCall','mcpToolCall','webSearch','imageView','imageGeneration','dynamicToolCall')
  ORDER BY rollout_ordinal`).all(id,...turns);
 const groups=new Map();
 for(const event of events){
  if(!groups.has(event.turn))groups.set(event.turn,[]);
  groups.get(event.turn).push(event);
 }
 for(const [turn,items] of groups){
  const messages=items.filter(x=>x.type==='agentMessage'||x.type==='userMessage');
  const agents=messages.filter(x=>x.type==='agentMessage');
  if(!agents.length)continue;
  const first=agents[0],last=agents.at(-1),start=messages[0];
  const final=page.find(r=>r.turnId===turn&&r.finalId);
  for(const item of messages)result.set(item.pos,{flow:turn});
  // A persistent turn can resume after final_answer. Look beyond this page.
  // Late tool events must not demote a completed turn's last answer.
  for(const agent of agents){
   if(agent!==last||(!final&&agent!==items.at(-1)))result.get(agent.pos).progress=true;
  }
  if(final&&start.type==='userMessage'&&last.time>=start.time){
   const workMs=last.time-start.time;
   const expandable=first!==last||items.some(x=>x.type==='commandExecution'&&x.time<=last.time);
   for(const item of messages){
    const row=result.get(item.pos);
    if(expandable){row.flowStart=first.pos;row.flowEnd=last.pos;}
    if(item===first||item===last)row.workMs=workMs;
   }
  }
  // Parallel commands may finish out of order or after a follow-up question.
  const commands=items.filter(x=>x.type==='commandExecution').sort((a,b)=>a.time-b.time||a.pos-b.pos);
  let i=0;
  for(const agent of agents){
   const from=i;
   while(i<commands.length&&(commands[i].time<agent.time||commands[i].time===agent.time&&commands[i].pos<agent.pos))i++;
   if(i===from)continue;
   let end=-1;
   for(let j=from;j<i;j++)end=Math.max(end,commands[j].pos);
   const target=messages.find(x=>x.pos>end&&x.pos<agent.pos)??agent;
   const dest=result.get(target.pos);
   dest.commands=i-from;dest.commandEnd=end;
   if(groupPos===true||target.pos===groupPos)dest.positions=commands.slice(from,i).map(c=>c.pos);
  }
 }
 if(groupPos===undefined){
  const visible=new Set(page.map(r=>r.pos));
  labelTurns(db,id,events.filter(e=>e.type==='userMessage'&&visible.has(e.pos)).reverse(),result);
 }
 return result;
}

// Reuse the history grouping, including its parallel-command ordering. A range of
// ordinals alone would leak neighboring steps into the wrong group.
export function commandGroup(d,id,b){
 const {flow,group,skip=0,detail,offset=0}=b;
 if(typeof flow!=='string'||!flow||!Number.isSafeInteger(group)||!Number.isSafeInteger(skip)||skip<0||
    !Number.isSafeInteger(offset)||offset<0)return null;
 const item=turnFlow(d,id,[{turnId:flow}],group).get(group);
 const positions=item?.positions;
 if(!positions||positions.length!==b.count||item.commandEnd!==b.end)return null;
 const read=d.prepare("SELECT item_json FROM thread_items WHERE thread_id=? AND turn_id=? AND rollout_ordinal=? AND item_type='commandExecution'");
 const load=pos=>JSON.parse(read.get(id,flow,pos).item_json);
 if(detail!==undefined){
  if(!positions.includes(detail))return null;
  const cmd=load(detail);
  const text=[cmd.command,cmd.aggregatedOutput].filter(Boolean).join('\n\n');
  return {text:text.slice(offset,offset+32768),more:text.length>offset+32768};
 }
 const steps=positions.slice(skip,skip+30).map(pos=>{
  const cmd=load(pos);
  return {pos,title:String(cmd.command||'命令').slice(0,512),state:cmd.status,exit:cmd.exitCode};
 });
 return {steps,more:skip+steps.length<positions.length};
}

// Fetch only when a completed turn is opened. Count the whole turn, including
// failed non-command steps, without transferring any commands or output.
export function failureSummary(d,id,flow){
 const failed=new Set();
 const rows=d.prepare(`SELECT rollout_ordinal AS pos,item_json FROM thread_items
  WHERE thread_id=? AND turn_id=? AND item_type IN
  ('commandExecution','fileChange','plan','collabAgentToolCall','mcpToolCall','webSearch')`);
 for(const row of rows.iterate(id,flow))if(stepFailed(JSON.parse(row.item_json)))failed.add(row.pos);
 const groups={};
 if(failed.size)for(const [pos,item] of turnFlow(d,id,[{turnId:flow}],true)){
  const count=item.positions?.filter(p=>failed.has(p)).length;
  if(count)groups[pos]=count;
 }
 return {failureFlow:flow,fail:failed.size,groups};
}
