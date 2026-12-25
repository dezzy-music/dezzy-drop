// Dezzy: el fondo 3D del locutor del DJ en el reproductor (boceto e102-locutor, escena fuente design/e102/a-escena.mjs: habla, suena, entrega).
// El retrato del DJ NO esta aqui: la app lo dibuja encima (recorte transparente) en el punto (0.5, 0.31) de la pantalla; todo lo de aqui se acomoda alrededor de ese punto.
// La app manda: V.va('habla',{}), V.va('suena',{id}), V.va('entrega',{id,ids:[id2,id3]}), V.voz(0..1) con el nivel real de la voz,
// V.gira(true|false) si la cancion suena, V.cancion(id) para los colores.
import{T,V,TAU,E,pal,polvo,pide,cl}from'./motor.js';
import{S,corre,mat,luzm,halo,aro,en,barras,onda,vinilo,caratula,microf}from'./piezas.js';

const FX=.5,FY=.31;
/** el punto de la pantalla (fracciones 0..1) llevado al plano z, con la misma camara de las tres escenas */
function pt(fx,fy,z){const a=E.W/E.H,b=390/800;let f=43;if(a<b)f=2*Math.atan(Math.tan(f*Math.PI/360)*b/a)*180/Math.PI;const c=new T.PerspectiveCamera(f,a,.1,100);c.position.set(0,1.35,9.2);c.lookAt(0,.95,0);c.updateMatrixWorld();
 const d=V(fx*2-1,1-fy*2,.5).unproject(c).sub(c.position).normalize();return c.position.clone().addScaledVector(d,(z-c.position.z)/d.z)}
const CAM={c:[0,1.35,9.2],m:[0,.95,0],f:43};
const G={lv:0,tg:0};
const col=(pp,i,a)=>pal(pp[i%2],.5+.45*Math.sin(a*2));
const nid=v=>v==null?null:String(v);

corre({
 // habla: el aro de luz es su voz (late con el nivel real), el microfono queda en primer plano
 habla(s){const pp=S.pp,z=-1.3,c=pt(FX,FY,z),R=pt(.93,FY,z).x-c.x,n=120,r0=R*.97;
  s.add(en(halo(pal(pp[0],.6),R*5.4,.75),c.x,c.y,-2.4));
  const bar=(i,q,t,lv)=>{const a=i/n*TAU,L=R*(.06+.32*onda(i%(n/2)+t*5,1.3)*(.3+.7*lv));q.position.set(c.x+(r0+L/2)*Math.sin(a),c.y+(r0+L/2)*Math.cos(a),z);q.rotation.z=-a;q.scale.y=L;return col(pp,i,a)};
  G.lv=E.quieto?.4:0;const B=barras(n,(i,q)=>bar(i,q,0,G.lv),new T.CapsuleGeometry(R*.024,1,6,12),mat({r:.35}));s.add(B);
  const a=new T.Mesh(new T.TorusGeometry(r0*.94,R*.012,12,160),luzm(pal(pp[0],.7)));a.position.copy(c);a.position.z=z;s.add(a);
  const ri=[0,1,2].map(i=>{const o=new T.Mesh(new T.TorusGeometry(R*(1.72+.3*i),R*.007,8,160),new T.MeshBasicMaterial({color:pal(pp[i%2],.6),transparent:true,opacity:.5-.14*i}));o.position.set(c.x,c.y,z-.3-i*.3);s.add(o);return o});
  const m=microf();m.scale.setScalar(.62);const p=pt(.17,.76,1.9);en(m,p.x,p.y,p.z,.12,.5,.3);s.add(m);
  s.add(polvo(40,pp,[6,7,4],.02));
  return{...CAM,luz:[50,28,1.2],
   tic(t,dt){const tg=E.quieto?.4:G.tg;G.lv+=(tg-G.lv)*(E.quieto?1:Math.min(1,dt*14));if(!E.quieto){B.pon((i,q)=>bar(i,q,t,G.lv));ri.forEach((o,i)=>o.scale.setScalar(1+.05*G.lv*(i+1)));if(Math.abs(tg-G.lv)>.01)pide(60)}}}},
 // suena la cancion: el disco con su portada es el sol que tiene detras
 suena(s,x){const pp=S.pp,z=-1.5,c=pt(FX,FY,z),R=pt(.97,FY,z).x-c.x,id=nid(x.id);
  s.add(en(halo(pal(pp[0],.6),R*5.4,.7),c.x,c.y,-3));
  const tilt=new T.Group(),giro=new T.Group();giro.add(vinilo(R,id,{col:1}));tilt.add(giro);tilt.rotation.x=Math.PI/2-.1;tilt.position.copy(c);s.add(tilt);
  const y0=pt(.5,.745,1.75).y,xa=pt(.06,.745,1.75).x,paso=(pt(.94,.745,1.75).x-xa)/59,bar=(i,q,t)=>{const h=.05+.4*onda(i+t*3,.9);q.position.set(xa+i*paso,y0+h/2,1.75);q.scale.y=h;return pal(pp[i%2],i/60)};
  const B=barras(60,(i,q)=>bar(i,q,0),new T.CapsuleGeometry(.02,1,6,10),mat({r:.3}));s.add(B);
  s.add(polvo(40,pp,[6,7,4],.02));
  return{...CAM,luz:[50,28,1.2],
   tic(t){if(E.quieto||S.x.on===false)return;giro.rotation.y=t*.25;B.pon((i,q)=>bar(i,q,t));pide(60)}}},
 // presenta la siguiente: su portada real sale de detras del locutor
 entrega(s,x){const pp=S.pp,id=nid(x.id),L=(x.ids||[]).map(nid).filter(Boolean).slice(0,2),W=pt(1,.5,1).x-pt(0,.5,1).x;
  s.add(en(halo(pal(pp[1],.7),W*2.7,.7),pt(.62,.3,-2.5).x,pt(.62,.3,-2.5).y,-2.5));
  if(id){const p=pt(.78,.36,.6),w=W*.36;const f=caratula(id,w);en(f,p.x,p.y,p.z,-.06,-.3,.08);s.add(f);
   const v=vinilo(w*.46,id,{col:1}),q=pt(.2,.3,0);v.rotation.set(Math.PI/2-.06,0,.4);v.position.set(q.x,q.y,q.z);s.add(v);
   for(let i=0;i<3;i++){const o=new T.Mesh(new T.TorusGeometry(w*(.62+.26*i),w*.007,8,120),new T.MeshBasicMaterial({color:pal(pp[0],.7),transparent:true,opacity:.85-.25*i}));o.position.set(p.x,p.y,p.z-.2);s.add(o)}}
  [[.86,.11,.2,.4,.1],[.1,.58,.2,-.5,-.1]].forEach(([fx,fy,k,r,rz],i)=>{if(!L[i])return;const p=pt(fx,fy,-.6),f=caratula(L[i],W*k,.6);en(f,p.x,p.y,p.z,.1,r,rz);s.add(f)});
  s.add(polvo(40,pp,[5,7,3],.02));
  return{...CAM,luz:[50,28,1.2]}}
},{
 /** nivel real de la voz, 0..1 (la app lo manda unas 16 veces por segundo mientras habla) */
 voz(x){G.tg=cl(+x||0);pide(120)},
 /** la cancion suena o esta en pausa: el disco gira o se queda quieto */
 gira(b){S.x.on=!!b;pide(300)}});
