// The page sees only a same-origin transport, never device credentials.
(()=>{
 const request=window.fetch.bind(window);
 class PreviewSocket extends EventTarget {
  static CONNECTING=0;static OPEN=1;static CLOSING=2;static CLOSED=3;
  readyState=0;protocol='';extensions='';bufferedAmount=0;binaryType='blob';
  constructor(address,protocols=[]){
   super();
   const url=new URL(address,location.href);
   if(!['ws:','wss:','http:','https:'].includes(url.protocol)||url.host!==location.host)throw new Error('Unsupported preview origin');
   this.url=url.href;
   const channel=crypto.randomUUID(),route=url.pathname+url.search;
   this.call=async(action,options={})=>{
    const params=encodeURIComponent(JSON.stringify({channel,action,route,...options}));
    const response=await request('/__codex_socket?'+params,{cache:'no-store'});
    if(!response.ok)throw Error('Disconnected');
    return response.json();
   };
   this.chain=this.call('open',{protocols:typeof protocols==='string'?[protocols]:protocols});
   this.listen();
  }
  emit(e){this.dispatchEvent(e);this['on'+e.type]?.(e)}
  async listen(){
   try{
    await this.chain;
    while(this.readyState<2){
     const result=await this.call('poll');
     for(const event of result.events){
      if(this.readyState>=2)return;
      if(event.type==='open'){this.protocol=event.protocol;this.readyState=1;this.emit(new Event('open'))}
      else if(event.type==='message')this.emit(new MessageEvent('message',{data:event.data}));
      else if(event.type==='close'){this.close();return}
      else this.emit(new Event('error'));
     }
    }
   }catch{if(this.readyState<2){this.emit(new Event('error'));this.close()}}
  }
  send(message){
   if(this.readyState!==1||typeof message!=='string')throw Error('Expected open text socket');
   this.chain=this.chain.then(()=>this.call('send',{message})).catch(()=>this.close());
  }
  close(){
   if(this.readyState>=2)return;
   this.readyState=3;
   this.call('close').catch(()=>{});
   this.emit(new CloseEvent('close'));
  }
 }
 Object.assign(PreviewSocket.prototype,{CONNECTING:0,OPEN:1,CLOSING:2,CLOSED:3});
 window.WebSocket=PreviewSocket;
})();
