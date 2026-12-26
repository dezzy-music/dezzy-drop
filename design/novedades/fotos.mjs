// node design/novedades/fotos.mjs boceto.html carpeta : cada elemento con data-foto="nombre" sale como nombre.webp a 3x
import{spawn}from'node:child_process';import{writeFileSync,mkdirSync}from'node:fs';import{resolve}from'node:path';import{pathToFileURL}from'node:url';import{tmpdir}from'node:os';
const[,,html,out]=process.argv,z=ms=>new Promise(r=>setTimeout(r,ms)),p=9533;mkdirSync(out,{recursive:true});
const ch=spawn('C:/Program Files/Google/Chrome/Application/chrome.exe',['--headless=new','--hide-scrollbars','--allow-file-access-from-files',`--remote-debugging-port=${p}`,`--user-data-dir=${tmpdir()}/chr-novedades`,'about:blank'],{stdio:'ignore'});
try{
for(let i=0;i<80;i++){try{await fetch(`http://127.0.0.1:${p}/json/version`);break}catch{await z(250)}}
const t=(await(await fetch(`http://127.0.0.1:${p}/json/list`)).json()).find(x=>x.type=='page'),ws=new WebSocket(t.webSocketDebuggerUrl);await new Promise(r=>ws.onopen=r);
let id=0;const e=new Map();ws.onmessage=m=>{const d=JSON.parse(m.data);e.get(d.id)?.(d)};
const s=(method,params={})=>new Promise(r=>{e.set(++id,r);ws.send(JSON.stringify({id,method,params}))});
await s('Page.enable');await s('Emulation.setDeviceMetricsOverride',{width:1330,height:2000,deviceScaleFactor:3,mobile:false});
await s('Page.navigate',{url:pathToFileURL(resolve(html)).href});
for(let i=0;i<40;i++){await z(500);if((await s('Runtime.evaluate',{expression:'document.title'})).result?.result?.value=='listo')break}
await z(500);
const L=JSON.parse((await s('Runtime.evaluate',{expression:`JSON.stringify([...document.querySelectorAll('[data-foto]')].map(x=>{const r=x.getBoundingClientRect();return{n:x.dataset.foto,x:r.x+scrollX,y:r.y+scrollY,width:r.width,height:r.height}}))`})).result.result.value);
for(const{n,...c}of L){const q=await s('Page.captureScreenshot',{format:'webp',quality:88,captureBeyondViewport:true,clip:{...c,scale:1}});const b=Buffer.from(q.result.data,'base64');writeFileSync(`${out}/${n}.webp`,b);console.log(n,Math.round(b.length/1024)+' KB')}
}finally{ch.kill()}process.exit(0)
