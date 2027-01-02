import fs from 'node:fs';
import {execFile} from 'node:child_process';
import {promisify} from 'node:util';
import {createHash} from 'node:crypto';

const run=promisify(execFile), metadata=new Map(), posters=new Map(), pending=new Map();
function remember(cache,key,value,max){
 if(cache.size>=max)cache.delete(cache.keys().next().value);
 cache.set(key,value);
 return value;
}
// Read only box headers and the fixed-size track header, never scan video payload.
function dimensions(file,size){
 const fd=fs.openSync(file,'r'),buf=Buffer.alloc(104);
 let budget=80;
 function scan(start,end,depth){
  for(let at=start;at+8<=end&&budget-->0;){
   const count=fs.readSync(fd,buf,0,Math.min(end-at,104),at);
   if(count<8)return;
   let length=buf.readUInt32BE(),head=8;
   if(length===1&&count>=16){length=Number(buf.readBigUInt64BE(8));head=16;}
   if(length<head||length>end-at)return;
   const type=buf.toString('ascii',4,8);
   if(type===['moov','trak'][depth]){
    const found=scan(at+head,at+length,depth+1);
    if(found)return found;
   }else if(depth===2&&type==='tkhd'){
    const off=head+(buf[head]===1?88:76);
    if(off+8<=Math.min(count,length)){
     let width=buf.readUInt32BE(off)>>>16,height=buf.readUInt32BE(off+4)>>>16;
     if(width&&height){
      if(!buf.readInt32BE(off-36)&&buf.readInt32BE(off-32))[width,height]=[height,width];
      return {width,height};
     }
    }
   }
   at+=length;
  }
 }
 try{return scan(0,size,0);}finally{fs.closeSync(fd);}
}
export function videoInfo(item){
 if(!/\.(mp4|mov|m4v|webm)$/i.test(item.name)||item.fileName)return;
 try{
  const stat=fs.statSync(item.path);
  const posterKey=createHash('sha256').update(JSON.stringify([item.path,stat.size,stat.mtimeMs,stat.ctimeMs])).digest('hex');
  if(metadata.has(posterKey))return metadata.get(posterKey);
  const shape=/\.webm$/i.test(item.name)?null:dimensions(item.path,stat.size);
  return remember(metadata,posterKey,{posterKey,...shape},512);
 }catch{return;}
}
async function extract(item,key){
 const format=/\.webm$/i.test(item.name)?'matroska':'mov';
 const {stdout,stderr}=await run('ffmpeg',['-nostdin','-hide_banner','-protocol_whitelist','file',
  '-threads','1','-f',format,'-i',item.path,'-map','0:v:0','-an','-frames:v','1',
  '-vf','scale=640:640:force_original_aspect_ratio=decrease','-threads','1','-q:v','4',
  '-c:v','mjpeg','-f','image2pipe','pipe:1'],{windowsHide:true,timeout:6000,maxBuffer:512*1024,encoding:'buffer'});
 if(stdout[0]!==255||stdout[1]!==216||videoInfo(item)?.posterKey!==key)throw Error('poster');
 const duration=/Duration:\s*(\d+):(\d+):([\d.]+)/.exec(stderr.toString());
 const seconds=duration?Math.round(duration[1]*3600+duration[2]*60+Number(duration[3])):0;
 return remember(posters,key,{data:stdout.toString('base64'),seconds},48);
}
export async function videoPoster(item,key){
 if(!key||videoInfo(item)?.posterKey!==key)return;
 if(posters.has(key))return posters.get(key);
 if(pending.has(key))return pending.get(key);
 if(pending.size>=3)return;
 const task=extract(item,key).catch(()=>undefined).finally(()=>pending.delete(key));
 pending.set(key,task);
 return task;
}

// Only resolved conversation attachments reach this path. Never accept a path from the client.
export async function thumbnail(item,screen=false){
 const ext=item.name.split('.').pop().toLowerCase();
 const format=new Map([['png','png_pipe'],['jpg','jpeg_pipe'],['jpeg','jpeg_pipe'],['webp','webp_pipe'],['gif','gif'],['bmp','bmp_pipe'],['tif','tiff_pipe'],['tiff','tiff_pipe'],['avif','mov'],['heic','mov']]).get(ext);
 if(!format&&!/^(mp4|mov|m4v|webm)$/.test(ext))return;
 try{
  const stat=fs.statSync(item.path);
  const key=(screen?'screen:':'grid:')+JSON.stringify([item.path,stat.size,stat.mtimeMs,stat.ctimeMs]);
  if(posters.has(key))return posters.get(key);
  if(pending.has(key))return pending.get(key);
  if(pending.size>=3)return;
  const task=run('ffmpeg',['-nostdin','-hide_banner','-protocol_whitelist','file',
   '-threads','1','-f',format||(ext==='webm'?'matroska':'mov'),'-i',item.path,
   '-map','0:v:0','-an','-frames:v','1','-vf',screen?'scale=2560:2560:force_original_aspect_ratio=decrease':'scale=360:360:force_original_aspect_ratio=decrease',
   '-threads','1','-q:v','5','-c:v','mjpeg','-f','image2pipe','pipe:1'],
   {windowsHide:true,timeout:6000,maxBuffer:screen?8388608:512*1024,encoding:'buffer'})
   .then(({stdout,stderr})=>{
    if(stdout[0]!==255||stdout[1]!==216)return;
    const d=/Duration:\s*(\d+):(\d+):([\d.]+)/.exec(stderr.toString());
    const seconds=!format&&d?Math.max(1,Math.round(d[1]*3600+d[2]*60+Number(d[3]))):0;
    const value={data:stdout.toString('base64'),seconds};
    return screen?value:remember(posters,key,value,96);
   }).catch(()=>undefined).finally(()=>pending.delete(key));
  pending.set(key,task);return task;
 }catch{return;}
}
