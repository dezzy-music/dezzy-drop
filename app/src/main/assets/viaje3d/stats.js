// Dezzy: las estadisticas inmersivas (boceto 108). Cuatro escenas: mes (una torre por dia o por mes), torres (tus tres artistas),
// reloj (a que hora escuchas) y canicas (tus generos). Los numeros y los textos los pone la app; aqui solo se dibuja.
// Datos desde la app: V.va('mes',{dias:[0..1],o:desfase del primer dia,n:id de portada}), V.va('torres',{a:[{id,v:0..1}]}),
// V.va('reloj',{h:[24 valores 0..1],best:hora}), V.va('canicas',{g:[{f:fraccion,c:'r,g,b'}]}); V.cancion(id) pone los colores.
import{T,V,TAU,E,gris,polvo,pal,color,portada,pide,dado,bola}from'./motor.js';
import{S,corre,mat,met,neg,luzm,vid,halo,rb,cil,en,plano,aro,piso,barras,letra,junta}from'./piezas.js';
import{RoundedBoxGeometry}from'three/addons/geometries/RoundedBoxGeometry.js';

const mw=(c,r=.5)=>mat({r,x:{color:c}});
const sueloC=()=>E.th=='c'?'#eceff4':E.th=='t'?'#223247':'#17171b';
/** portada real como material plano; se pinta sola al llegar */
const cara=(id,m=new T.MeshBasicMaterial({color:gris(),toneMapped:false}))=>{if(id)portada(id,320,t=>{m.map=t;m.color.set('#fff');m.needsUpdate=true;pide()});return m};
/** moneda dorada con la imagen en una cara */
const moneda=(id,r,gz)=>{const o=gz?mat({x:{color:gris()}}):met('#e2c186',.2),m=new T.Mesh(new T.CylinderGeometry(r,r,.12,64),[o,gz?mat({x:{color:gris()}}):cara(id),neg()]);m.rotation.set(Math.PI/2,Math.PI/2,0);const g=new T.Group();g.add(m,new T.Mesh(new T.TorusGeometry(r,r*.13,10,64),gz?o:met('#e2c186',.18)));return g};

