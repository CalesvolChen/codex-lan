"use strict";
window.MathJax={startup:{typeset:false},tex:{packages:['base','ams','newcommand','noundefined','boldsymbol','color','unicode','textmacros','mathtools'],maxBuffer:12000,maxMacros:500},svg:{fontCache:'none'}};
let output=null, serial=0;
const libs={};
function load(name){
 if(!libs[name])libs[name]=new Promise((resolve,reject)=>{
  const tag=document.createElement('script');
  tag.onload=resolve;tag.onerror=reject;tag.src=name+'.js';document.head.append(tag);
 });
 return libs[name];
}
async function render(kind,text){
 output=null;
 const id=++serial;
 try{
  let svg,w,h,depth=0;
  if(kind==='diagram'){
   if(/^\s*(?:---|%%\s*\{|click\s|href\s)|<\s*(?:script|img|iframe)|(?:javascript|data|https?):/im.test(text))throw Error();
   await load('mermaid');
   mermaid.initialize({startOnLoad:false,securityLevel:'strict',suppressErrorRendering:true,htmlLabels:false,theme:'base',fontFamily:'sans-serif',maxEdges:200,maxTextSize:16000,
    flowchart:{htmlLabels:false,useMaxWidth:false,curve:'basis',nodeSpacing:32,rankSpacing:40},
    themeVariables:{fontFamily:'sans-serif',fontSize:'16px',primaryColor:'#e4f5ef',primaryBorderColor:'#358a74',primaryTextColor:'#163a32',secondaryColor:'#edf2ff',tertiaryColor:'#fff2d6',lineColor:'#586762',edgeLabelBackground:'#ffffff',actorBkg:'#e4f5ef',actorBorder:'#358a74',actorTextColor:'#163a32',signalColor:'#344941',signalTextColor:'#163a32'}});
   const result=await mermaid.render('figure'+id,text);
   svg=new DOMParser().parseFromString(result.svg,'image/svg+xml').documentElement;
   if(svg.localName!=='svg'||svg.querySelector('foreignObject,script,image,iframe'))throw Error();
   document.body.appendChild(svg);
   const attrs=['fill','stroke','stroke-width','stroke-dasharray','stroke-linecap','stroke-linejoin','fill-opacity','stroke-opacity','font-size','font-weight','font-family','text-anchor','dominant-baseline','color','opacity'];
   const nodes=Array.from(svg.querySelectorAll('path,line,rect,circle,polygon,ellipse,polyline,text,tspan'));
   const computed=nodes.map(node=>{const style=getComputedStyle(node);return attrs.map(name=>style.getPropertyValue(name));});
   nodes.forEach((node,i)=>attrs.forEach((name,j)=>{
    const value=computed[i][j];if(value&&!value.includes('url('))node.style.setProperty(name,value);
   }));
   svg.remove();
   const box=svg.viewBox.baseVal;
   w=box.width;h=box.height;
   if(!w||!h){w=parseFloat(svg.getAttribute('width'));h=parseFloat(svg.getAttribute('height'));}
  }else{
   if(/\\(?:require|href|html\w*|includegraphics|class|style|cssId|url|def|gdef|newcommand|renewcommand)\b/.test(text))throw Error();
   await load('mathjax');await MathJax.startup.promise;
   const node=MathJax.tex2svg(text,{display:kind==='block',em:18,ex:8.5,containerWidth:720});
   svg=node.querySelector('svg');
   if(!svg||svg.querySelector('[data-mml-node="merror"],[data-mjx-error],image,script'))throw Error();
   document.body.appendChild(node);
   const rect=svg.getBoundingClientRect();w=rect.width;h=rect.height;
   depth=Math.max(0,-parseFloat(getComputedStyle(svg).verticalAlign)||0);
   node.remove();svg.style.color='#191b1a';
  }
  if(!(w>0&&h>0&&w<14000&&h<14000))throw Error();
  const scale=Math.min(4,4096/w,4096/h,Math.sqrt(2300000/(w*h)));
  const canvas=document.createElement('canvas');
  canvas.width=Math.ceil(w*scale)+4;canvas.height=Math.ceil(h*scale)+4;
  svg.removeAttribute('style');svg.setAttribute('color','#191b1a');
  svg.setAttribute('width',w);svg.setAttribute('height',h);
  const image=new Image();
  image.src='data:image/svg+xml;charset=utf-8,'+encodeURIComponent(new XMLSerializer().serializeToString(svg));
  await image.decode();
  const ctx=canvas.getContext('2d');ctx.drawImage(image,2,2,canvas.width-4,canvas.height-4);
  const data=canvas.toDataURL('image/png').split(',')[1];
  if(id===serial)output={w,h,depth,data};
 }catch(e){if(id===serial)output={error:true};}
}
function take(){const result=output;output=null;return result;}
