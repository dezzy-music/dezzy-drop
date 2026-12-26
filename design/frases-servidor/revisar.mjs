// Junta lo que la gente compartió: frases que 5 personas o más enseñaron igual. Gasta 1 escritura por cada 1,000 archivos y 1 lectura por persona.
// npm i  (una vez) ;  node --env-file=.env.local revisar.mjs [minimo]   -> recibidas.json para que se aprueben y pasen a cuaderno.py
import{list,get}from'@vercel/blob';import{writeFileSync}from'node:fs';
const min=+(process.argv[2]||5),C=new Map();let cursor,personas=0;
do{const r=await list({prefix:'v1/',cursor,limit:1000});cursor=r.cursor;
 for(const b of r.blobs){const l=b.pathname.split('/')[1],g=await get(b.pathname,{access:'private'});if(!g)continue;personas++;
  for(const{p,a}of JSON.parse(await new Response(g.stream).text()).frases){const k=l+'\t'+p,m=C.get(k)??{};m[a]=(m[a]||0)+1;C.set(k,m)}}}while(cursor);
const S=[...C].map(([k,m])=>{const[l,p]=k.split('\t'),o=Object.entries(m).sort((x,y)=>y[1]-x[1]),t=o.reduce((s,x)=>s+x[1],0);return{idioma:l,frase:p,accion:o[0][0],personas:o[0][1],acuerdo:+(o[0][1]/t).toFixed(2)}});
const ok=S.filter(x=>x.personas>=min&&x.acuerdo>=.8).sort((a,b)=>b.personas-a.personas);
writeFileSync('recibidas.json',JSON.stringify(ok,null,1));console.log(personas,'envíos,',S.length,'frases distintas,',ok.length,'listas para revisar en recibidas.json');
