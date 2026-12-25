// Dezzy: escenas del reconocedor (bocetos e116 y e117, escena fuente design/e102/o-escena.mjs).
// El sonido es un paisaje redondo; sus picos son las estrellas de la huella.
// La app manda: V.tinta(..)/V.cancion(id) para los colores, V.va('oye'|'limpia'|'hallada'|'letra'|'fiesta'|'guarda'|'celular'|'voz'|'nada',{datos}),
// V.nivel(0..1) con lo fuerte que suena, V.paso(1..5) con el intento, V.p(0..1) con el avance de la cancion en 'letra'.
import{T,V,TAU,E,cl,su,pal,polvo,pide,dado,bola,gris,color,copias}from'./motor.js';
import{S,corre,mat,met,luzm,vid,halo,piso,rb,cil,en,NB,neg,suave,letra,onda,barras,plano,malla,telefono,caratula,vinilo,microf}from'./piezas.js';

const G={tg:0,lv:0,paso:1},nid=x=>x==null?null:String(x),bl=new T.Color('#fff');
const alt=(a,r,k=1)=>{const w=.5+.5*Math.sin(a*3+r*2.1),q=Math.sin(a*7-r*3.4)*Math.sin(a*2+r*1.3),z=Math.sin(a*13+r*5)*.5+.5;return k*su((r-.75)/.7)*(1-.45*su((r-2.6)/1.6))*(.08+.62*w*w*(.35+.65*z)+.34*q*q)};
/** el paisaje: superficie brillante con aros de luz encima. gr = sin color */
function paisaje(k,o={}){const pp=S.pp,g=new T.Group(),A=170,N=54,r0=.04,r1=o.r||3.9,P=[],C=[],I=[],B=new T.BufferGeometry(),gz=gris(),c='c'==E.th;
 const col=(a,h)=>o.gr?gz.clone().multiplyScalar(.6+h):pal(pp[0],cl(.12+h*.95)).lerp(pal(pp[1],cl(.12+h*.95)),.5+.5*Math.sin(a+.6)).multiplyScalar(c?.8+h*.5:.22+h*1.15);
 for(let j=0;j<=N;j++)for(let i=0;i<=A;i++){const a=i/A*TAU+Math.PI,r=r0+(r1-r0)*j/N,h=alt(a,r,k),q=col(a,h/Math.max(k,.3));P.push(r*Math.sin(a),h,r*Math.cos(a));C.push(q.r,q.g,q.b);if(j<N&&i<A){const n=j*(A+1)+i;I.push(n,n+A+1,n+1,n+1,n+A+1,n+A+2)}}
 B.setAttribute('position',new T.Float32BufferAttribute(P,3));B.setAttribute('color',new T.Float32BufferAttribute(C,3));B.setIndex(I);B.computeVertexNormals();g.add(new T.Mesh(B,mat({vc:1,r:.3,x:{side:T.DoubleSide}})));
 for(let j=0;j<14;j++){const r=.75+j*(r1-.85)/14,L=[];for(let i=0;i<130;i++){const a=i/130*TAU;L.push(V(r*Math.sin(a),alt(a,r,k)+.013,r*Math.cos(a)))}
  g.add(new T.Mesh(new T.TubeGeometry(new T.CatmullRomCurve3(L,true),150,.0095,4,true),new T.MeshBasicMaterial({color:o.gr?gz.clone().lerp(bl,.3):pal(pp[j%2],.55).lerp(bl,c?0:.25),transparent:true,opacity:(1-j/14*.75)*(o.gr?.5:.9)})))}
 return g}
