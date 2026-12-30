import test from 'node:test';
import assert from 'node:assert/strict';
import {composerSync,reflectDraft} from '../desktop/composer-sync.mjs';

function setup(){
 let time=0,row={rev:0,draft:''},ok=true,text='',composing=false,active='a';
 const controller={
  view:{dom:{offsetWidth:1},editable:true,get composing(){return composing},state:{doc:{descendants(){}}}},
  setExternalDraft(){},setText(value,mode){assert.equal(mode,'external-draft');text=value},getPlainText:()=>text
 };
 controller.view.dom.parentElement={__reactFiber$test:{get memoizedProps(){return {conversationId:active,editor:{composerController:controller}}}}};
 globalThis.document={querySelectorAll:()=>[controller.view.dom]};
 const exchange=(id,b)=>{
  if('draft' in b){
   if(b.rev!==row.rev)return {...row,conflict:true};
   row={draft:b.draft,rev:row.rev+1};
  }
  return row;
 };
 const link=composerSync({exchange,reflect:reflectDraft,allowed:()=>ok,now:()=>time});
 return {mobile(draft){link.changed('a','device',exchange('a',{draft,rev:row.rev}))},tick:link.tick,
  get text(){return text},set text(v){text=v},get value(){return row.draft},ime(v){composing=v},switch(v){active=v},expire(){time=610000},revoke(){ok=false}};
}
test('mobile only starts on matching conversation and waits for IME',async()=>{
 const x=setup();x.switch('b');x.mobile('一');await x.tick();assert.equal(x.text,'');
 x.switch('a');x.ime(true);await x.tick();assert.equal(x.text,'');
 x.ime(false);await x.tick();assert.equal(x.text,'一');
 x.mobile('二');await x.tick();assert.equal(x.text,'二');
 x.mobile('');await x.tick();assert.equal(x.text,'');
});
test('existing desktop draft and concurrent edits are protected',async()=>{
 const x=setup();x.text='private';x.mobile('mobile');await x.tick();assert.equal(x.text,'private');
 x.text='';x.mobile('start');await x.tick();x.text='pc';x.mobile('phone');await x.tick();
 assert.equal(x.text,'pc');assert.equal(x.value,'phone');
});
test('linked edits return after settling, clearing ends link',async()=>{
 const x=setup();x.mobile('a');await x.tick();x.text='ab';await x.tick();assert.equal(x.value,'a');
 await x.tick();assert.equal(x.value,'ab');x.text='';await x.tick();await x.tick();assert.equal(x.value,'');
 x.text='private';await x.tick();await x.tick();assert.equal(x.value,'');
});
test('expiry, unpairing and leaving linked thread stop propagation',async()=>{
 for(const end of [x=>x.expire(),x=>x.revoke(),x=>x.switch('b')]){
  const x=setup();x.mobile('a');await x.tick();end(x);await x.tick();x.switch('a');x.text='private';await x.tick();await x.tick();assert.equal(x.value,'a');
 }
});
