// Dezzy: escenas de audiolibros (boceto e106, escena fuente design/e102/b-escena.mjs: estante, abierto, noche).
// La app manda: V.va('estante',{libros:['id',..],sel:0}) + V.p(indice) mientras se desliza, V.va('abierto',{id}),
// V.va('noche',{pct:0..1,suena:true}) + V.prog(0..1) + V.suena(true/false), y V.cancion(id) para los colores.
import{T,V,TAU,E,pal,polvo,cl,su,lienzo,pide,copias}from'./motor.js';
import{S,corre,mat,luzm,halo,rb,cil,en,piso,junta,foto}from'./piezas.js';

const P={v:0,on:true};
// madera: veta pintada, una sola vez por tema
const MAD={};
const madera=()=>MAD[E.th]||=lienzo(512,256,c=>{c.fillStyle=E.th=='c'?'#d3a877':E.th=='t'?'#5f4636':'#7a4a2c';c.fillRect(0,0,512,256);let r=9;for(let i=0;i<260;i++){r=(r*16807)%2147483647;c.fillStyle=`rgba(${i%2?'40,18,6':'255,205,150'},${.04+.1*((r%97)/97)})`;c.fillRect(0,r%256,512,1+(r%3))}});
// libro cerrado, de pie: lomo a la izquierda, portada real al frente
function libro(id,w,h,d,c){const g=new T.Group(),m=mat({r:.5,x:{color:c}});g.add(en(rb(w,h,.05,.02,m),0,0,d/2),en(rb(w,h,.05,.02,m),0,0,-d/2),en(rb(.06,h,d+.05,.025,m),-w/2,0,0),en(rb(w*.95,h*.95,d*.9,.01,mat({r:.9,x:{color:'#efe6d4'}})),-.01,0,0));junta(g);
 const p=foto(S.carga?null:id,w*.98,h*.98),u=p.geometry.attributes.uv;for(let i=0;i<u.count;i++)u.setX(i,.5+(u.getX(i)-.5)*w/h);p.position.z=d/2+.03;g.add(p);return g}
// los lomos son copias de una sola caja, y sus tres filos dorados copias de otra: el estante entero sale en dos dibujos
let gL,gF;const lomos=L=>{gL||=rb(.22,1.3,.95,.03,null).geometry;gF||=new T.BoxGeometry(1,1,1);gL.userData.fija=gF.userData.fija=true;const F=[],z=V(0,0,1);
 for(const o of L){o.q=new T.Quaternion().setFromAxisAngle(z,o.r);for(const y of[.34,.28,-.36])F.push({p:V(0,o.h*y,.472).applyQuaternion(o.q).add(o.p),s:V(o.w+.006,.018,.02),q:o.q});o.s=V(o.w/.22,o.h/1.3,1)}
 return[copias(gL,mat({r:.55}),L),copias(gF,mat({r:.3,x:{color:'#e9cf9a'}}),F)]};
