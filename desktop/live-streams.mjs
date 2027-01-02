// One desktop reader per turn. Each device owns a separate subscription per thread.
export function liveStreams(follow){
 const sources=new Map(),devices=new Map();
 function closeDevice(device){
  for(const stop of [...(devices.get(device)?.values()||[])])stop();
 }
 async function subscribe(device,id,turn,r,current,question){
  if(!current()||r.destroyed)return;
  const slots=devices.get(device)||new Map();
  if(!slots.has(id)&&slots.size>=8){r.writeHead(429);r.end();return}
  const key=JSON.stringify([id,turn]);
  let source=sources.get(key);
  const fresh=!source;
  if(fresh){
   source={listeners:new Set(),text:''};
   sources.set(key,source);
  }
  let resolve;
  const done=new Promise(ok=>resolve=ok);
  function stop(){
   if(!source.listeners.delete(send))return;
   if(slots.get(id)===stop)slots.delete(id);
   if(!slots.size)devices.delete(device);
   if(!source.listeners.size&&sources.get(key)===source)sources.delete(key);
   r.off('close',stop);
   if(!r.destroyed&&!r.writableEnded)r.end();
   resolve();
  }
  function valid(){
   if(!current()||r.destroyed||r.writableEnded){stop();return false}
   return true;
  }
  let first=true;
  function send(frame,offset){
   if(!valid())return;
   if(r.writableNeedDrain){stop();return}
   const value=first?{...frame,text:source.text,append:false}:frame;
   try{r.write(JSON.stringify({...value,id,turn,offset:first?0:offset})+'\n')}
   catch{stop()}
   first=false;
  }
  send.valid=valid;
  send.stop=stop;
  const previous=slots.get(id);
  source.listeners.add(send);
  slots.set(id,stop);
  devices.set(device,slots);
  previous?.();
  r.once('close',stop);
  r.writeHead(200,{'Content-Type':'application/x-ndjson; charset=utf-8','Cache-Control':'no-store'});
  r.flushHeaders();
  if(!fresh){
   if(source.text)send({end:false},0);
   return done;
  }
  const active=()=>[...source.listeners].some(listener=>listener.valid());
  try{
   await follow(id,turn,frame=>{
    const offset=frame.append?source.text.length:0;
    source.text=(frame.append?source.text:'')+frame.text;
    for(const listener of source.listeners)listener(frame,offset);
    return source.listeners.size>0;
   },active,question);
  }finally{for(const listener of source.listeners)listener.stop()}
 }
 return {subscribe,closeDevice};
}