const ES={
 // cada dia del mes (o cada mes del anio) es una torre; la mas alta lleva la portada de tu cancion
 mes(s,x){const gz=S.carga,pp=S.pp,H=x.dias?.length?x.dias:[...Array(30)].map(()=>.1),o=x.o||0,mxd=H.indexOf(Math.max(...H)),g=new T.Group(),ps=H.map((v,i)=>{const j=i+o;return[((j%7)-3)*.62,Math.floor(j/7)*.62-1.55,.12+v*2.1]});
  g.add(barras(H.length,(i,q)=>{const[X,Z,h]=ps[i];q.position.set(X,h/2,Z);q.scale.set(.52,h,.52);return gz?gris():i==mxd?pal(pp[0],.75):pal(pp[H[i]>.55?0:1],.15+H[i]*.7)},new RoundedBoxGeometry(1,1,1,2,.08),mat({r:.22})));
  g.add(en(rb(4.7,.14,3.8,.12,mw(gz?'#555':sueloC(),.3)),0,-.08,-.02));
  if(!gz&&x.n&&H[mxd]>0){const[X,Z,h]=ps[mxd],c=moneda(x.n,.42,0);c.position.set(X,h+.72,Z);c.rotation.y=-.5;g.add(c);s.add(en(halo(pal(pp[0],.7),2.6,.8),X*.63,(h+.4)*.63,Z*.63-.2))}
  g.rotation.y=.42;g.scale.setScalar(.63);g.position.set(-.05,.1,0);s.add(g);if(!gz)s.add(en(halo(pal(pp[0],.6),8,.7),0,1.4,-3),polvo(40,pp,[5,5,4],.018));
  return{c:[0,5.6,10.2],m:[0,-.45,0],f:36,nn:[14,26],luz:[50,34,1]}},
 // tus tres artistas: una torre de discos cada uno, la mas alta con corona
 torres(s,x){const gz=S.carga,pp=S.pp,A=x.a||[],M=Math.max(.01,...A.map(a=>a.v||0));piso(s,pal(pp[0],.6),-.5);
  const L=[[0,0,.72,.35],[-1.22,1,.56,-.1],[1.22,2,.56,-.1]].map(([X,r,rad,z])=>({X,rad,z,a:A[r],n:A[r]?Math.max(3,Math.round(13*(A[r].v||0)/M)):0})).filter(l=>l.a),D=[];
  L.forEach((l,j)=>{for(let i=0;i<l.n;i++)D.push({X:l.X+.02*Math.sin(i*2.1),Y:-.42+i*.155,Z:l.z+.02*Math.cos(i*3),r:l.rad*.86,k:i%3==1?'#17171b':null,t:.15+.7*i/l.n,j})});
  s.add(barras(D.length,(i,q)=>{const d=D[i];q.position.set(d.X,d.Y,d.Z);q.scale.set(d.r,1,d.r);return gz?gris():d.k||pal(pp[(d.j+i)%2],d.t)},new T.CylinderGeometry(1,1,.13,64),mat({r:.22})));
  L.forEach((l,j)=>{const y=-.42+l.n*.155,m=moneda(l.a.id,l.rad*.82,gz);m.position.set(l.X,y+l.rad*.82+.02,l.z);m.rotation.set(-.05,j==1?.25:j==2?-.25:0,0);s.add(m);if(!gz)s.add(en(halo(pal(pp[j%2],.6),l.rad*4.4,.65),l.X,y+l.rad*.7,l.z-.6))});
  const top=L[0];if(top&&!gz){const c=new T.Group(),oro=met('#f0c766',.16);for(let i=0;i<5;i++){const a=(i-2)*.36,e=new T.Mesh(new T.ConeGeometry(.1,.34+(i==2?.1:0),4),oro);en(e,.34*Math.sin(a),.12+(i==2?.05:0),.34*Math.cos(a)-.3);c.add(e)}
   const a=new T.Mesh(new T.TorusGeometry(.35,.05,10,48),oro);a.rotation.x=Math.PI/2;a.position.z=-.3;c.add(a);junta(c);c.add(barras(5,(i,q)=>{q.position.set(.34*Math.sin((i-2)*.36),.12+(i==2?.05:0)+(i==2?.31:.27),.34*Math.cos((i-2)*.36)-.3);q.scale.setScalar(.045);return pal(pp[i%2],.6)},bola,luzm('#fff')));
   const y=-.42+top.n*.155;c.position.set(top.X,y+top.rad*1.72,top.z+.3);c.rotation.x=.12;s.add(c)}
  s.add(polvo(90,pp,[5,6,4],.026));return{c:[0,1.9,11],m:[0,.32,0],f:39,nn:[13,24],luz:[50,30,1.1]}},
 // el dia completo: de noche es cuando mas suenas
 reloj(s,x){const gz=S.carga,pp=S.pp,N=96,h=x.h?.length==24?x.h:Array(24).fill(.1),g=new T.Group(),
  f=i=>{const t=i/4-.5,a=Math.floor(t),b=t-a,p=h[((a%24)+24)%24],q=h[(((a+1)%24)+24)%24];return .1+.95*(p+(q-p)*b)};
  g.add(barras(N,(i,q)=>{const a=Math.PI/2-(i+.5)/N*TAU,l=f(i);q.position.set((1.08+l/2)*Math.cos(a),(1.08+l/2)*Math.sin(a),.02);q.rotation.z=a-Math.PI/2;q.scale.set(1,l,1);const hh=i/4;return gz?gris():hh>18.5||hh<5.5?pal(pp[1],.35+.55*l):pal(pp[0],.35+.6*l)},new RoundedBoxGeometry(.05,1,.16,3,.022),mat({r:.22})));
  g.add(new T.Mesh(new T.TorusGeometry(1.02,.035,12,120),met(E.th=='c'?'#cfd4dd':'#9a9ca3')));const c=new T.Mesh(new T.CylinderGeometry(1,1,.08,96),mw(sueloC(),.18));c.rotation.x=Math.PI/2;c.position.z=-.06;g.add(c);
  if(!gz){['24','6','12','18'].forEach((t,i)=>{const a=Math.PI/2-i/4*TAU;g.add(en(plano(.34,.34,new T.MeshBasicMaterial({map:letra(t,{w:256,h:256,s:140,c:E.th=='c'?'#33353c':'#fff'}),transparent:true,toneMapped:false})),.78*Math.cos(a),.78*Math.sin(a),.02))});
   const lu=new T.Mesh(new T.SphereGeometry(.42,36,28),luzm('#fff3d6'));lu.position.set(0,0,.28);g.add(lu);
   [[.12,.14,.09],[-.15,.02,.07],[.05,-.17,.1]].forEach(([X,Y,r])=>{const z=Math.sqrt(.176-X*X-Y*Y),e=new T.Mesh(new T.SphereGeometry(r,14,10),luzm('#e6d0a0'));e.position.set(X,Y,.28+z-.01);e.scale.z=.2;g.add(e)});
   const a=Math.PI/2-((x.best??22)+.5)/24*TAU,P=V(2.25*Math.cos(a),2.25*Math.sin(a),.16);g.add(cil(V(0,0,.1),P,.018,luzm('#ff4a3d'),.018,8));const b=new T.Mesh(bola,luzm('#ff4a3d'));b.scale.setScalar(.075);b.position.copy(P);g.add(b)}
  junta(g);g.rotation.set(-.36,.24,0);g.position.set(.12,.95,0);g.scale.setScalar(1.12);s.add(g);
  if(!gz){s.add(en(halo(pal(pp[1],.7),8,.8),-.4,1.5,-2.6));const az=dado(5);s.add(barras(34,(i,q)=>{q.position.set((az()-.5)*5,-.6+az()*5,-1.5-az()*2);q.scale.setScalar(.5+az());return'#ffe6b0'},new T.OctahedronGeometry(.04),luzm('#fff')))}
  return{c:[0,1.3,10.6],m:[0,.05,0],f:41,nn:[13,26],luz:[40,34,1]}},
 // tus generos: una canica de cada color por cada pedazo de tu musica
 canicas(s,x){const gz=S.carga,pp=S.pp,G=x.g?.length?x.g:[{f:1,c:'150,150,160'}],az=dado(11),n=60,Rb=1.5,B=[],K=[];
  G.forEach((q,i)=>{const w=Math.max(0,Math.round(q.f*n));for(let j=0;j<w;j++)K.push(i)});if(!K.length)K.push(0);
  K.forEach((k,i)=>B.push({k:K[(i*31)%K.length],r:.2+.13*az(),p:V((az()-.5)*2,-.3+az()*3.4,(az()-.5)*2)}));
  for(let t=0;t<260;t++){for(const b of B)b.p.y-=.02;for(let q=0;q<3;q++){for(let i=0;i<B.length;i++)for(let j=i+1;j<B.length;j++){const a=B[i],b=B[j],d=b.p.clone().sub(a.p),l=d.length()||.01,m=a.r+b.r-l;if(m>0){d.multiplyScalar(m/l/2);a.p.sub(d);b.p.add(d)}}for(const b of B){const c=V(0,.62,0),d=b.p.clone().sub(c),l=d.length();if(b.p.y<1.1&&l>Rb-b.r-.05)b.p.copy(c.add(d.multiplyScalar((Rb-b.r-.05)/l)));else{const hh=Math.hypot(b.p.x,b.p.z),Mx=1.35-b.r;if(hh>Mx){b.p.x*=Mx/hh;b.p.z*=Mx/hh}}if(b.p.y<-.92+b.r)b.p.y=-.92+b.r}}}
  [[.3,3,.1,.24,0],[-.35,3.6,-.2,.2,1],[.75,2.6,-.1,.17,2]].forEach(([X,Y,Z,r,k])=>B.push({k:k%G.length,r,p:V(X,Y,Z)}));
  const cs=G.map(q=>color(q.c.split(',').map(Number)));
  s.add(barras(B.length,(i,q)=>{const b=B[i];q.position.copy(b.p);q.scale.setScalar(b.r);return gz?gris():cs[b.k]},new T.SphereGeometry(1,24,18),mat({r:.08})));
  piso(s,pal(pp[0],.6),-.92);
  const pt=[];for(let i=0;i<=40;i++){const a=-Math.PI/2+i/40*(Math.PI/2+.62);pt.push(new T.Vector2(Math.max(.001,Rb*Math.cos(a)),.62+Rb*Math.sin(a)))}pt.push(new T.Vector2(1.24,1.62),new T.Vector2(1.34,1.76));
  s.add(new T.Mesh(new T.LatheGeometry(pt,72),vid({o:.17})));const bo=new T.Mesh(new T.TorusGeometry(1.34,.045,10,72),vid({o:.6}));bo.rotation.x=Math.PI/2;bo.position.y=1.77;s.add(bo);
  if(!gz)s.add(en(halo(pal(pp[0],.6),8,.8),0,1.2,-3),polvo(30,pp,[5,6,3],.016));
  return{c:[0,2.1,11],m:[0,-.02,0],f:40,nn:[14,26],luz:[50,34,1]}}};
for(const k in ES){const f=ES[k];ES[k]=(...a)=>{try{return f(...a)}catch(e){console.log('MAL '+k+' '+String(e.stack).split('\n').slice(0,4).map(l=>l.slice(-70)).join(' | '));return{c:[0,2,10],m:[0,0,0],f:40,nn:[14,26],luz:[50,34,1]}}}}
corre(ES);