// cerros de papel recortado
function cerro(f,c,z,y0=-2,W=6){const s=new T.Shape();s.moveTo(-W,y0);for(let i=0;i<=80;i++){const x=-W+2*W*i/80;s.lineTo(x,f(x))}s.lineTo(W,y0);const m=new T.Mesh(new T.ExtrudeGeometry(s,{depth:.06,bevelEnabled:true,bevelSize:.012,bevelThickness:.012,bevelSegments:2}),mat({r:.8,x:{color:c}}));m.position.z=z;return m}
const casa=(h,c,l)=>{const g=new T.Group(),m=mat({r:.8,x:{color:c}});g.add(en(rb(h,h*.8,h*.5,.02,m),0,h*.4,0));const t=new T.Mesh(new T.CylinderGeometry(.02,h*.82,h*.55,4),mat({r:.7,x:{color:l}}));en(t,0,h*1.06,0,0,Math.PI/4,0);t.scale.z=.7;g.add(t);for(const x of[-.22,.2])g.add(en(rb(h*.2,h*.24,.02,.01,mat({r:0,x:{color:'#ffd58a'}})),x*h,h*.42,h*.26));return g};
const arbol=(h,c)=>{const g=new T.Group();g.add(cil(V(0,0,0),V(0,h*.4,0),h*.04,mat({r:.9,x:{color:'#6b4a35'}})));for(let i=0;i<3;i++){const t=new T.Mesh(new T.ConeGeometry(h*(.26-.06*i),h*.36,7),mat({r:.8,x:{color:c}}));t.position.y=h*(.42+.2*i);g.add(t)}return g};
const estrellas=(L,c)=>copias(new T.OctahedronGeometry(1),luzm(c),L.map(([x,y,z,r])=>({p:V(x,y,z),s:r})));
const arco=v=>new T.TorusGeometry(1.16,.045,14,160,TAU*Math.max(.004,cl(v)));
const SL=[[1,-.62],[1,.98],[2,.1],[2,-1.6],[0,1.0]],FILA=[-.88,.92,2.72];
corre({
 // tu estante: tus libros con su portada de frente, entre los lomos; el elegido se adelanta
 estante(s,x){const th=E.th,pp=S.pp,gz=S.carga,ids=(x.libros||[]).slice(0,SL.length),g=new T.Group(),LL=[],w=mat({r:.5,x:{map:madera()}}),B=[];
  for(const y of[-.95,.85,2.65,4.45])g.add(en(rb(5.4,.13,1.25,.03,w),0,y,-.1));g.add(en(rb(5.4,7.6,.1,.02,mat({r:.8,x:{color:th=='c'?'#e9d9c4':th=='t'?'#3a2d27':'#2a1a12'}})),0,1.6,-.75));
  FILA.forEach((y,j)=>{let X=-2.6,i=0;const oc=SL.map((q,k)=>[q,k]).filter(([q,k])=>q[0]==j&&k<ids.length).map(([q])=>[q[1]-.62,q[1]+.62]);
   while(X<2.6){const h=1.1+((i*53+j*31)%7)*.065,c=pal(pp[(i+j)%2],((i*41+j*17)%10)/10).multiplyScalar(.85),b={h,c,w:.16+(((i+j*3)*37)%5)*.03};i++;const o=oc.find(o=>X+b.w>o[0]&&X<o[1]);if(o){X=o[1];continue}b.p=V(X+b.w/2,y+h/2,-.12);b.r=i%9==7?-.09:0;LL.push(b);X+=b.w+.012}});
  junta(g);g.add(...lomos(LL));
  ids.forEach((id,k)=>{const[j,X]=SL[k],b=libro(id,1,1.42,.2,pal(pp[k%2],.5)),r=(k%2?-.14:.16);en(b,X,FILA[j]+.72,.28,-.08,r,0);g.add(b);B.push({b,x:X,y:FILA[j]+.72,z:.28})});
  s.add(g);const h=halo(pal(pp[0],.7),3.4,.55);s.add(h);
  if(!gz)s.add(polvo(40,pp,[4,6,2],.014));
  return{fija:1,c:[-.9,2,9.6],m:[0,.55,0],f:41,nn:[11,20],luz:[50,30,1],mueve(p){B.forEach((o,i)=>{const k=su(1-Math.abs(p-i));o.b.position.z=o.z+.5*k;o.b.position.y=o.y+.06*k;o.b.scale.setScalar(1+.1*k);if(k>.5)h.position.set(o.x,o.y,-.5)});h.visible=B.length>0}}},
 // el libro se abre y la historia se levanta, con su portada al lado
 abierto(s,x){const pp=S.pp,g=new T.Group();piso(s,pal(pp[0],.6),-.42);g.add(en(rb(3.9,.08,2.6,.04,mat({r:.5,x:{color:pal(pp[0],.6).multiplyScalar(.7)}})),0,-.12,0));
  for(const l of[-1,1])for(let k=0;k<7;k++){const e=new T.PlaneGeometry(1.86,2.44,40,1),p=e.attributes.position;for(let i=0;i<p.count;i++){const u=(p.getX(i)+.93)/1.86,y=p.getY(i);p.setXYZ(i,l*u*1.86,(.06+k*.028)*(1-.1*u)+.2*Math.sin(Math.PI*Math.min(1,u*1.05))*Math.exp(-u*1.3),y)}e.computeVertexNormals();g.add(new T.Mesh(e,mat({r:.9,x:{color:k==6?'#fbf3e3':'#e6dac4',side:T.DoubleSide}})))}
  for(const l of[-1,1])for(let i=0;i<8;i++)g.add(en(rb(1.1-.25*(i%3==2),.012,.03,.005,mat({r:1,x:{color:'#9a8b76'}})),l*1.02,.36-.02*Math.abs(l),.35+i*.105,0,0,l*-.06));
  const c=[pal(pp[1],.75),pal(pp[1],.35),pal(pp[0],.35),pal(pp[0],.7)];[[1.55,.5,0],[1.15,.75,1.4],[.8,.95,3],[.42,.6,5]].forEach(([h,f,o],i)=>g.add(cerro(q=>.25+h*Math.exp(-q*q*.55)*(.72+.3*Math.sin(q*2.6*f+o)+.12*Math.sin(q*7+o)),c[i],-.85+i*.34,.2,1.65-.1*i)));
  g.add(en(casa(.42,'#fbf0dc','#d8573c'),.62,.85,.1,0,-.2,0));[[-.9,.62,.42,.62],[-.55,.55,.55,.46],[1.2,.52,.5,.5]].forEach(([X,Y,Z,h])=>{const t=arbol(h,pal(pp[1],.5));t.position.set(X,Y,Z);g.add(t)});
  for(let i=0;i<3;i++){const n=new T.Group();[[0,0,1],[.2,-.03,.75],[-.2,-.04,.7]].forEach(([q,y,k])=>{const b=new T.Mesh(new T.SphereGeometry(.17,16,12),mat({r:.9,x:{color:'#fff'}}));b.position.set(q,y,0);b.scale.set(k,k*.8,k*.5);n.add(b)});n.position.set([.75,-.1,1.3][i],[2.7,3.2,2.05][i],-.3+.1*i);g.add(n)}
  junta(g);g.add(en(new T.Mesh(new T.SphereGeometry(.42,40,30),luzm('#ffe9c0')),-.72,2.85,-.75));
  g.add(estrellas([...Array(9)].map((_,i)=>[-1.5+i*.38,2.3+.75*Math.abs(Math.sin(i*2.3)),-.5+.3*(i%3),.055]),'#ffe6b0'));
  if(x.id&&!S.carga){const l=libro(x.id,.78,1.1,.14,pal(pp[0],.5));en(l,-1.0,.52,1.3,-.05,.35,.08);g.add(l)}
  g.rotation.set(.12,-.2,0);g.scale.setScalar(.88);g.position.y=-.1;s.add(g);s.add(en(halo(new T.Color('#ffd79a'),3.4,.7),-.6,2.5,-1.4));s.add(en(halo(pal(pp[0],.6),8,.7),0,1.6,-3));
  if(!S.carga)s.add(polvo(50,pp,[5,6,4],.016));return{fija:1,c:[0,2.9,11.2],m:[0,.95,0],f:34,nn:[13,24],luz:[50,34,1.1]}},
 // de noche, dentro del libro: el arco de la luna se llena con el capitulo
 noche(s,x){const cie=E.th=='c',pp=S.pp,g=new T.Group();[[.95,.5,0,1.3],[.8,.8,1.2,.75],[.6,.7,2.6,.2],[.5,.9,4,-.45],[.36,.8,5.4,-1.05]].forEach(([a,f,o,y],i)=>{const c=pal(pp[i%2?0:1],.25+.13*i);if(!cie)c.multiplyScalar(.95-.17*i);g.add(cerro(q=>y+a*(.5*Math.sin(q*f*1.2+o)+.28*Math.sin(q*f*2.7+o*2)),c,-3.4+i*.95,-5))});
  g.add(en(casa(.55,'#f3e3c8','#c9553d'),.85,.18,-1.05,0,-.25,0));
  [[-1.2,.3,-.6,1],[-.85,.12,-.2,.75],[1.5,-.1,-.1,.95],[-1.65,.1,.1,.9],[.25,-.12,.35,.55]].forEach(([X,Y,Z,h])=>{const t=arbol(h,pal(pp[1],.45).multiplyScalar(cie?1:.55));t.position.set(X,Y,Z);g.add(t)});
  [[.3,.3,.2],[-.32,.1,.15],[.05,-.36,.22],[.45,-.2,.11],[-.2,.5,.1]].forEach(([X,Y,r])=>{const z=Math.sqrt(Math.max(0,.77-X*X-Y*Y)),e=new T.Mesh(new T.SphereGeometry(r,16,12),mat({r:1,x:{color:'#e8d3a4'}}));e.position.set(X+0,Y+3.02,z-r*.12-3.8);e.scale.z=.2;e.lookAt(X*3,Y*3+3.02,z*3-3.8);g.add(e)});
  const hu=[[.98,1],[1.1,1.25],[1.02,1.5]];hu.forEach(([X,Y],i)=>{const b=new T.Mesh(new T.SphereGeometry(1,12,10),mat({r:1,x:{color:'#fff',transparent:true,opacity:.6-.15*i}}));b.scale.setScalar(.05+.03*i);b.position.set(X,Y,-1.05);s.add(b)});
  junta(g);s.add(g);
  const lu=new T.Group();lu.add(new T.Mesh(new T.SphereGeometry(.88,48,36),luzm(cie?'#e7dcc0':'#fff3d6')));
  const a0=new T.Mesh(new T.TorusGeometry(1.16,.02,10,120),new T.MeshBasicMaterial({color:cie?'#5d6a72':'#fff',transparent:true,opacity:cie?.5:.35})),a1=new T.Mesh(arco(P.v),luzm(pal(pp[0],.7))),pu=new T.Mesh(new T.SphereGeometry(1,12,10),luzm(cie?pal(pp[0],.35):'#fff'));pu.scale.setScalar(.09);lu.add(a0,a1,pu);lu.position.set(0,3.02,-3.8);s.add(lu);
  const ha=halo(new T.Color('#ffd79a'),6.5,.75);ha.position.set(0,3.02,-4.4);s.add(ha);
  let ult=-1;const pon=()=>{ult=P.v;a1.geometry.dispose();a1.geometry=arco(P.v);const q=Math.PI/2-TAU*cl(P.v);a1.rotation.z=q;pu.position.set(1.16*Math.cos(q),1.16*Math.sin(q),0)};pon();
  // estrellas con hilo de luz; el reparto es fijo (sin azar por cuadro)
  const L=[],H=[];let r=7;const az=()=>(r=(r*16807)%2147483647)/2147483647;for(let i=0;i<16;i++){const X=(az()-.5)*4.4,Y=2+az()*3.2,Z=-3+az()*2.5,k=.04+.04*az();if(Math.hypot(X,Y-3.02)<1.35)continue;L.push([X,Y,Z,k]);H.push({p:V(X,(Y+8)/2,Z),s:V(1,(8-Y)/2,1)})}
  s.add(estrellas(L,cie?'#c9a76a':'#ffe6b0'));s.add(copias(new T.CylinderGeometry(.003,.003,2,4),new T.MeshBasicMaterial({color:cie?'#c9b9a0':'#ffffff',transparent:true,opacity:.35}),H));
  return{c:[0,1.7,8.8],m:[0,1.35,0],f:38,nn:[8.5,20],luz:[50,24,1],tic(t){if(Math.abs(P.v-ult)>.002)pon();const k=P.on?1:0;lu.position.y=3.02+.035*Math.sin(t*.7)*k;ha.material.opacity=(cie?.4:.75)*(.9+.1*Math.sin(t*1.1)*k)}}}
},{
 /** avance del capitulo (0..1): redibuja solo el arco */
 prog(v){P.v=cl(+v||0);pide()},
 /** suena o esta en pausa: la luna respira solo si suena */
 suena(b){P.on=!!b;pide()}});
