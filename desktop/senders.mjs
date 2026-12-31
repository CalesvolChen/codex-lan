import {createHash} from 'node:crypto';

function digest(text,items){
 const paths=items.filter(i=>i.type==='localImage'||i.type==='image').map(i=>i.path);
 return createHash('sha256').update(JSON.stringify([text.replace(/[\r\n]+$/u,''),paths])).digest('hex');
}
function signature(item){
 const parts=item.content||[];
 return digest(parts.filter(i=>i.type==='text').map(i=>i.text).join(''),parts);
}
export function senderLog(store,devices){
 store.exec(`CREATE TABLE IF NOT EXISTS message_origin(
  thread TEXT, turn TEXT, device TEXT, after_pos INTEGER, digest TEXT);
  CREATE INDEX IF NOT EXISTS origin_turn ON message_origin(thread,turn)`);
 const insert=store.prepare('INSERT INTO message_origin VALUES(?,?,?,?,?)');
 const origins=store.prepare('SELECT * FROM message_origin WHERE thread=? AND turn=?');
 const receipts=store.prepare(`SELECT device,creating,result FROM sent JOIN delivery_owner ON request=id
  WHERE result IS NOT NULL AND result<>''`);
 return {
  record(thread,turn,device,prompt,after=-1){
   if(!turn||typeof turn!=='string')return;
   // A metadata failure must never cause a successful send to be retried.
   try{insert.run(thread,turn,device,after,digest(prompt.text,prompt.items||[]))}
   catch{console.error('Sender metadata unavailable')}
  },
  page(db,thread,rows,viewer){
   const wanted=new Set(rows.filter(r=>JSON.parse(r.item_json).type==='userMessage').map(r=>r.turnId).filter(Boolean));
   const matches=new Map();
   if(!wanted.size)return matches;
   const old=new Map();
   for(const r of receipts.iterate()){
    let turn=r.result;
    if(r.creating){
     try{const data=JSON.parse(turn);if(data.id!==thread)continue;turn=data.turn}catch{continue}
    }
    if(wanted.has(turn))old.set(turn,old.has(turn)?null:r.device);
   }
   const turns=JSON.stringify([...wanted]);
   const counts=new Map(db.prepare(`SELECT turn_id,count(*) AS n FROM thread_items WHERE item_type='userMessage'
    AND turn_id IN (SELECT value FROM json_each(?)) GROUP BY turn_id`).all(turns).map(r=>[r.turn_id,r.n]));
   const all=db.prepare(`SELECT turn_id,rollout_ordinal AS pos,item_json FROM thread_items WHERE thread_id=?
    AND item_type='userMessage' AND turn_id IN (SELECT value FROM json_each(?)) ORDER BY rollout_ordinal`).all(thread,turns);
   for(const turn of wanted){
    const messages=all.filter(m=>m.turn_id===turn),records=origins.all(thread,turn);
    const byPosition=new Map();
    for(const r of records){
     const first=messages.find(m=>m.pos>r.after_pos);
     if(!first||signature(JSON.parse(first.item_json))!==r.digest)continue;
     byPosition.set(first.pos,byPosition.has(first.pos)?null:r.device);
    }
    for(const m of messages){
     const id=records.length?byPosition.get(m.pos):counts.get(turn)===1?old.get(turn):null;
     const d=id&&devices.byId(id);
     matches.set(m.pos,{sender:d?(d.alias||d.mobileName||d.systemName||d.name):id?'已移除设备':'来源未知',sentHere:!!id&&id===viewer});
    }
   }
   return matches;
  }
 };
}
