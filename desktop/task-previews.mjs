import {assistantText} from './workspace.mjs';

function previewBody(text){
 // Unwrap before shortening: the message may start beyond the preview limit.
 const body=assistantText(text).trim();
 if(!/^<heartbeat(?:\s|>)/.test(body))return body;
 // Legacy attribute envelopes and heartbeat replies followed by an inbox action.
 const message=body.match(/^<heartbeat\b[^>]*>[\s\S]*?<message>([\s\S]*?)<\/message>\s*<\/heartbeat>$/);
 return message?.[1].trim().replace(/^<!\[CDATA\[([\s\S]*)\]\]>$/,'$1').trim()||'自动检查已完成';
}

// Only query the final assistant message for the latest turn. No model call.
export function taskPreviews(db,threads,now=Date.now()){
 const candidates=threads.filter(t=>{
  const end=t.finished||t.updated;
  return !t.archived&&t.status==='completed'&&t.turn&&(t.unread||(end<1e11?end*1000:end)>now-86400000);
 });
 if(!candidates.length)return;
 try{
  db('thread_history_1',d=>{
   const query=d.prepare("SELECT i.item_json FROM thread_turns t JOIN thread_items i ON i.thread_id=t.thread_id AND i.turn_id=t.turn_id AND i.item_type='agentMessage' WHERE t.thread_id=? AND t.turn_id=? AND t.final_agent_item_id IS NOT NULL AND json_extract(i.item_json,'$.id')=t.final_agent_item_id ORDER BY i.rollout_ordinal DESC LIMIT 1");
   for(const t of candidates){
    const row=query.get(t.id,t.turn);
    if(!row)continue;
    const raw=JSON.parse(row.item_json).text;
    if(typeof raw!=='string')continue;
    const text=previewBody(raw);
    t.resultPreview=text.slice(0,600).replace(/!?\[([^\]]*)\]\([^)]*\)/g,'$1').replace(/[*#`]+/g,'').replace(/\s+/g,' ').trim().slice(0,100);
   }
  });
 }catch{/* Old desktop schemas can still return status and time. */}
}
