import {createHash} from 'node:crypto';

export function batch(id,turn,kind,source,questions){
 if(!source||!turn||!Array.isArray(questions)||!questions.length||questions.length>30)return null;
 const rows=[];
 for(const q of questions){
  if(!q||q.isSecret||q.is_secret)return null;
  const title=kind==='tool'?q.question:q.title;
  if(typeof title!=='string'||!title.trim()||kind==='tool'&&typeof q.id!=='string')return null;
  const options=(q.options??[]).map(x=>typeof x==='string'?{label:x}:{label:x.label,description:x.description});
  if(options.some(x=>typeof x.label!=='string'||!x.label.trim()))return null;
  rows.push({title,options,custom:kind!=='tool'||!options.length||q.isOther===true});
 }
 const key=createHash('sha256').update(JSON.stringify([id,turn,kind,source,questions])).digest('hex');
 return {key,turn,kind,source,questions:rows};
}
export function question(d,m){
 if(!m.turn||!['inProgress','completed'].includes(m.status))return null;
 // A question can itself be the final answer. Only a later reply, question
 // or non-empty final message supersedes it. Ignore progress and tool events.
 const row=d.prepare(`SELECT i.item_json FROM thread_items i
  LEFT JOIN thread_turns t ON t.thread_id=i.thread_id AND t.turn_id=i.turn_id
  WHERE i.thread_id=? AND i.turn_id=? AND (i.item_type='userMessage' OR
   (i.item_type='agentMessage' AND (json_array_length(i.item_json,'$.questions')>0 OR
    ((json_extract(i.item_json,'$.phase')='final_answer' OR
      (json_extract(i.item_json,'$.phase') IS NULL AND
       json_extract(i.item_json,'$.id')=nullif(t.final_agent_item_id,'')))
     AND length(trim(json_extract(i.item_json,'$.text'),char(9,10,13,32)))>0))))
  ORDER BY i.rollout_ordinal DESC LIMIT 1`).get(m.id,m.turn);
 if(!row)return null;
 const q=JSON.parse(row.item_json);
 return q.type==='agentMessage'?batch(m.id,m.turn,'async',q.id,q.questions):null;
}
export function validate(q,body){
 if(!q||q.turn!==body.turn||q.key!==body.key)return 409;
 const a=body.answers;
 if(!Array.isArray(a)||a.length!==q.questions.length)return 400;
 for(const [i,s] of a.entries()){
  if(typeof s!=='string'||!s.trim()||s.length>8000||(!q.questions[i].custom&&!q.questions[i].options.some(o=>o.label===s)))return 400;
 }
 return a.join('').length>12000?400:200;
}

// The live response may lag behind a submitted answer. A user row resolves the
// form, but only another agent row supersedes the question's fallback text.
export function questionStream(d,id,turn,text){
 const row=d.prepare("SELECT item_json FROM thread_items WHERE thread_id=? AND turn_id=? AND item_type='agentMessage' ORDER BY rollout_ordinal DESC LIMIT 1").get(id,turn);
 if(!row?.item_json)return false;
 const item=JSON.parse(row.item_json);
 return !!item.questions?.length&&item.text?.slice(0,65000).trim()===text.trim();
}