/** muchos hilos rectos en un dibujo: [desde, hasta, color] */
const hilos=(L,r,op)=>{const d=V(0,0,0);return copias(new T.CylinderGeometry(1,1,1,6),new T.MeshBasicMaterial({transparent:true,opacity:op,depthWrite:false}),L.map(([a,b,c])=>{d.copy(b).sub(a);const l=d.length();return{p:a.clone().lerp(b,.5),q:new T.Quaternion().setFromUnitVectors(V(0,1,0),d.normalize()),s:V(r,l,r),c}}))};
/** estrellas unidas: la huella. Devuelve ver(n) para mostrar solo las primeras */
function huella(s,L,o={}){const pp=S.pp,g=new T.Group(),gz=gris(),c=i=>o.gr?gz.clone().lerp(bl,.35):pal(pp[i%2],.5+.5*((i*.37)%1)).lerp(bl,E.th=='c'?0:.35),z=i=>(o.s||.05)*(.65+.8*((i*.61)%1)),P=[];
 P.push([copias(bola,new T.MeshBasicMaterial(),L.map((p,i)=>({p,s:z(i),c:c(i)}))),i=>i]);
 if(!o.gr)P.push([copias(new T.PlaneGeometry(1,1),new T.MeshBasicMaterial({map:suave(),transparent:true,opacity:.75,depthWrite:false,blending:NB()}),L.map((p,i)=>({p,s:(o.s||.05)*9,c:c(i)}))),i=>i]);
 if(o.y)P.push([hilos(L.map((p,i)=>[p,V(p.x,o.y(p),p.z),c(i)]),.004,.35),i=>i]);
 const un=(o.un||[]).filter(([a,b])=>L[a]&&L[b]);if(un.length)P.push([hilos(un.map(([a,b])=>[L[a],L[b],c(a)]),.0075,o.gr?.3:.8),n=>un.filter(([a,b])=>a<n&&b<n).length]);
 P.forEach(([m])=>g.add(m));s.add(g);return n=>P.forEach(([m,f])=>m.count=f(n))}
