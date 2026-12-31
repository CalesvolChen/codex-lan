import {createHash} from 'node:crypto';

// Keep only the fingerprint of the rendered prompt. Never use a matching
// substring, the latest assistant response or a changed turn as proof.
function fingerprint(text,images){
 return createHash('sha256').update(JSON.stringify([text,images])).digest('hex');
}
// Only receipt comparison tolerates trailing line breaks. Preserve Markdown
// spaces, indentation and internal newlines in both the prompt and history.
function comparable(text){
 let end=text.length;
 while(end&&(text[end-1]==='\n'||text[end-1]==='\r'))end--;
 return text.slice(0,end);
}
export function recovery(store,history,visible){
 store.exec('CREATE TABLE IF NOT EXISTS send_probe(request TEXT PRIMARY KEY,thread TEXT,pos INTEGER,at INTEGER,digest TEXT)');
 const drop=store.prepare('DELETE FROM send_probe WHERE request=?');
 const finish=store.prepare('UPDATE sent SET result=? WHERE id=? AND result IS NULL');
 return {
  watch(request,thread,prompt){
   const pos=history(d=>d.prepare("SELECT max(rollout_ordinal) AS pos FROM thread_items WHERE thread_id=? AND item_type='userMessage'").get(thread).pos??-1);
   const digest=fingerprint(comparable(prompt.text),prompt.items.filter(i=>i.type==='localImage').map(i=>i.path));
   store.prepare('INSERT OR REPLACE INTO send_probe VALUES(?,?,?,?,?)').run(request,thread,pos,Date.now(),digest);
  },
  forget(request){drop.run(request)},
  resolve(request,status){
   if(status.state!=='pending')return status;
   const p=store.prepare('SELECT * FROM send_probe WHERE request=?').get(request);
   if(!p||!visible(p.thread))return status;
   const row=history(d=>d.prepare("SELECT turn_id,created_at_ms,item_json FROM thread_items WHERE thread_id=? AND item_type='userMessage' AND rollout_ordinal>? ORDER BY rollout_ordinal LIMIT 1").get(p.thread,p.pos));
   if(!row?.turn_id||!(row.created_at_ms>=p.at && row.created_at_ms<=p.at+90000))return status;
   const parts=JSON.parse(row.item_json).content;
   const text=parts.filter(i=>i.type==='text').map(i=>i.text).join('');
   const images=parts.filter(i=>i.type==='localImage'||i.type==='image').map(i=>i.path);
   const normalized=comparable(text);
   // Older pending probes stored the exact text, including any final newline.
   if(fingerprint(normalized,images)!==p.digest&&
      (normalized===text||fingerprint(text,images)!==p.digest))return status;
   if(!finish.run(row.turn_id,request).changes)return status;
   drop.run(request);
   return {state:'delivered',turn:row.turn_id};
  }
 };
}
