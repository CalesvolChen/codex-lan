export function wav(data){
 if(typeof data!=='string'||data.length>2560000)throw Error('length');
 const pcm=Buffer.from(data,'base64');
 if(pcm.length<16000||pcm.length%2||pcm.toString('base64')!==data)throw Error('pcm');
 const h=Buffer.alloc(44);
 h.write('RIFF');h.writeUInt32LE(36+pcm.length,4);h.write('WAVEfmt ',8);
 h.writeUInt32LE(16,16);h.writeUInt16LE(1,20);h.writeUInt16LE(1,22);
 h.writeUInt32LE(16000,24);h.writeUInt32LE(32000,28);h.writeUInt16LE(2,32);
 h.writeUInt16LE(16,34);h.write('data',36);h.writeUInt32LE(pcm.length,40);
 return Buffer.concat([h,pcm]).toString('base64');
}