const cad=n=>[...Array(n)].map((_,i)=>[i,(i+1)%n]);
const CAMO={c:[0,3.5,8.4],m:[0,-.05,0],f:45,nn:[8,15],luz:[50,30,1.1]};
/** el nivel real del sonido, suavizado */
const sigue=dt=>{G.lv+=(G.tg-G.lv)*(E.quieto?1:Math.min(1,dt*9));return E.quieto?.5:G.lv};
corre({
 // escucha: el paisaje sube con el sonido y la huella se va completando
 oye(s){const pp=S.pp,gr=S.carga;if(!gr)s.add(en(halo(pal(pp[0],.6),9,.6),0,1.6,-3));const t0=paisaje(gr?.35:1.25,{gr});s.add(t0);const m=microf({c:'#fff'});m.scale.setScalar(.72);m.position.set(0,.85,0);m.rotation.y=.4;s.add(m);if(gr)return CAMO;
  const L=[...Array(17)].map((_,i)=>{const l=i%2?1:-1,f=(i*.618)%1;return V(l*(.75+1.35*f),1.25+((i*.71)%1)*.95,-1.1+((i*.37)%1)*1.1)}),ver=huella(s,L,{y:p=>alt(Math.atan2(p.x,p.z),Math.hypot(p.x,p.z),.9),un:[...Array(15)].map((_,i)=>[i,i+2])});
  s.add(polvo(40,pp,[6,5,5],.018));let q=G.paso*3+2;ver(q);
  return{...CAMO,tic(t,dt){const v=sigue(dt),n=Math.min(17,G.paso*3+2);if(n!=q){q=n;ver(q)}t0.scale.y=.42+.75*v;t0.rotation.y=E.quieto?0:t*.05;m.position.y=.85+.05*v;if(!E.quieto)pide(60)}}},
 // el ruido cae en el aro y sale limpio
 limpia(s){const pp=S.pp,az=dado(41);s.add(en(halo(pal(pp[0],.6),8,.8,5),0,.2,-2));const n=360,D=[...Array(n)].map(()=>({y:az(),a:az()*TAU,r:Math.sqrt(az()),g:az()*6,s:.035+az()*.085}));
  const cae=(i,q,t)=>{const d=D[i],y=(d.y+1-(t*.13)%1)%1,r=(.25+1.75*y)*d.r;q.position.set(r*Math.cos(d.a),.6+y*2.9,r*Math.sin(d.a)*.8);q.rotation.set(d.g+t,d.g*2,t*.6);q.scale.setScalar(d.s*su(y*8))};
  const M=barras(n,(i,q)=>cae(i,q,0),new T.TetrahedronGeometry(1,0),mat({r:.55,x:{color:E.th=='c'?'#8d929c':'#8b8d96'}}));s.add(M);
  const a=new T.Group();a.add(new T.Mesh(new T.TorusGeometry(1.62,.15,16,96),met('#d9dbe0',.18)),new T.Mesh(new T.TorusGeometry(1.45,.03,8,96),luzm(pal(pp[0],.6))));const w=malla('#000','#fff',18);w.repeat.set(2,2);a.add(new T.Mesh(new T.CircleGeometry(1.45,64),new T.MeshBasicMaterial({color:pal(pp[0],.5),alphaMap:w,transparent:true,opacity:.75,side:T.DoubleSide,depthWrite:false})));
  for(let i=0;i<3;i++){const k=i/3*TAU+.5;a.add(en(rb(.34,.5,.4,.08,neg()),1.66*Math.cos(k),1.66*Math.sin(k),0,0,0,k))}a.rotation.x=Math.PI/2;a.position.y=.55;s.add(a);
  const O=[];for(let j=0;j<9;j++){const L=[],r=1.22-.028*j;for(let i=0;i<90;i++){const b=i/90*TAU;L.push(V(r*Math.sin(b),.11*Math.sin(b*6+j*.55),r*Math.cos(b)))}const o=new T.Mesh(new T.TubeGeometry(new T.CatmullRomCurve3(L,true),130,.05,8,true),mat({r:.2,x:{color:pal(pp[j%2],j/9)}}));o.position.y=.18-j*.27;s.add(o);O.push(o)}
  return{c:[0,1.9,8.6],m:[0,.35,0],f:43,luz:[50,40,1.1],tic(t,dt){if(E.quieto)return;const v=sigue(dt);M.pon((i,q)=>cae(i,q,t));O.forEach((o,j)=>{o.rotation.y=t*.35;o.scale.y=.5+1.6*v;o.position.y=.18-j*.27-.05*Math.sin(t*2-j*.5)});pide(60)}}},
 // encontrada: la portada sale del paisaje con su disco y su huella alrededor
 hallada(s,x){const pp=S.pp,gr=S.carga,id=nid(x.id);if(!gr)s.add(en(halo(pal(pp[0],.6),9,.9),0,1.9,-2.6));const g=new T.Group();g.add(paisaje(.3,{gr}));g.position.y=-.55;s.add(g);
  const j=new T.Group(),v=vinilo(1.2,id,{col:1});j.add(v);j.rotation.x=Math.PI/2-.12;j.position.set(.66,1.62,-.25);s.add(j);const f=caratula(id,1.95);en(f,-.38,1.55,.2,-.06,.2,.02);s.add(f);
  const L=[...Array(20)].map((_,i)=>{const a=i/20*TAU,k=1+.13*Math.sin(i*2.4);return V(1.78*k*Math.sin(a)+.1,1.6+1.62*k*Math.cos(a),-.75)});huella(s,L,{gr,s:.055,un:cad(20)});if(!gr)s.add(polvo(50,pp,[6,5,4],.02));
  return{c:[0,2.5,9],m:[0,.35,0],f:43,nn:[9,16],luz:[50,30,1.2],tic(t){if(E.quieto||gr)return;v.rotation.y=t*.5;f.rotation.y=.2+.05*Math.sin(t*.7);f.position.y=1.55+.03*Math.sin(t*1.1);pide(60)}}},
 // la letra: el disco enorme y un arco de luz en el segundo exacto
 letra(s,x){const pp=S.pp,id=nid(x.id);s.add(en(halo(pal(pp[0],.6),10,.8),0,2.6,-2));const j=new T.Group(),v=vinilo(1.62,id,{col:1});j.add(v);j.rotation.x=Math.PI/2-.16;j.position.set(0,2.05,-.4);s.add(j);
  const w=new T.Group(),n=200,q=[...Array(n+1)].map((_,i)=>{const a=Math.PI/2-i/n*TAU;return V(1.8*Math.cos(a),1.8*Math.sin(a),0)}),A=new T.TubeGeometry(new T.CatmullRomCurve3(q),n,.045,8),a=new T.Mesh(A,luzm(pal(pp[0],.7)));a.frustumCulled=false;w.add(a);
  if(E.th!='c')w.add(new T.Mesh(new T.TorusGeometry(1.8,.014,6,120),new T.MeshBasicMaterial({color:'#fff',transparent:true,opacity:.3})));const b=new T.Mesh(bola,luzm(E.th=='c'?pal(pp[0],.5):'#fff'));b.scale.setScalar(.12);const h=halo(pal(pp[0],.8),1.4,.9);w.add(b,h);w.position.copy(j.position);w.rotation.x=-.16;s.add(w);s.add(polvo(40,pp,[6,5,4],.02));
  return{c:[0,.7,9.4],m:[0,.35,0],f:43,luz:[50,24,1.2],mueve(k){k=cl(k);const g=k*TAU,z=Math.PI/2-g;A.setDrawRange(0,Math.round(k*n)*48);b.position.set(1.8*Math.cos(z),1.8*Math.sin(z),0);h.position.copy(b.position)},tic(t){if(E.quieto||S.x.on===false)return;v.rotation.y=t*.5;pide(60)}}},
 // fiesta: bola de espejos y las portadas de lo que ha sonado bailando alrededor
 fiesta(s,x){const pp=S.pp,y=-.55;piso(s,pal(pp[0],.6),y,10);s.add(en(halo(pal(pp[0],.6),8,.7),0,2.3,-2));const R0=.86,B=new T.Group(),n=24,L=[],q=new T.Object3D();for(let j=0;j<n;j++){const f=(j+.5)/n*Math.PI,m=Math.round(48*Math.sin(f));for(let i=0;i<m;i++)L.push([f,i/m*TAU])}
  B.add(copias(new T.BoxGeometry(.1,.1,.03),mat({r:.1,x:{metalness:.9}}),L.map(([f,a],i)=>{const u=V(Math.sin(f)*Math.cos(a),Math.cos(f),Math.sin(f)*Math.sin(a)),b=(i*.618)%1;q.position.copy(u).multiplyScalar(R0);q.lookAt(u.clone().multiplyScalar(3));return{p:q.position.clone(),q:q.quaternion.clone(),s:1,c:pal(pp[i%2],b).lerp(bl,b>.8?.85:.15)}})));
  B.add(new T.Mesh(new T.SphereGeometry(R0*.985,32,20),neg()));B.position.set(0,2.55,0);B.rotation.set(.2,.3,0);s.add(B);s.add(cil(V(0,3.4,0),V(0,6,0),.025,met()));
  const W=new T.Group();for(let i=0;i<9;i++){const a=i/9*TAU+.3,p=V(2.9*Math.cos(a),y+.02,1.9*Math.sin(a)),c=pal(pp[i%2],i/9),e=plano(.55,.55,new T.MeshBasicMaterial({map:suave(),color:c,transparent:true,opacity:.9,blending:NB(),depthWrite:false}));e.rotation.x=-Math.PI/2;e.position.copy(p);W.add(e);
   const h=new T.Mesh(new T.CylinderGeometry(.03,.24,B.position.distanceTo(p),16,1,true),new T.MeshBasicMaterial({color:c,transparent:true,opacity:E.th=='c'?.1:.13,blending:NB(),depthWrite:false,side:T.DoubleSide})),d=p.clone().sub(B.position);h.position.copy(B.position).addScaledVector(d,.5);h.quaternion.setFromUnitVectors(V(0,-1,0),d.normalize());W.add(h)}s.add(W);
  const F=[];[4,3,5,2,6,1,7,0,8].forEach((i,o)=>{const id=nid((x.ids||[])[o]);if(id==null)return;const a=-.95+i*.62,z=2.05*Math.cos(a),f=caratula(id,z>1?.92:.72,z>0?1:.55,160),h=.42+(z<0?.6:0)+.08*Math.sin(i*2);en(f,2.05*Math.sin(a)*.92,h,z,-.05,Math.sin(a)*-.35,i%2?.05:-.05);s.add(f);F.push([f,h,i])});s.add(polvo(50,pp,[6,6,4],.02));
  return{c:[0,1.7,9.6],m:[0,.25,0],f:43,luz:[50,28,1.2],tic(t){if(E.quieto||S.x.on===false)return;B.rotation.y=.3+t*.3;W.rotation.y=t*.12;F.forEach(([f,h,i])=>f.position.y=h+.05*Math.sin(t*1.6+i));pide(60)}}},
 // sin internet: cada sonido espera guardado en su capsula
 guarda(s,x){const pp=S.pp,y=-.45,k0=cl(x.n||1,1,3);piso(s,pal(pp[0],.5),y,10);s.add(en(halo(pal(pp[0],.6),8,.8),0,1.1,-2));const Q=[];
  [[0,0,.9,1.05],[-1.36,1,-.6,.8],[1.36,2,-.6,.8]].slice(0,k0).forEach(([X,k,z,e])=>{const g=new T.Group(),c=pal(pp[k%2],.35+k*.25),f=(i,q,t)=>{q.position.set((i-7)*.072,1.25,0);q.scale.y=(.16+1.15*onda(i+k*9,1.4)*Math.sin((i+1)/16*Math.PI))*(1+.12*Math.sin(t*1.8+i*.6));return c.clone().lerp(bl,(i%4)*.09)},B=barras(15,(i,q)=>f(i,q,0),new T.CapsuleGeometry(.024,1,4,8),new T.MeshBasicMaterial());g.add(B);Q.push([B,f]);g.add(en(halo(c,2.5,.6),0,1.25,-.1));
   const v=new T.Mesh(new T.CapsuleGeometry(.74,1,10,40),vid({o:E.th=='c'?.25:.09}));v.material.side=T.FrontSide;v.position.y=1.25;g.add(v);for(const b of[-1,1]){const t=new T.Mesh(new T.CylinderGeometry(.6,.6,.2,48),met());t.position.y=1.25+b*1.12;g.add(t);const u=new T.Mesh(new T.TorusGeometry(.6,.035,8,56),luzm(c));u.rotation.x=Math.PI/2;u.position.y=1.25+b*1.02;g.add(u)}g.scale.setScalar(e);en(g,X,y,z,0,-X*.12,0);s.add(g)});s.add(polvo(40,pp,[5,5,3],.02));
  return{c:[0,1.5,9.2],m:[0,.15,0],f:41,luz:[50,34,1.1],tic(t){if(E.quieto)return;Q.forEach(([B,f])=>B.pon((i,q)=>f(i,q,t)));pide(60)}}},
 // lo que suena en este celular
 celular(s){const pp=S.pp;s.add(en(halo(pal(pp[0],.6),9,.9),0,1.2,-2));const g=new T.Group();g.add(telefono(null,2.9));const f=(i,q,t,v)=>{q.position.set((i-9)*.06,.1,.09);q.scale.y=.1+(.25+1.1*v)*onda(i+t*4,1.1)*(.4+.6*Math.sin((i+1)/20*Math.PI));return pal(pp[i%2],i/19)},B=barras(19,(i,q)=>f(i,q,0,.6),new T.CapsuleGeometry(.024,1,4,8),new T.MeshBasicMaterial());g.add(B);
  const O=[];for(let i=0;i<5;i++)for(const l of[-1,1]){const r=1.05+i*.26,h=1.5-.12*i,a=new T.Mesh(new T.TorusGeometry(r,.045-.006*i,8,48,h),new T.MeshBasicMaterial({color:pal(pp[i%2],.3+i*.14),transparent:true,opacity:1-.17*i}));a.rotation.z=(l>0?0:Math.PI)-h/2;a.position.z=-.05*i;g.add(a);O.push([a,i])}
  g.scale.setScalar(.92);en(g,0,.72,.3,-.1,-.3,.05);s.add(g);const p=paisaje(.45,{r:4.2});p.position.y=-1.75;s.add(p);s.add(polvo(40,pp,[6,6,3],.02));
  return{c:[0,1.7,9.6],m:[0,.15,0],f:43,nn:[10,17],luz:[50,34,1.1],tic(t,dt){const v=sigue(dt);if(E.quieto)return;B.pon((i,q)=>f(i,q,t,v));O.forEach(([a,i])=>a.scale.setScalar(1+.05*v*Math.sin(t*5-i)));p.scale.y=.6+.8*v;g.rotation.y=-.3+.06*Math.sin(t*.6);pide(60)}}},
 // por letra: lo que dijiste sale del microfono en una cinta
 voz(s,x){const pp=S.pp;s.add(en(halo(pal(pp[0],.6),9,.8),.3,1.7,-2.4));const m=microf();m.scale.setScalar(.6);en(m,-1.05,.42,1.1,.05,.45,.26);s.add(m);const D=(x.w||[]).slice(0,5),j=(5-D.length)/2;D.forEach((w,k)=>{const i=k+j,q=Math.abs(i-2),L=1.08-.07*q,e=plano(2.5*L,.625*L,new T.MeshBasicMaterial({map:letra(String(w),{s:120,c:E.th=='c'?'#17171b':'#fff'}),transparent:true,toneMapped:false,opacity:cl(1-.4*q,.34),side:T.DoubleSide,depthWrite:false}));e.material.depthTest=false;e.renderOrder=3;en(e,.4+.1*Math.sin(i*1.4),2.5-i*.47,.2-.35*q,0,-.24,.05);s.add(e)});
  const O=[];for(let i=0;i<7;i++){const L=[];for(let j=0;j<=40;j++){const k=j/40;L.push(V(-.85+k*2.9,1+k*1.3+(.12+.3*k)*Math.sin(k*7+i*.55)+(i-3)*.05,1.2-k*2.6))}const o=new T.Mesh(new T.TubeGeometry(new T.CatmullRomCurve3(L),70,.014,6),new T.MeshBasicMaterial({color:pal(pp[i%2],i/7),transparent:true,opacity:.6}));s.add(o);O.push(o)}s.add(polvo(40,pp,[6,6,3],.02));
  return{c:[0,1.6,9.2],m:[0,.55,0],f:43,luz:[60,30,1.1],tic(t){if(E.quieto)return;O.forEach((o,i)=>o.position.y=.05*Math.sin(t*1.7+i*.7));m.rotation.z=.26+.03*Math.sin(t);pide(60)}}},
 // no la reconocio: todo en calma y sin color
 nada(s){s.add(paisaje(.22,{gr:1}));const m=microf({c:'#77777f'});m.scale.setScalar(.72);en(m,0,.95,0,0,.4,0);s.add(m);const L=[...Array(26)].map((_,i)=>V(((i*.618)%1-.5)*4.4,1+((i*.37)%1)*1.7,-1.6+((i*.53)%1)*2.2));huella(s,L,{gr:1,s:.045,un:[[0,13],[5,18],[7,20],[11,3]]});return{...CAMO,luz:[50,30,.4]}}
},{
 /** que tan fuerte suena, 0..1 (unas 12 veces por segundo mientras escucha) */
 nivel(x){G.tg=cl(+x||0);pide(120)},
 /** en que intento va, 1..5: la huella tiene mas estrellas */
 paso(n){G.paso=cl(+n||1,1,5);pide(200)}});
