// Dezzy: escenas de dispositivos (boceto e103, escena fuente design/e102/a-escena.mjs: sala, elige, pasa).
// La app manda: V.va('sala',{id}), V.va('elige',{id,tipos:['tele','bocina',...],act:0}), V.va('pasa',{id,de:'tele',a:'bocina'}),
// V.p(indice) mientras el plato gira, V.cancion(id) para los colores.
import{T,V,TAU,E,pal,polvo}from'./motor.js';
import{S,corre,mat,luzm,halo,piso,rb,cil,en,aro,cable,NB,tele,telefono,bocina,laptop,audif,caratula}from'./piezas.js';

const ARO=()=>E.th=='c'?'#e2e5eb':'#19191d';
// cada aparato: [como se hace, cuanto sube su centro sobre el plato]
const AP={
 tele:[id=>tele(id,2.3),1.06],
 bocina:[()=>bocina('#fff',1.7,'#888'),.85],
 laptop:[id=>laptop(id,1.75),.06],
 audifonos:[()=>{const a=audif(),g=new T.Group();a.scale.setScalar(.72);a.position.y=-.02;g.add(a);return g},.72],
 telefono:[id=>telefono(id,1.7),.86]};
// para el cambio: [como se hace, cuanto baja su base bajo el centro]
const GR={tele:[id=>tele(id,2.6),-1.1],bocina:[()=>bocina('#fff',2,pal(S.pp[0],.7)),-1],laptop:[id=>laptop(id,2.4),-.06],audifonos:[()=>{const a=audif(),g=new T.Group();a.scale.setScalar(1.1);g.add(a);return g},-.9],telefono:[id=>telefono(id,2),-1]};
// en la hoja el cuadro es ancho y bajito: ahi se acerca la camara
const F=()=>E.W>E.H?21:39;
const nid=x=>x.id==null?null:String(x.id);
corre({
 // conectado: la tele prendida con tu portada y el hilo de luz que sale del telefono
 sala(s,x){const pp=S.pp,y=-1.05,id=nid(x);piso(s,pal(pp[0],.5),y,10);s.add(en(halo(pal(pp[0],.55),10,.85,8),0,1.55,-1.6));
  const t=tele(id,3.75);en(t,0,1.35,-1,0,0,0);s.add(t);s.add(en(rb(4.4,.62,1.1,.08,mat({r:.5,x:{color:E.th=='c'?'#d6c3aa':'#2a211b'}})),0,-.35,-1));
  const m=tele(id,3.75);en(m,0,-3.45,-1);m.scale.y=-1;m.traverse(o=>{if(o.isMesh){o.material=o.material.clone();o.material.transparent=true;o.material.opacity=.16}});s.add(m);
  const f=telefono(id,1.75);en(f,1.1,-.1,1.9,-.3,-.4,.1);s.add(f);
  const c=pal(pp[0],.65),pts=[V(1.05,.72,1.8),V(.9,1.25,1.5),V(.2,.95,1),V(-.9,0,.6),V(-1.3,.05,-.3),V(-1,.45,-.9)];
  s.add(cable(pts,.03,luzm(c)));s.add(cable(pts,.075,new T.MeshBasicMaterial({color:c,transparent:true,opacity:.22,blending:NB(),depthWrite:false})));
  if(!S.carga)s.add(polvo(40,pp,[5,5,4],.02));return{c:[.15,1.6,12.2],m:[.05,E.W>E.H?.55:-.05,0],f:F(),luz:[50,30,1.1]}},
 // elegir: tus aparatos en un plato giratorio, el que suena esta en la luz
 elige(s,x){const pp=S.pp,y=-.9,id=nid(x),L=(x.tipos||[]).filter(k=>AP[k]).slice(0,6),n=Math.max(1,L.length);piso(s,pal(pp[0],.5),y-.13,9);
  const r=new T.Group(),p=new T.Mesh(new T.CylinderGeometry(3.15,3.2,.2,140),mat({r:.8,x:{color:E.th=='c'?'#eef0f4':'#0e0e12'}}));p.position.y=y;r.add(p);
  const a=new T.Mesh(new T.TorusGeometry(3.17,.025,12,180),luzm(pal(pp[0],.6)));a.rotation.x=Math.PI/2;a.position.y=y+.02;r.add(a);
  const R=n>4?2.15:2;L.forEach((k,i)=>{const q=i*TAU/n,o=AP[k][0](id);en(o,R*Math.sin(q),AP[k][1]+y+.1,R*Math.cos(q),0,-R*Math.sin(q)*.11,0);r.add(o)});
  s.add(r);
  if(!S.carga){const c=new T.Mesh(new T.CylinderGeometry(.5,1.7,5,64,1,true),new T.ShaderMaterial({transparent:true,depthWrite:false,side:T.DoubleSide,blending:NB(),uniforms:{c:{value:pal(pp[0],.65)}},vertexShader:'varying vec2 u;void main(){u=uv;gl_Position=projectionMatrix*modelViewMatrix*vec4(position,1.);}',fragmentShader:'varying vec2 u;uniform vec3 c;void main(){gl_FragColor=vec4(c,.32*pow(u.y,1.3));}'}));c.position.set(0,1.7,R*.97);s.add(c);s.add(polvo(40,pp,[6,5,5],.02))}
  return{c:[0,4.6,13.6],m:[0,E.W>E.H?-.1:-.65,0],f:F(),nn:[14.5,24],luz:[50,30,1],mueve(v){r.rotation.y=-v*TAU/n}}},
 // cambio: la portada viaja del aparato de antes al nuevo
 pasa(s,x){const pp=S.pp,y=-1.3,id=nid(x),de=GR[x.de]||GR.tele,a=GR[x.a]||GR.bocina;piso(s,pal(pp[1],.6),y,10);
  const t=de[0](id);en(t,-.75,1.1-de[1],-1.9,0,.3,0);t.traverse(e=>{if(e.isMesh&&e.material.isMeshBasicMaterial){e.material=e.material.clone();e.material.color.set('#3a3a3a')}});s.add(t);
  s.add(cil(V(-.75,y,-1.9),V(-.75,1.08,-1.9),.62,mat({r:.4,x:{color:ARO()}})));s.add(cil(V(1,y,1.1),V(1,-.95,1.1),1,mat({r:.4,x:{color:ARO()}})));
  const b=a[0](id);en(b,1,-.95-a[1]+.05,1.1);s.add(b);s.add(en(halo(pal(pp[0],.6),5.5,.8),1,.2,.4));
  const C=new T.CatmullRomCurve3([V(-.6,2.6,-1.6),V(.6,3.7,-.8),V(1.15,2.7,.3),V(1,1.15,1.1)]);
  if(id)for(let i=0;i<5;i++){const f=caratula(id,1.15-.13*i,.3+.17*i);f.position.copy(C.getPoint(.12+i*.17));f.rotation.set(.1,.4-.25*i,.15*i);s.add(f)}
  s.add(new T.Mesh(new T.TubeGeometry(C,90,.025,12),luzm(pal(pp[0],.65))));
  for(let i=0;i<3;i++){const o=aro(1.2+i*.42,1.225+i*.42,new T.MeshBasicMaterial({color:pal(pp[0],.7),transparent:true,opacity:.7-.2*i}),y+.03);o.position.x=1;o.position.z=1.1;s.add(o)}
  if(!S.carga)s.add(polvo(60,pp,[5,6,5],.022));return{c:[.1,2.3,13.4],m:[.1,E.W>E.H?1.15:.55,0],f:E.W>E.H?28:39,luz:[60,50,1]}}});
