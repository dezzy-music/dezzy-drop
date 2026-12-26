// node prueba-viva.mjs [direccion] : guarda, cambia y borra un envío de prueba (gasta 3 de las 2,000 escrituras del mes)
import{randomBytes}from'node:crypto';const U=(process.argv[2]||'https://dezzy-frases.vercel.app')+'/api/ensenar',code=randomBytes(16).toString('hex');
const v=async(n,m,b,e,crudo)=>{const r=await fetch(U,{method:m,headers:{'content-type':'application/json'},body:m=='GET'?undefined:crudo??JSON.stringify(b),signal:AbortSignal.timeout(20000)});const t=(await r.text()).slice(0,90);console.log(r.status==e?'bien':'MAL ',n,r.status,t)};
await v('guarda','POST',{code,lang:'es',phrases:[{p:'échale más recio',a:'volume_up'},{p:'échate una de kora',a:'play_artist'}]},200);
await v('cambia','POST',{code,lang:'es',phrases:[{p:'échate una de {artista}',a:'play_artist'}]},200);
await v('mal hecho','POST',null,400,'{no');await v('idioma malo','POST',{code,lang:'../x',phrases:[]},400);await v('gigante','POST',null,400,JSON.stringify({x:'a'.repeat(40000)}));
await v('leer','GET',null,405);await v('borra','DELETE',{code},200);
