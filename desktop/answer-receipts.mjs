import {createHash} from 'node:crypto';

// Keep only the origin fingerprint, never the answer text.
export async function answerOnce(claimed,id,send,busy){
 if(claimed.has(id))return busy();
 claimed.add(id);
 try{return await send();}finally{claimed.delete(id)}
}

export function answerReceipts(db){
 const get=db.prepare('SELECT stamp FROM sent WHERE id=? AND result=?');
 const put=db.prepare('INSERT OR IGNORE INTO sent VALUES (?,?,?)');
 const origin=device=>createHash('sha256').update('answer:'+device).digest('hex');
 function status(key,device){
  if(typeof key!=='string'||!/^[a-f0-9]{64}$/.test(key))return '';
  const row=get.get('answer:'+key,'ok');
  if(!row)return '';
  if(row.stamp==='answer')return 'handled';
  return row.stamp===origin(device)?'mine':'other';
 }
 return {
  status,
  done:key=>!!get.get('answer:'+key,'ok'),
  save:(key,device)=>put.run('answer:'+key,origin(device),'ok')
 };
}
